package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.data.AggTradeCsvReader;
import io.github.nuoli666.backtester.data.Bar;
import io.github.nuoli666.backtester.data.BarAggregator;
import io.github.nuoli666.backtester.data.SqliteStore;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.model.Units;
import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataTest {

    private static List<MarketEvent> read(String csv) {
        List<MarketEvent> out = new ArrayList<>();
        new AggTradeCsvReader(new ByteArrayInputStream(csv.getBytes(StandardCharsets.US_ASCII))).forEachRemaining(out::add);
        return out;
    }

    @Test
    void readsMillisecondAndMicrosecondTimestamps() {
        List<MarketEvent> ev = read("""
                agg_trade_id,price,quantity,first_trade_id,last_trade_id,transact_time,is_buyer_maker,is_best_match
                100,42000.10000000,0.00150000,200,201,1704067200123,True,True
                101,97123.45000000,1.00000000,202,202,1764547200123456,False,True
                """);
        assertEquals(2, ev.size());
        assertEquals(1704067200123000L, ev.get(0).timestamp());
        assertEquals(4200010L, ev.get(0).priceTicks());
        assertEquals(150_000L, ev.get(0).quantity());
        assertTrue(ev.get(0).buyerIsMaker());
        assertEquals(1764547200123456L, ev.get(1).timestamp());
        assertFalse(ev.get(1).buyerIsMaker());
    }

    @Test
    void readsZipArchive(@TempDir Path dir) throws Exception {
        Path zip = dir.resolve("BTCUSDT-aggTrades-test.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("BTCUSDT-aggTrades-test.csv"));
            OutputStream o = z;
            o.write("1,100.00,1.0,1,1,1704067200000,False,True\n2,101.00,2.0,2,2,1704067201000,True,True\n"
                    .getBytes(StandardCharsets.US_ASCII));
            z.closeEntry();
        }
        try (AggTradeCsvReader r = AggTradeCsvReader.open(zip)) {
            assertEquals(1704067200000000L, r.peekTime());
            assertEquals(1, r.next().tradeId());
            assertEquals(2, r.next().tradeId());
            assertFalse(r.hasNext());
        }
    }

    @Test
    void streamingBarsMatchSqlBars(@TempDir Path dir) throws Exception {
        Random rng = new Random(42);
        List<MarketEvent> trades = new ArrayList<>();
        long ts = 1_700_000_000_000_000L;
        long px = 3_000_000L;
        for (int i = 0; i < 5000; i++) {
            ts += 1 + rng.nextInt(90_000_000); // up to 90 s between trades: some empty minutes
            px += rng.nextInt(201) - 100;
            trades.add(new MarketEvent(ts, i, px, 1 + rng.nextInt(1_000_000), rng.nextBoolean()));
        }
        BarAggregator agg = new BarAggregator(Units.MICROS_PER_MINUTE);
        List<Bar> streamed = new ArrayList<>();
        for (MarketEvent e : trades) {
            Bar b = agg.onTrade(e);
            if (b != null) {
                assertTrue(b.startTime() + Units.MICROS_PER_MINUTE <= e.timestamp(), "bar released early");
                streamed.add(b);
            }
        }
        streamed.add(agg.current());
        try (SqliteStore db = new SqliteStore(dir.resolve("t.db").toString())) {
            assertEquals(5000, db.importTrades(trades.iterator()));
            assertEquals(streamed.size(), db.buildMinuteBars());
            assertEquals(streamed, db.readMinuteBars());
        }
    }
}
