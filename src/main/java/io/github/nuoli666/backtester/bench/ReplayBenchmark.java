package io.github.nuoli666.backtester.bench;

import io.github.nuoli666.backtester.app.Experiments;
import io.github.nuoli666.backtester.data.AggTradeCsvReader;
import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.Backtester;
import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.risk.RiskManager;
import io.github.nuoli666.backtester.strategy.Strategy;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * End-to-end replay of one month of aggTrades read from the zip archive (decompression, parsing,
 * event loop). {@code noop}: engine only; {@code marketMaker}: with the market maker, exchange
 * simulator and risk checks at 5 ms latency. Single-shot: each measurement is one full month.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 1)
@Measurement(iterations = 3)
@Fork(1)
public class ReplayBenchmark {
    @Param("data/BTCUSDT-aggTrades-2026-11.zip")
    public String path;

    private BacktestResult run(Strategy s, ExchangeConfig ex) throws Exception {
        try (AggTradeCsvReader in = AggTradeCsvReader.open(Path.of(path))) {
            return new Backtester(s, ex, Experiments.INITIAL_CASH, new RiskManager(10_000_000, 10_000_000, 5_000), false).run(in);
        }
    }

    @Benchmark
    public long noop() throws Exception {
        return run(() -> "NoOp", ExchangeConfig.noFees(0)).totalEvents();
    }

    @Benchmark
    public long marketMaker() throws Exception {
        return run(Experiments.marketMaker(), ExchangeConfig.noFees(5_000)).totalEvents();
    }
}
