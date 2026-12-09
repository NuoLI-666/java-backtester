package io.github.nuoli666.backtester.data;

import io.github.nuoli666.backtester.event.MarketEvent;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** SQLite storage (JDBC) for raw trades, SQL-built 1-minute bars and backtest results. */
public final class SqliteStore implements AutoCloseable {
    private final Connection conn;

    public SqliteStore(String path) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + path);
        try (Statement s = conn.createStatement()) {
            s.execute("PRAGMA journal_mode=OFF");
            s.execute("PRAGMA synchronous=OFF");
        }
    }

    public Connection connection() {
        return conn;
    }

    /** Loads trades into table {@code trades}; returns the number of rows inserted. */
    public long importTrades(Iterator<MarketEvent> trades) throws SQLException {
        try (Statement s = conn.createStatement()) {
            s.execute("DROP TABLE IF EXISTS trades");
            s.execute("CREATE TABLE trades (trade_id INTEGER PRIMARY KEY, ts INTEGER NOT NULL, "
                    + "price INTEGER NOT NULL, qty INTEGER NOT NULL, buyer_is_maker INTEGER NOT NULL)");
        }
        conn.setAutoCommit(false);
        long n = 0;
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO trades VALUES (?,?,?,?,?)")) {
            while (trades.hasNext()) {
                MarketEvent e = trades.next();
                ps.setLong(1, e.tradeId());
                ps.setLong(2, e.timestamp());
                ps.setLong(3, e.priceTicks());
                ps.setLong(4, e.quantity());
                ps.setInt(5, e.buyerIsMaker() ? 1 : 0);
                ps.addBatch();
                if (++n % 100_000 == 0) ps.executeBatch();
            }
            ps.executeBatch();
        }
        conn.commit();
        conn.setAutoCommit(true);
        return n;
    }

    /**
     * Builds table {@code bars_1m} in SQL: one row per minute with at least one trade; open and
     * close are the prices of the first and last trade (by trade id) of the minute.
     */
    public long buildMinuteBars() throws SQLException {
        try (Statement s = conn.createStatement()) {
            s.execute("DROP TABLE IF EXISTS bars_1m");
            s.execute("""
                    CREATE TABLE bars_1m AS
                    WITH g AS (
                        SELECT ts / 60000000 AS minute, MIN(trade_id) AS first_id, MAX(trade_id) AS last_id,
                               MAX(price) AS high, MIN(price) AS low, SUM(qty) AS volume, COUNT(*) AS trades
                        FROM trades GROUP BY minute)
                    SELECT g.minute * 60000000 AS start_ts, f.price AS open, g.high, g.low, l.price AS close,
                           g.volume, g.trades
                    FROM g JOIN trades f ON f.trade_id = g.first_id JOIN trades l ON l.trade_id = g.last_id
                    ORDER BY g.minute""");
            try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM bars_1m")) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public List<Bar> readMinuteBars() throws SQLException {
        List<Bar> out = new ArrayList<>();
        try (Statement s = conn.createStatement();
             ResultSet rs = s.executeQuery("SELECT start_ts, open, high, low, close, volume, trades FROM bars_1m ORDER BY start_ts")) {
            while (rs.next())
                out.add(new Bar(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7)));
        }
        return out;
    }

    @Override
    public void close() throws SQLException {
        conn.close();
    }
}
