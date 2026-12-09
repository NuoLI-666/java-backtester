package io.github.nuoli666.backtester.event;

/** Anything that happens at a point in simulated time (microseconds). */
public sealed interface Event permits MarketEvent, OrderEvent, FillEvent {
    long timestamp();
}
