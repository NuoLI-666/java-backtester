package io.github.nuoli666.backtester.engine;

import io.github.nuoli666.backtester.data.Bar;
import io.github.nuoli666.backtester.data.BarAggregator;
import io.github.nuoli666.backtester.event.Event;
import io.github.nuoli666.backtester.event.EventQueue;
import io.github.nuoli666.backtester.event.FillEvent;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.event.OrderEvent;
import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.exchange.SimulatedExchange;
import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Order;
import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;
import io.github.nuoli666.backtester.model.Units;
import io.github.nuoli666.backtester.portfolio.Account;
import io.github.nuoli666.backtester.risk.RiskControl;
import io.github.nuoli666.backtester.strategy.LiveOrder;
import io.github.nuoli666.backtester.strategy.Strategy;
import io.github.nuoli666.backtester.strategy.StrategyContext;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Event loop. Market data is pulled lazily from an iterator and merged with the internal queue
 * (orders in flight, fill notifications) by timestamp; internal events win ties. The strategy is
 * only ever called with the event being processed, so it cannot see the future.
 */
public final class Backtester implements StrategyContext {
    private final Strategy strategy;
    private final SimulatedExchange exchange;
    private final Account account;
    private final RiskControl risk;
    private final EventQueue queue = new EventQueue();
    private final BarAggregator bars = new BarAggregator(Units.MICROS_PER_MINUTE);
    private final Map<Long, LiveOrder> open = new LinkedHashMap<>();
    private final List<EquityPoint> equity = new ArrayList<>();
    private final List<Fill> fillLog = new ArrayList<>();
    private final boolean keepFills;

    private long now = Long.MIN_VALUE;
    private long lastPrice;
    private long nextOrderId = 1;
    private long currentMinute = Long.MIN_VALUE;
    private long marketEvents;
    private long totalEvents;
    private long firstTimestamp = -1;
    private boolean flattening;

    public Backtester(Strategy strategy, ExchangeConfig config, double initialCash, RiskControl risk, boolean keepFills) {
        this.strategy = strategy;
        this.account = new Account(initialCash);
        this.risk = risk;
        this.keepFills = keepFills;
        this.exchange = new SimulatedExchange(config, this::onExchangeFill);
    }

    public Backtester(Strategy strategy, ExchangeConfig config, double initialCash) {
        this(strategy, config, initialCash, RiskControl.NONE, true);
    }

    public BacktestResult run(Iterator<MarketEvent> data) {
        MarketEvent pending = data.hasNext() ? data.next() : null;
        while (pending != null || !queue.isEmpty()) {
            if (pending == null || queue.peekTime() <= pending.timestamp()) {
                Event e = queue.pop();
                advanceClock(e.timestamp());
                handle(e);
            } else {
                MarketEvent m = pending;
                pending = data.hasNext() ? data.next() : null;
                advanceClock(m.timestamp());
                onMarket(m);
            }
            totalEvents++;
        }
        Bar last = bars.current();
        if (last != null) {
            strategy.onBar(last, this);
            recordEquity(last.startTime() + Units.MICROS_PER_MINUTE);
        }
        return new BacktestResult(strategy.name(), account.initialCash(), account.equity(lastPrice), account.cash(),
                account.position(), lastPrice, account.fees(), account.tradedNotional(),
                exchange.acceptedQuantity(), exchange.filledQuantity(), risk.rejectedOrders(), risk.killed(),
                marketEvents, totalEvents, firstTimestamp, now, List.copyOf(equity), Collections.unmodifiableList(fillLog));
    }

    private void advanceClock(long t) {
        if (t < now) throw new IllegalStateException("time went backwards: " + t + " < " + now);
        now = t;
    }

