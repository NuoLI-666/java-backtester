package io.github.nuoli666.backtester.data;

import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.model.Units;
import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Streams Binance spot aggTrades (data.binance.vision) as {@link MarketEvent}s, one line at a
 * time, from a .csv file or directly from the monthly .zip archive.
 *
 * <p>Columns: agg_trade_id, price, quantity, first_trade_id, last_trade_id, transact_time,
 * is_buyer_maker, is_best_match. Binance switched spot timestamps from milliseconds to
 * microseconds on 2025-01-01; both are accepted and converted to microseconds.
 */
public final class AggTradeCsvReader implements Iterator<MarketEvent>, Closeable {
    private static final long MICROSECOND_THRESHOLD = 100_000_000_000_000L; // 1e14

    private final BufferedReader reader;
    private MarketEvent next;
    private long lines;

    public AggTradeCsvReader(InputStream in) {
        this.reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII), 1 << 16);
        advance();
    }

    public static AggTradeCsvReader open(Path path) throws IOException {
        InputStream in = Files.newInputStream(path);
        if (path.toString().endsWith(".zip")) {
            ZipInputStream zip = new ZipInputStream(in);
            ZipEntry entry = zip.getNextEntry();
            if (entry == null) throw new IOException("empty zip: " + path);
            in = zip;
        }
        return new AggTradeCsvReader(in);
    }

    /** Parses one CSV line; returns null for a header line. */
    static MarketEvent parse(String line) {
        if (line.isEmpty() || line.charAt(0) < '0' || line.charAt(0) > '9') return null;
        int[] comma = new int[7];
        int k = 0;
        for (int i = 0; i < line.length() && k < 7; i++) if (line.charAt(i) == ',') comma[k++] = i;
        if (k < 6) throw new IllegalArgumentException("bad aggTrade line: " + line);
        long id = Long.parseLong(line, 0, comma[0], 10);
        long price = Units.parseFixed(line, comma[0] + 1, comma[1], 2);
        long qty = Units.parseFixed(line, comma[1] + 1, comma[2], 8);
        long time = Long.parseLong(line, comma[4] + 1, comma[5], 10);
        if (time < MICROSECOND_THRESHOLD) time *= Units.MICROS_PER_MILLI;
        int end = k > 6 ? comma[6] : line.length();
        char c = line.charAt(comma[5] + 1);
        boolean buyerIsMaker = c == 'T' || c == 't' || (c == '1' && end == comma[5] + 2);
        return new MarketEvent(time, id, price, qty, buyerIsMaker);
    }

    private void advance() {
        try {
            String line;
            next = null;
            while (next == null && (line = reader.readLine()) != null) {
                lines++;
                next = parse(line);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public boolean hasNext() {
        return next != null;
    }

    @Override
    public MarketEvent next() {
        if (next == null) throw new NoSuchElementException();
        MarketEvent e = next;
        advance();
        return e;
    }

    /** Timestamp of the next event without consuming it, or Long.MAX_VALUE at the end. */
    public long peekTime() {
        return next == null ? Long.MAX_VALUE : next.timestamp();
    }

    public long linesRead() {
        return lines;
    }

    @Override
    public void close() throws IOException {
        reader.close();
    }
}
