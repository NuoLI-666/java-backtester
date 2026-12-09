package io.github.nuoli666.backtester.book;

import io.github.nuoli666.backtester.model.Order;
import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Limit order book with price-time priority.
 *
 * <p>Each side is a {@code TreeMap<price, ArrayDeque<Order>>} (best price first; FIFO queue at
 * each level) and a {@code HashMap<orderId, Order>} gives O(1) lookup for cancels. Supports limit
 * and market orders, partial fills and cancels. Market orders never rest: any unfilled
 * remainder is dropped (immediate-or-cancel). Trades execute at the resting order's price.
 */
public final class OrderBook {

    /** Called once per match, in execution order. */
    @FunctionalInterface
    public interface TradeListener {
        void onTrade(Order resting, Order incoming, long priceTicks, long quantity);
    }

    private final NavigableMap<Long, ArrayDeque<Order>> bids = new TreeMap<>(Comparator.reverseOrder());
    private final NavigableMap<Long, ArrayDeque<Order>> asks = new TreeMap<>();
    private final Map<Long, Order> index = new HashMap<>();

    /** Matches {@code incoming} against the opposite side, then rests any limit remainder. */
    public long submit(Order incoming, TradeListener listener) {
        if (index.containsKey(incoming.id())) throw new IllegalArgumentException("duplicate order id " + incoming.id());
        NavigableMap<Long, ArrayDeque<Order>> opposite = incoming.side() == Side.BUY ? asks : bids;
        long filled = 0;
        while (!incoming.isDone() && !opposite.isEmpty()) {
            Map.Entry<Long, ArrayDeque<Order>> best = opposite.firstEntry();
            long price = best.getKey();
            if (incoming.type() == OrderType.LIMIT && !crosses(incoming.side(), incoming.priceTicks(), price)) break;
            ArrayDeque<Order> level = best.getValue();
            while (!incoming.isDone() && !level.isEmpty()) {
                Order resting = level.peekFirst();
                long qty = Math.min(incoming.remaining(), resting.remaining());
                resting.fill(qty);
                incoming.fill(qty);
                filled += qty;
                if (listener != null) listener.onTrade(resting, incoming, price, qty);
                if (resting.isDone()) {
                    level.pollFirst();
                    index.remove(resting.id());
                }
            }
            if (level.isEmpty()) opposite.pollFirstEntry();
        }
        if (!incoming.isDone() && incoming.type() == OrderType.LIMIT) rest(incoming);
        return filled;
    }

    /** Adds a limit order to the book without matching (caller guarantees it does not cross). */
    public void rest(Order order) {
        if (order.type() != OrderType.LIMIT) throw new IllegalArgumentException("only limit orders rest");
        NavigableMap<Long, ArrayDeque<Order>> side = order.side() == Side.BUY ? bids : asks;
        side.computeIfAbsent(order.priceTicks(), p -> new ArrayDeque<>()).addLast(order);
        index.put(order.id(), order);
    }

    /** Removes a resting order; returns false if it is unknown or already fully filled. */
    public boolean cancel(long orderId) {
        Order o = index.remove(orderId);
        if (o == null) return false;
        NavigableMap<Long, ArrayDeque<Order>> side = o.side() == Side.BUY ? bids : asks;
        ArrayDeque<Order> level = side.get(o.priceTicks());
        level.remove(o);
        if (level.isEmpty()) side.remove(o.priceTicks());
        return true;
    }

    /**
     * Fills resting orders of {@code restingSide} whose price is strictly better than a public
     * trade at {@code tradePrice} (bids above it, asks below it), in price-time order, for at most
     * {@code maxQuantity}. Used by the trade-through fill model of the simulated exchange.
     */
    public long fillThrough(Side restingSide, long tradePrice, long maxQuantity, TradeListener listener) {
        NavigableMap<Long, ArrayDeque<Order>> side = restingSide == Side.BUY ? bids : asks;
        long left = maxQuantity;
        Iterator<Map.Entry<Long, ArrayDeque<Order>>> levels = side.entrySet().iterator();
        while (left > 0 && levels.hasNext()) {
            Map.Entry<Long, ArrayDeque<Order>> e = levels.next();
            long price = e.getKey();
            boolean through = restingSide == Side.BUY ? price > tradePrice : price < tradePrice;
            if (!through) break;
            ArrayDeque<Order> level = e.getValue();
            while (left > 0 && !level.isEmpty()) {
                Order resting = level.peekFirst();
                long qty = Math.min(left, resting.remaining());
                resting.fill(qty);
                left -= qty;
                if (listener != null) listener.onTrade(resting, null, price, qty);
                if (resting.isDone()) {
                    level.pollFirst();
                    index.remove(resting.id());
                }
            }
            if (level.isEmpty()) levels.remove();
        }
        return maxQuantity - left;
    }

    private static boolean crosses(Side side, long limit, long bookPrice) {
        return side == Side.BUY ? limit >= bookPrice : limit <= bookPrice;
    }

    /** Best bid in ticks, or -1 if there are no bids. */
    public long bestBid() {
        return bids.isEmpty() ? -1 : bids.firstKey();
    }

    /** Best ask in ticks, or -1 if there are no asks. */
    public long bestAsk() {
        return asks.isEmpty() ? -1 : asks.firstKey();
    }

    public long volumeAt(Side side, long priceTicks) {
        ArrayDeque<Order> level = (side == Side.BUY ? bids : asks).get(priceTicks);
        if (level == null) return 0;
        long v = 0;
        for (Order o : level) v += o.remaining();
        return v;
    }

    public int levels(Side side) {
        return (side == Side.BUY ? bids : asks).size();
    }

    public Order get(long orderId) {
        return index.get(orderId);
    }

    public boolean contains(long orderId) {
        return index.containsKey(orderId);
    }

    public int size() {
        return index.size();
    }

    public Iterable<Order> orders() {
        return index.values();
    }
}
