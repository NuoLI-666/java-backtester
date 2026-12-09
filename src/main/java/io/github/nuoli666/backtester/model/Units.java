package io.github.nuoli666.backtester.model;

/**
 * Fixed-point units used everywhere in the engine.
 *
 * <ul>
 *   <li>price: ticks of 0.01 USDT (BTCUSDT tick size)
 *   <li>quantity: lots of 1e-8 BTC
 *   <li>time: microseconds since the Unix epoch
 * </ul>
 */
public final class Units {
    public static final double PRICE_TICK = 0.01;
    public static final double QTY_LOT = 1e-8;
    public static final long MICROS_PER_MILLI = 1_000L;
    public static final long MICROS_PER_MINUTE = 60_000_000L;

    private Units() {}

    public static double price(long ticks) {
        return ticks * PRICE_TICK;
    }

    public static double qty(long lots) {
        return lots * QTY_LOT;
    }

    /** Notional in USDT of {@code lots} traded at {@code ticks}. */
    public static double notional(long ticks, long lots) {
        return (double) ticks * (double) lots * PRICE_TICK * QTY_LOT;
    }

    public static long lots(double btc) {
        return Math.round(btc / QTY_LOT);
    }

    public static long ticks(double usdt) {
        return Math.round(usdt / PRICE_TICK);
    }

    /**
     * Parses a decimal string such as "97123.45000000" into an integer number of units of
     * 10^-scale, without going through floating point. Extra decimals beyond scale must be zero.
     */
    public static long parseFixed(CharSequence s, int start, int end, int scale) {
        long value = 0;
        int decimals = -1;
        for (int i = start; i < end; i++) {
            char c = s.charAt(i);
            if (c == '.') {
                decimals = 0;
                continue;
            }
            if (c < '0' || c > '9') throw new NumberFormatException("bad number: " + s.subSequence(start, end));
            if (decimals >= 0) {
                if (decimals == scale) {
                    if (c != '0') throw new NumberFormatException("too many decimals: " + s.subSequence(start, end));
                    continue;
                }
                decimals++;
            }
            value = value * 10 + (c - '0');
        }
        if (decimals < 0) decimals = 0;
        for (int i = decimals; i < scale; i++) value *= 10;
        return value;
    }
}