    private void onMarket(MarketEvent m) {
        marketEvents++;
        if (firstTimestamp < 0) firstTimestamp = m.timestamp();
        long minute = Math.floorDiv(m.timestamp(), Units.MICROS_PER_MINUTE);
        if (minute != currentMinute) {
            if (currentMinute != Long.MIN_VALUE) recordEquity(minute * Units.MICROS_PER_MINUTE);
            currentMinute = minute;
        }
        lastPrice = m.priceTicks();
        exchange.onMarketEvent(m);
        if (risk.killed()) return;
        strategy.onTrade(m, this);
        Bar bar = bars.onTrade(m);
        if (bar != null && !risk.killed()) strategy.onBar(bar, this);
    }

    private void recordEquity(long ts) {
        double eq = account.equity(lastPrice);
        equity.add(new EquityPoint(ts, eq, account.position()));
        if (!flattening && risk.onEquity(ts, eq)) killSwitch();
    }

    /** Cancels every open order and flattens the position with a market order. */
    private void killSwitch() {
        flattening = true;
        for (LiveOrder o : List.copyOf(open.values())) sendCancel(o);
        long pos = account.position();
        if (pos != 0) send(Order.market(nextOrderId++, pos > 0 ? Side.SELL : Side.BUY, Math.abs(pos), now));
    }

    private void handle(Event e) {
        if (e instanceof OrderEvent oe) {
            boolean ok = exchange.onOrderEvent(oe);
            if (oe.action() == OrderEvent.Action.CANCEL && ok) open.remove(oe.cancelId());
        } else if (e instanceof FillEvent fe) {
            Fill f = fe.fill();
            LiveOrder lo = open.get(f.orderId());
            if (lo != null) {
                LiveOrder.recordFill(lo, f.quantity());
                if (lo.remaining() == 0) open.remove(f.orderId());
            }
            if (!risk.killed()) strategy.onFill(f, this);
        } else {
            throw new IllegalStateException("market events do not go through the queue");
        }
    }

    private void onExchangeFill(Fill f) {
        account.apply(f);
        if (keepFills) fillLog.add(f);
        queue.push(new FillEvent(f.timestamp(), f));
    }

    private void send(Order o) {
        queue.push(OrderEvent.submit(now + exchange.config().latencyMicros(), o));
    }

    private void sendCancel(LiveOrder o) {
        if (o.cancelRequested()) return;
        LiveOrder.recordCancelRequest(o);
        queue.push(OrderEvent.cancel(now + exchange.config().latencyMicros(), o.id()));
    }

    private long openQuantity(Side side) {
        long q = 0;
        for (LiveOrder o : open.values()) if (o.side() == side && !o.cancelRequested()) q += o.remaining();
        return q;
    }

    private long submit(Side side, OrderType type, long price, long qty) {
        if (risk.killed() || qty <= 0) return -1;
        if (!risk.allowOrder(side, type, price, qty, account.position(), openQuantity(Side.BUY), openQuantity(Side.SELL)))
            return -1;
        long id = nextOrderId++;
        Order o = type == OrderType.LIMIT ? Order.limit(id, side, price, qty, now) : Order.market(id, side, qty, now);
        open.put(id, new LiveOrder(id, side, type, price, qty));
        send(o);
        return id;
    }

    // ---- StrategyContext ----

    @Override
    public long now() { return now; }

    @Override
    public long lastPrice() { return lastPrice; }

    @Override
    public long position() { return account.position(); }

    @Override
    public double cash() { return account.cash(); }

    @Override
    public long submitLimit(Side side, long priceTicks, long quantity) {
        return submit(side, OrderType.LIMIT, priceTicks, quantity);
    }

    @Override
    public long submitMarket(Side side, long quantity) {
        return submit(side, OrderType.MARKET, 0, quantity);
    }

    @Override
    public void cancel(long orderId) {
        LiveOrder o = open.get(orderId);
        if (o != null) sendCancel(o);
    }

    @Override
    public Collection<LiveOrder> openOrders() {
        return Collections.unmodifiableCollection(open.values());
    }
}
