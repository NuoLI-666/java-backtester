package io.github.nuoli666.backtester.strategy;

import io.github.nuoli666.backtester.data.Bar;
import io.github.nuoli666.backtester.model.Side;

/**
 * Trend-following on 1-minute bars: long {@code quantity} when the fast simple moving average of
 * closes is above the slow one, short {@code quantity} when below. Position changes are sent as
 * market orders when a bar completes.
 */
public final class MovingAverageCrossover implements Strategy {
    private final int fast;
    private final int slow;
    private final long quantity;
    private final long[] closes;
    private int count;
    private long fastSum;
    private long slowSum;

    public MovingAverageCrossover(int fastBars, int slowBars, long quantityLots) {
        if (fastBars <= 0 || slowBars <= fastBars) throw new IllegalArgumentException("need 0 < fast < slow");
        this.fast = fastBars;
        this.slow = slowBars;
        this.quantity = quantityLots;
        this.closes = new long[slowBars];
    }

    @Override
    public String name() {
        return "MovingAverageCrossover(" + fast + "," + slow + ")";
    }

    @Override
    public void onBar(Bar bar, StrategyContext ctx) {
        // Rolling sums over a ring buffer of the last `slow` closes.
        int i = count % slow;
        if (count >= slow) slowSum -= closes[i];
        if (count >= fast) fastSum -= closes[(count - fast) % slow];
        closes[i] = bar.close();
        slowSum += bar.close();
        fastSum += bar.close();
        count++;
        if (count < slow || !ctx.openOrders().isEmpty()) return;

        // Compare fastSum/fast with slowSum/slow without division.
        long lhs = fastSum * slow;
        long rhs = slowSum * fast;
        long target = lhs > rhs ? quantity : lhs < rhs ? -quantity : ctx.position();
        long delta = target - ctx.position();
        if (delta != 0) ctx.submitMarket(delta > 0 ? Side.BUY : Side.SELL, Math.abs(delta));
    }

    public double fastAverage() {
        return count >= fast ? (double) fastSum / fast : Double.NaN;
    }

    public double slowAverage() {
        return count >= slow ? (double) slowSum / slow : Double.NaN;
    }
}
