package io.github.nuoli666.backtester.app;

import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.risk.RiskManager;
import io.github.nuoli666.backtester.strategy.FixedSpreadMarketMaker;
import io.github.nuoli666.backtester.strategy.MovingAverageCrossover;
import io.github.nuoli666.backtester.strategy.Strategy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The experiment grid reported in the README. All parameters are fixed here. */
public final class Experiments {
    public static final double INITIAL_CASH = 100_000.0; // USDT
    /** Binance spot standard (VIP 0) fee: 0.10% maker and taker. */
    public static final double BINANCE_FEE_BP = 10.0;
    public static final double[] LATENCIES_MS = {0, 1, 5, 10, 50};
    public static final double DEFAULT_LATENCY_MS = 5;

    // Strategy parameters
    static final long MM_QTY = 1_000_000L;          // 0.01 BTC per quote
    static final long MM_MAX_INVENTORY = 5_000_000L; // 0.05 BTC
    static final double MM_HALF_SPREAD_BP = 2.0;
    static final long MM_REFRESH_MICROS = 1_000_000L; // re-quote at least every second
    static final double MM_REPRICE_BP = 3.0;    // above the half-spread: quotes can be hit before re-centring
    static final int MA_FAST = 20;
    static final int MA_SLOW = 60;
    static final long MA_QTY = 5_000_000L;           // 0.05 BTC

    // Risk limits
    static final long MAX_POSITION = 10_000_000L;     // 0.10 BTC
    static final long MAX_ORDER = 10_000_000L;        // 0.10 BTC
    static final double MAX_DRAWDOWN = 5_000.0;       // USDT, 5% of capital

    private Experiments() {}

    public record Spec(String experiment, Supplier<Strategy> strategy, ExchangeConfig exchange, double latencyMs) {
        RiskManager risk() {
            return new RiskManager(MAX_POSITION, MAX_ORDER, MAX_DRAWDOWN);
        }
    }

    public static Strategy marketMaker() {
        return new FixedSpreadMarketMaker(MM_HALF_SPREAD_BP, MM_QTY, MM_MAX_INVENTORY, MM_REFRESH_MICROS, MM_REPRICE_BP);
    }

    public static Strategy crossover() {
        return new MovingAverageCrossover(MA_FAST, MA_SLOW, MA_QTY);
    }

    public static List<Spec> all() {
        List<Spec> specs = new ArrayList<>();
        for (double lat : LATENCIES_MS) {
            specs.add(new Spec("mm_latency_gross", Experiments::marketMaker, ExchangeConfig.noFees(0).withLatencyMillis(lat), lat));
            specs.add(new Spec("mm_latency_net", Experiments::marketMaker,
                    new ExchangeConfig(BINANCE_FEE_BP, BINANCE_FEE_BP, 0).withLatencyMillis(lat), lat));
        }
        double lat = DEFAULT_LATENCY_MS;
        specs.add(new Spec("ma_gross", Experiments::crossover, ExchangeConfig.noFees(0).withLatencyMillis(lat), lat));
        specs.add(new Spec("ma_net", Experiments::crossover,
                new ExchangeConfig(BINANCE_FEE_BP, BINANCE_FEE_BP, 0).withLatencyMillis(lat), lat));
        return specs;
    }
}
