package io.github.nuoli666.backtester;

import io.github.nuoli666.backtester.event.MarketEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Reproducible synthetic trade tapes for tests. */
final class Synthetic {
    static final long START = 1_764_547_200_000_000L; // 2025-12-01T00:00:00Z in microseconds

    private Synthetic() {}

    /** Random-walk tape: one trade every 0.1 to 3 s, price moves of up to +/- 50 ticks (0.50 USDT). */
    static List<MarketEvent> tape(long seed, int n) {
        Random rng = new Random(seed);
        List<MarketEvent> out = new ArrayList<>(n);
        long ts = START;
        long px = 9_000_000L; // 90,000.00 USDT
        for (int i = 0; i < n; i++) {
            ts += 100_000 + rng.nextInt(2_900_000);
            px += rng.nextInt(101) - 50;
            out.add(new MarketEvent(ts, i, px, 100_000 + rng.nextInt(5_000_000), rng.nextBoolean()));
        }
        return out;
    }

    /** Same tape up to (excluding) {@code cutoff}; afterwards prices jump by {@code shift} ticks. */
    static List<MarketEvent> alteredAfter(List<MarketEvent> tape, long cutoff, long shift) {
        List<MarketEvent> out = new ArrayList<>(tape.size());
        for (MarketEvent e : tape)
            out.add(e.timestamp() < cutoff ? e
                    : new MarketEvent(e.timestamp(), e.tradeId(), e.priceTicks() + shift, e.quantity() * 3, !e.buyerIsMaker()));
        return out;
    }
}
