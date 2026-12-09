package io.github.nuoli666.backtester.data;

import io.github.nuoli666.backtester.event.MarketEvent;

/**
 * Builds fixed-interval bars from the trade stream. A bar is only released once a trade from a
 * later interval arrives, so a consumer never sees a bar before it is complete (no look-ahead).
 * Intervals without trades produce no bar, matching the SQL GROUP BY in {@link SqliteStore}.
 */
public final class BarAggregator {
    private final long interval;
    private long bucket = Long.MIN_VALUE;
    private long open, high, low, close, volume, trades;

    public BarAggregator(long intervalMicros) {
        this.interval = intervalMicros;
    }

    /** Adds a trade; returns the bar that this trade closed, or null. */
    public Bar onTrade(MarketEvent e) {
        long b = Math.floorDiv(e.timestamp(), interval);
        Bar completed = null;
        if (b != bucket) {
            if (bucket != Long.MIN_VALUE) {
                if (b < bucket) throw new IllegalStateException("trades out of order");
                completed = current();
            }
            bucket = b;
            open = high = low = e.priceTicks();
            volume = 0;
            trades = 0;
        }
        high = Math.max(high, e.priceTicks());
        low = Math.min(low, e.priceTicks());
        close = e.priceTicks();
        volume += e.quantity();
        trades++;
        return completed;
    }

    /** The partially built bar of the current interval (for flushing at the end of data). */
    public Bar current() {
        return bucket == Long.MIN_VALUE ? null : new Bar(bucket * interval, open, high, low, close, volume, trades);
    }
}
