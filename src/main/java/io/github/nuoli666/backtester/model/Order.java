package io.github.nuoli666.backtester.model;

/** A limit or market order. Mutable remaining quantity; identity is the order id. */
public final class Order {
    private final long id;
    private final Side side;
    private final OrderType type;
    private final long priceTicks; // ignored for market orders
    private final long quantity;
    private long remaining;
    private long timestamp; // time the order reached the book (price-time priority)

    public Order(long id, Side side, OrderType type, long priceTicks, long quantity, long timestamp) {
        if (quantity <= 0) throw new IllegalArgumentException("quantity must be positive");
        if (type == OrderType.LIMIT && priceTicks <= 0) throw new IllegalArgumentException("limit price must be positive");
        this.id = id;
        this.side = side;
        this.type = type;
        this.priceTicks = priceTicks;
        this.quantity = quantity;
        this.remaining = quantity;
        this.timestamp = timestamp;
    }

    public static Order limit(long id, Side side, long priceTicks, long quantity, long timestamp) {
        return new Order(id, side, OrderType.LIMIT, priceTicks, quantity, timestamp);
    }

    public static Order market(long id, Side side, long quantity, long timestamp) {
        return new Order(id, side, OrderType.MARKET, 0, quantity, timestamp);
    }

    public long id() { return id; }
    public Side side() { return side; }
    public OrderType type() { return type; }
    public long priceTicks() { return priceTicks; }
    public long quantity() { return quantity; }
    public long remaining() { return remaining; }
    public long filled() { return quantity - remaining; }
    public long timestamp() { return timestamp; }
    public boolean isDone() { return remaining == 0; }

    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public void fill(long qty) {
        if (qty <= 0 || qty > remaining) throw new IllegalArgumentException("bad fill quantity " + qty);
        remaining -= qty;
    }

    @Override
    public String toString() {
        return "Order{" + id + " " + side + " " + type + " px=" + priceTicks + " rem=" + remaining + "/" + quantity + "}";
    }
}
