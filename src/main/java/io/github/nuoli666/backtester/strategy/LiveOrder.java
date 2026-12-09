package io.github.nuoli666.backtester.strategy;

import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;

/** The strategy's view of one of its orders, updated only from fill and cancel notifications. */
public final class LiveOrder {
    private final long id;
    private final Side side;
    private final OrderType type;
    private final long priceTicks;
    private final long quantity;
    private long filled;
    private boolean cancelRequested;

    public LiveOrder(long id, Side side, OrderType type, long priceTicks, long quantity) {
        this.id = id;
        this.side = side;
        this.type = type;
        this.priceTicks = priceTicks;
        this.quantity = quantity;
    }

    public long id() { return id; }
    public Side side() { return side; }
    public OrderType type() { return type; }
    public long priceTicks() { return priceTicks; }
    public long quantity() { return quantity; }
    public long filled() { return filled; }
    public long remaining() { return quantity - filled; }
    public boolean cancelRequested() { return cancelRequested; }

    void addFill(long qty) { filled += qty; }
    void markCancelRequested() { cancelRequested = true; }

    /** Package hook for the engine. */
    public static void recordFill(LiveOrder o, long qty) { o.addFill(qty); }

    public static void recordCancelRequest(LiveOrder o) { o.markCancelRequested(); }
}
