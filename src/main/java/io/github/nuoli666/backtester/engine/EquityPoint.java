package io.github.nuoli666.backtester.engine;

/** Equity marked at the last trade price of a minute. */
public record EquityPoint(long timestamp, double equity, long position) {}
