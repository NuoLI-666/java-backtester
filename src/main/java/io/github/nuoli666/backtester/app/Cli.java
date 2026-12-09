package io.github.nuoli666.backtester.app;

import io.github.nuoli666.backtester.data.AggTradeCsvReader;
import io.github.nuoli666.backtester.data.SqliteStore;
import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.Backtester;
import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.report.Metrics;
import io.github.nuoli666.backtester.report.ResultStore;
import io.github.nuoli666.backtester.strategy.Strategy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Command line entry point.
 *
 * <pre>
 *   import      &lt;aggTrades.zip|csv&gt; &lt;db&gt;      load trades into SQLite and build 1-minute bars in SQL
 *   replay      &lt;aggTrades.zip|csv&gt;           replay the month through the engine (no-op strategy), timed
 *   experiments &lt;aggTrades.zip|csv&gt; &lt;outdir&gt;  run the experiment grid, write outdir/backtest.db and CSVs
 * </pre>
 */
public final class Cli {
    private Cli() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: import <data> <db> | replay <data> | experiments <data> <outdir>");
            System.exit(1);
        }
        Path data = Path.of(args[1]);
        switch (args[0]) {
            case "import" -> importData(data, args[2]);
            case "replay" -> replay(data);
            case "experiments" -> experiments(data, Path.of(args[2]));
            default -> throw new IllegalArgumentException("unknown command " + args[0]);
        }
    }

    static void importData(Path data, String db) throws Exception {
        long t0 = System.nanoTime();
        try (AggTradeCsvReader in = AggTradeCsvReader.open(data); SqliteStore store = new SqliteStore(db)) {
            long n = store.importTrades(in);
            long t1 = System.nanoTime();
            long bars = store.buildMinuteBars();
            long t2 = System.nanoTime();
            System.out.printf(Locale.ROOT, "trades=%d import_s=%.1f bars_1m=%d sql_bars_s=%.1f%n", n, (t1 - t0) / 1e9, bars,
                    (t2 - t1) / 1e9);
        }
    }

    static void replay(Path data) throws Exception {
        Strategy noop = () -> "NoOp";
        long t0 = System.nanoTime();
        BacktestResult r;
        try (AggTradeCsvReader in = AggTradeCsvReader.open(data)) {
            r = new Backtester(noop, ExchangeConfig.noFees(0), 0).run(in);
        }
        double s = (System.nanoTime() - t0) / 1e9;
        System.out.printf(Locale.ROOT, "events=%d elapsed_s=%.2f events_per_s=%.0f%n", r.totalEvents(), s, r.totalEvents() / s);
    }

    static void experiments(Path data, Path outDir) throws Exception {
        Files.createDirectories(outDir);
        Path dbPath = outDir.resolve("backtest.db");
        Files.deleteIfExists(dbPath);
        try (SqliteStore db = new SqliteStore(dbPath.toString())) {
            ResultStore store = new ResultStore(db.connection());
            for (Experiments.Spec spec : Experiments.all()) {
                ExchangeConfig ex = spec.exchange();
                long t0 = System.nanoTime();
                BacktestResult r;
                try (AggTradeCsvReader in = AggTradeCsvReader.open(data)) {
                    r = new Backtester(spec.strategy().get(), ex, Experiments.INITIAL_CASH, spec.risk(), true).run(in);
                }
                double ms = (System.nanoTime() - t0) / 1e6;
                Metrics m = Metrics.of(r);
                store.save(spec.experiment(), spec.latencyMs(), ex.makerFeeBp(), ex.takerFeeBp(), r, m, ms);
                System.out.printf(Locale.ROOT,
                        "%-18s %-36s lat=%4.0fms pnl=%10.2f sharpe=%6.2f maxDD=%9.2f fills=%7d fill_ratio=%.3f turnover=%7.1f kill=%s (%.1fs)%n",
                        spec.experiment(), r.strategy(), spec.latencyMs(), m.pnl(), m.sharpe(), m.maxDrawdown(), m.fills(),
                        m.fillRatio(), m.turnover(), m.killSwitch(), ms / 1e3);
            }
            store.exportCsv("SELECT run_id, experiment, strategy, latency_ms, maker_fee_bp, taker_fee_bp, pnl, return_pct, "
                    + "sharpe, max_drawdown, max_drawdown_pct, fill_ratio, turnover, fees, fills, maker_fills, "
                    + "rejected_orders, kill_switch, market_events, elapsed_ms FROM runs ORDER BY run_id",
                    outDir.resolve("experiments.csv"));
            store.exportCsv("SELECT e.run_id, r.experiment, r.latency_ms, e.ts, e.equity, e.position FROM equity e "
                    + "JOIN runs r USING (run_id) WHERE r.latency_ms = 5 OR r.experiment LIKE 'ma_%' ORDER BY e.run_id, e.ts",
                    outDir.resolve("equity_curves.csv"));
        }
    }
}
