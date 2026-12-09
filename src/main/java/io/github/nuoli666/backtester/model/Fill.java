package io.github.nuoli666.backtester.model;

/** An execution of (part of) an order. {@code fee} is in USDT and always non-negative. */
public record Fill(long orderId, Side side, long priceTicks, long quantity, long timestamp,
                   Liquidity liquidity, double fee) {
    public enum Liquidity { MAKER, TAKER }

    public double notional() {
        return Units.notional(priceTicks, quantity);
    }
}
