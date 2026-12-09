package io.github.nuoli666.backtester.event;

import io.github.nuoli666.backtester.model.Order;

/** A strategy request reaching the exchange after the configured latency. */
public record OrderEvent(long timestamp, Action action, Order order, long cancelId) implements Event {
    public enum Action { NEW, CANCEL }

    public static OrderEvent submit(long timestamp, Order order) {
        return new OrderEvent(timestamp, Action.NEW, order, -1);
    }

    public static OrderEvent cancel(long timestamp, long orderId) {
        return new OrderEvent(timestamp, Action.CANCEL, null, orderId);
    }
}
