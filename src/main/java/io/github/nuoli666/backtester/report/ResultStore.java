package io.github.nuoli666.backtester.report;

import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.EquityPoint;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/** Persists runs, metrics and equity curves in SQLite and exports them as CSV. */
public final class ResultStore {
    private final Connection conn;

    public ResultStore(Connection conn) throws SQLException {
        this.conn = conn;
        try (Statement s = conn.createStatement()) {
            s.execute("""
                    CREATE TABLE IF NOT EXISTS runs (
                        run_id INTEGER PRIMARY KEY, experiment TEXT, strategy TEXT, latency_ms REAL,
                        maker_fee_bp REAL, taker_fee_bp REAL, pnl REAL, return_pct REAL, sharpe REAL,
                        max_drawdown REAL, max_drawdown_pct REAL, fill_ratio REAL, turnover REAL, fees REAL,
                        fills INTEGER, maker_fills INTEGER, rejected_orders INTEGER, kill_switch INTEGER,
                        market_events INTEGER, total_events INTEGER, elapsed_ms REAL)""");
            s.execute("CREATE TABLE IF NOT EXISTS equity (run_id INTEGER, ts INTEGER, equity REAL, position INTEGER)");
        }
    }

    public long save(String experiment, double latencyMs, double makerBp, double takerBp, BacktestResult r, Metrics m,
                     double elapsedMs) throws SQLException {
        long id;
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO runs (experiment, strategy, latency_ms, maker_fee_bp, taker_fee_bp, pnl, return_pct, sharpe, "
                        + "max_drawdown, max_drawdown_pct, fill_ratio, turnover, fees, fills, maker_fills, rejected_orders, "
                        + "kill_switch, market_events, total_events, elapsed_ms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                Statement.NO_GENERATED_KEYS)) {
            Object[] v = {experiment, r.strategy(), latencyMs, makerBp, takerBp, m.pnl(), m.returnPct(), m.sharpe(),
                m.maxDrawdown(), m.maxDrawdownPct(), m.fillRatio(), m.turnover(), m.fees(), m.fills(), m.makerFills(),
                m.rejectedOrders(), m.killSwitch() ? 1 : 0, r.marketEvents(), r.totalEvents(), elapsedMs};
            for (int i = 0; i < v.length; i++) ps.setObject(i + 1, v[i]);
            ps.executeUpdate();
        }
        try (Statement s = conn.createStatement(); ResultSet keys = s.executeQuery("SELECT last_insert_rowid()")) {
            keys.next();
            id = keys.getLong(1);
        }
        conn.setAutoCommit(false);
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO equity VALUES (?,?,?,?)")) {
            for (EquityPoint p : r.equity()) {
                ps.setLong(1, id);
                ps.setLong(2, p.timestamp());
                ps.setDouble(3, p.equity());
                ps.setLong(4, p.position());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        conn.commit();
        conn.setAutoCommit(true);
        return id;
    }

    /** Writes the result of a SQL query as CSV. */
    public void exportCsv(String sql, Path out) throws SQLException, IOException {
        Files.createDirectories(out.toAbsolutePath().getParent());
        try (Statement s = conn.createStatement(); ResultSet rs = s.executeQuery(sql);
             PrintWriter w = new PrintWriter(Files.newBufferedWriter(out))) {
            ResultSetMetaData md = rs.getMetaData();
            int n = md.getColumnCount();
            StringBuilder header = new StringBuilder();
            for (int i = 1; i <= n; i++) header.append(i > 1 ? "," : "").append(md.getColumnLabel(i));
            w.println(header);
            while (rs.next()) {
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= n; i++) {
                    Object o = rs.getObject(i);
                    String cell = o instanceof Double d ? String.format(Locale.ROOT, "%.6f", d) : String.valueOf(o);
                    if (cell.contains(",")) cell = "\"" + cell + "\"";
                    row.append(i > 1 ? "," : "").append(cell);
                }
                w.println(row);
            }
        }
    }
}
