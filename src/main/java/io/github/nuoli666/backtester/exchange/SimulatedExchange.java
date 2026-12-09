package io.github.nuoli666.backtester.exchange;

import io.github.nuoli666.backtester.book.OrderBook;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.event.OrderEvent;
import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Order;
import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Exchange simulator driven by the public trade tape (no historical order book is available).
 *
 * <p>Fill model ("trade-through"): a resting strategy limit order is filled, at its own limit
 * price, only when a public trade prints strictly through it - a trade below a bid or above an
 * ask - and for at most the size of that public trade. Orders resting exactly at the trade price
 * are not filled (queue position is unknown), which makes the model conservative for passive
 * strategies. Market orders execute in full at the price of the first public trade after they
 * reach the exchange and pay the taker fee. New orders and cancels reach the exchange after the
 * configured latency (handled by the engine's event queue).
 */
public final class SimulatedExchange {
    private final ExchangeConfig config;
    private final OrderBook book = new OrderBook();
    private final List<Order> pendingMarket = new ArrayList<>();
    private final Consumer<Fill> fills;
    private long acceptedQuantity;
    private long filledQuantity;

    public SimulatedExchange(ExchangeConfig config, Consumer<Fill> fills) {
        this.config = config;
        this.fills = fills;
    }

    public ExchangeConfig config() {
        return config;
    }

    /** Applies a request that has just arrived at the exchange. Returns false for a failed cancel. */
    public boolean onOrderEvent(OrderEvent e) {
        if (e.action() == OrderEvent.Action.CANCEL) return book.cancel(e.cancelId());
        Order o = e.order();
        o.setTimestamp(e.timestamp());
        acceptedQuantity += o.quantity();
        if (o.type() == OrderType.MARKET) pendingMarket.add(o);
        else book.rest(o);
        return true;
    }

    /** Processes one public trade: executes pending market orders, then trade-through fills. */
    public void onMarketEvent(MarketEvent m) {
        for (Order o : pendingMarket) {
            long qty = o.remaining();
            o.fill(qty);
            emit(o, m.priceTicks(), qty, m.timestamp(), Fill.Liquidity.TAKER);
        }
        pendingMarket.clear();
        OrderBook.TradeListener passive = (resting, ignored, price, qty) ->
                emit(resting, price, qty, m.timestamp(), Fill.Liquidity.MAKER);
        book.fillThrough(Side.BUY, m.priceTicks(), m.quantity(), passive);
        book.fillThrough(Side.SELL, m.priceTicks(), m.quantity(), passive);
    }

    private void emit(Order o, long price, long qty, long ts, Fill.Liquidity liq) {
        double bp = liq == Fill.Liquidity.MAKER ? config.makerFeeBp() : config.takerFeeBp();
        Fill f = new Fill(o.id(), o.side(), price, qty, ts, liq, 0.0);
        f = new Fill(o.id(), o.side(), price, qty, ts, liq, f.notional() * bp / 10_000.0);
        filledQuantity += qty;
        fills.accept(f);
    }

    public boolean isResting(long orderId) {
        return book.contains(orderId);
    }

    public int restingOrders() {
        return book.size();
    }

    public long acceptedQuantity() {
        return acceptedQuantity;
    }

    public long filledQuantity() {
        return filledQuantity;
    }
}
