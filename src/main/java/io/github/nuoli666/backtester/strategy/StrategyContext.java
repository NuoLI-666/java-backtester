package io.github.nuoli666.backtester.strategy;

import io.github.nuoli666.backtester.model.Side;
import java.util.Collection;

/** What a strategy can see and do. Everything it sees is at or before {@link #now()}. */
public interface StrategyContext {
    long now();

    /** Price of the last public trade, in ticks (0 before the first trade). */
    long lastPrice();

    long position();

    double cash();

    /** Submits a limit order; returns its id, or -1 if the risk checks rejected it. */
    long submitLimit(Side side, long priceTicks, long quantity);

    /** Submits a market order; returns its id, or -1 if the risk checks rejected it. */
    long submitMarket(Side side, long quantity);

    /** Requests a cancel; it reaches the exchange after the latency and may arrive too late. */
    void cancel(long orderId);

    /** Strategy's own orders that are neither fully filled nor confirmed cancelled. */
    Collection<LiveOrder> openOrders();
}
