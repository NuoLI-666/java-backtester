package io.github.nuoli666.backtester.data;

/** OHLCV bar. Prices in ticks, volume in lots, start time in microseconds. */
public record Bar(long startTime, long open, long high, long low, long close, long volume, long trades) {}
