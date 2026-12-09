package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.data.SqliteStore;
import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.EquityPoint;
import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Side;
import io.github.nuoli666.backtester.report.Metrics;
import io.github.nuoli666.backtester.report.ResultStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportTest {

    private static BacktestResult result(double... equity) {
        List<EquityPoint> eq = new java.util.ArrayList<>();
        for (int i = 0; i < equity.length; i++) eq.add(new EquityPoint(i * 60_000_000L, equity[i], 0));
        List<Fill> fills = List.of(new Fill(1, Side.BUY, 9_000_000, 1_000_000, 0, Fill.Liquidity.MAKER, 0.9),
                new Fill(2, Side.SELL, 9_010_000, 1_000_000, 1, Fill.Liquidity.TAKER, 0.9));
        return new BacktestResult("test", 1_000, equity[equity.length - 1], 0, 0, 0, 1.8, 1801.0, 4_000_000, 2_000_000,
                3, false, 10, 12, 0, 1, eq, fills);
    }

    @Test
    void sharpeDrawdownAndRatios() {
        Metrics m = Metrics.of(result(1_010, 1_000, 1_030, 990, 1_020));
        // Minute changes from 1000: +10, -10, +30, -40, +30 -> mean 4, sample sd = sqrt(830)
        assertEquals(4 / Math.sqrt(830) * Math.sqrt(525_600), m.sharpe(), 1e-9);
        assertEquals(40, m.maxDrawdown(), 1e-12); // peak 1030 -> 990
        assertEquals(4.0, m.maxDrawdownPct(), 1e-12);
        assertEquals(20, m.pnl(), 1e-12);
        assertEquals(0.5, m.fillRatio(), 1e-12);
        assertEquals(1.801, m.turnover(), 1e-12);
        assertEquals(1, m.makerFills());
        assertEquals(3, m.rejectedOrders());
    }

    @Test
    void flatEquityHasZeroSharpe() {
        assertEquals(0.0, Metrics.of(result(1_000, 1_000, 1_000)).sharpe());
    }

    @Test
    void storesRunsAndExportsCsv(@TempDir Path dir) throws Exception {
        try (SqliteStore db = new SqliteStore(dir.resolve("r.db").toString())) {
            ResultStore store = new ResultStore(db.connection());
            BacktestResult r = result(1_010, 1_000);
            long id = store.save("unit", 5, 10, 10, r, Metrics.of(r), 12.5);
            assertEquals(1, id);
            Path csv = dir.resolve("runs.csv");
            store.exportCsv("SELECT run_id, experiment, pnl FROM runs", csv);
            List<String> lines = Files.readAllLines(csv);
            assertEquals("run_id,experiment,pnl", lines.get(0));
            assertEquals("1,unit,0.000000", lines.get(1));
            store.exportCsv("SELECT COUNT(*) AS n FROM equity", csv);
            assertEquals("2", Files.readAllLines(csv).get(1));
        }
    }
}
