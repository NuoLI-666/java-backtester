package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.book.OrderBook;
import io.github.nuoli666.backtester.model.Order;
import io.github.nuoli666.backtester.model.Side;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrderBookTest {

    private record Trade(long resting, long price, long qty) {}

    private final OrderBook book = new OrderBook();
    private final List<Trade> trades = new ArrayList<>();
    private final OrderBook.TradeListener record = (r, i, p, q) -> trades.add(new Trade(r.id(), p, q));

    @Test
    void priceTimePriority() {
        book.submit(Order.limit(1, Side.SELL, 101, 5, 1), record);
        book.submit(Order.limit(2, Side.SELL, 100, 5, 2), record);
        book.submit(Order.limit(3, Side.SELL, 100, 5, 3), record);
        book.submit(Order.limit(4, Side.BUY, 101, 12, 4), record);
        // Best price first (100), and at 100 the older order 2 before order 3; then 101.
        assertEquals(List.of(new Trade(2, 100, 5), new Trade(3, 100, 5), new Trade(1, 101, 2)), trades);
        assertEquals(101, book.bestAsk());
        assertEquals(3, book.volumeAt(Side.SELL, 101));
        assertFalse(book.contains(4));
    }

    @Test
    void partialFillLeavesRemainderResting() {
        book.submit(Order.limit(1, Side.BUY, 100, 10, 1), record);
        Order sell = Order.limit(2, Side.SELL, 99, 4, 2);
        assertEquals(4, book.submit(sell, record));
        assertTrue(sell.isDone());
        assertEquals(6, book.get(1).remaining());
        assertEquals(new Trade(1, 100, 4), trades.get(0)); // executes at the resting price

        Order bigSell = Order.limit(3, Side.SELL, 100, 10, 3);
        assertEquals(6, book.submit(bigSell, record));
        assertEquals(4, bigSell.remaining());
        assertEquals(100, book.bestAsk()); // remainder now rests on the ask
        assertEquals(-1, book.bestBid());
    }

    @Test
    void marketOrderSweepsLevelsAndNeverRests() {
        book.submit(Order.limit(1, Side.SELL, 100, 3, 1), record);
        book.submit(Order.limit(2, Side.SELL, 102, 3, 2), record);
        Order mkt = Order.market(3, Side.BUY, 10, 3);
        assertEquals(6, book.submit(mkt, record));
        assertEquals(4, mkt.remaining());
        assertEquals(0, book.size());
        assertFalse(book.contains(3));
    }

    @Test
    void cancelRemovesOrderAndEmptyLevel() {
        book.submit(Order.limit(1, Side.BUY, 100, 5, 1), record);
        book.submit(Order.limit(2, Side.BUY, 100, 5, 2), record);
        assertTrue(book.cancel(1));
        assertFalse(book.cancel(1));
        assertEquals(5, book.volumeAt(Side.BUY, 100));
        book.submit(Order.limit(3, Side.SELL, 100, 5, 3), record);
        assertEquals(new Trade(2, 100, 5), trades.get(0)); // cancelled order 1 is skipped
        assertEquals(0, book.levels(Side.BUY));
        assertFalse(book.cancel(2)); // fully filled orders cannot be cancelled
    }

    @Test
    void nonCrossingLimitRests() {
        book.submit(Order.limit(1, Side.BUY, 99, 5, 1), record);
        book.submit(Order.limit(2, Side.SELL, 100, 5, 2), record);
        assertTrue(trades.isEmpty());
        assertEquals(99, book.bestBid());
        assertEquals(100, book.bestAsk());
        assertThrows(IllegalArgumentException.class, () -> book.submit(Order.limit(1, Side.BUY, 98, 1, 3), record));
    }

    @Test
    void fillThroughOnlyFillsStrictlyBetterPrices() {
        book.rest(Order.limit(1, Side.BUY, 101, 5, 1));
        book.rest(Order.limit(2, Side.BUY, 100, 5, 2));
        // A public trade at 100 trades through the 101 bid but not the 100 bid.
        assertEquals(5, book.fillThrough(Side.BUY, 100, 50, record));
        assertEquals(List.of(new Trade(1, 101, 5)), trades);
        assertTrue(book.contains(2));
        // A trade at 99 fills the 100 bid, limited by the trade size.
        assertEquals(2, book.fillThrough(Side.BUY, 99, 2, record));
        assertEquals(3, book.get(2).remaining());
    }
}
