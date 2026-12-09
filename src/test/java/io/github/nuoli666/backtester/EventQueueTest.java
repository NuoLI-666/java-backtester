package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.event.EventQueue;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.model.Units;
import org.junit.jupiter.api.Test;

class EventQueueTest {

    @Test
    void popsInTimestampOrderAndKeepsInsertionOrderOnTies() {
        EventQueue q = new EventQueue();
        q.push(new MarketEvent(30, 1, 100, 1, false));
        q.push(new MarketEvent(10, 2, 100, 1, false));
        q.push(new MarketEvent(20, 3, 100, 1, false));
        q.push(new MarketEvent(10, 4, 100, 1, false));
        assertEquals(10, q.peekTime());
        assertEquals(2, ((MarketEvent) q.pop()).tradeId());
        assertEquals(4, ((MarketEvent) q.pop()).tradeId());
        assertEquals(3, ((MarketEvent) q.pop()).tradeId());
        assertEquals(1, ((MarketEvent) q.pop()).tradeId());
        assertTrue(q.isEmpty());
        assertNull(q.pop());
        assertEquals(Long.MAX_VALUE, q.peekTime());
    }

    @Test
    void parsesFixedPointWithoutFloatingPoint() {
        assertEquals(9712345L, Units.parseFixed("97123.45000000", 0, 14, 2));
        assertEquals(123L, Units.parseFixed("0.00000123", 0, 10, 8));
        assertEquals(200_000_000L, Units.parseFixed("2", 0, 1, 8));
        assertEquals(150L, Units.parseFixed("1.5", 0, 3, 2));
        assertThrows(NumberFormatException.class, () -> Units.parseFixed("1.234", 0, 5, 2));
        assertThrows(NumberFormatException.class, () -> Units.parseFixed("1a", 0, 2, 2));
        assertEquals(97123.45 * 0.5, Units.notional(9712345L, 50_000_000L), 1e-9);
    }
}
