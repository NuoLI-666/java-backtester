package io.github.nuoli666.backtester.event;

import io.github.nuoli666.backtester.model.Fill;

/** Notification of an execution sent back to the strategy. */
public record FillEvent(long timestamp, Fill fill) implements Event {}
