package io.github.nuoli666.backtester.event;

/**
 * A public trade from the historical tape (one Binance aggTrade).
 * {@code buyerIsMaker} = true means the aggressor sold.
 */
public record MarketEvent(long timestamp, long tradeId, long priceTicks, long quantity, boolean buyerIsMaker)
        implements Event {}
