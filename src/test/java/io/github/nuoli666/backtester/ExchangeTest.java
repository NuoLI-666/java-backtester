package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.event.OrderEvent;
import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.exchange.SimulatedExchange;
import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Order;
import io.github.nuoli666.backtester.model.Side;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExchangeTest {
    private final List<Fill> fills = new ArrayList<>();
    private final SimulatedExchange ex = new SimulatedExchange(new ExchangeConfig(1.0, 5.0, 0), fills::add);

    private static MarketEvent trade(long ts, long price, long qty) {
        return new MarketEvent(ts, ts, price, qty, false);
    }

    @Test
    void restingBidFillsOnlyWhenTradedThrough() {
        ex.onOrderEvent(OrderEvent.submit(1, Order.limit(1, Side.BUY, 10_000, 100, 1)));
        ex.onMarketEvent(trade(2, 10_000, 500)); // at the bid: queue position unknown, no fill
        assertTrue(fills.isEmpty());
        ex.onMarketEvent(trade(3, 9_999, 30)); // through the bid: partial fill, capped by trade size
        assertEquals(1, fills.size());
        Fill f = fills.get(0);
        assertEquals(10_000, f.priceTicks()); // filled at our limit, not the trade price
        assertEquals(30, f.quantity());
        assertEquals(Fill.Liquidity.MAKER, f.liquidity());
        assertEquals(f.notional() * 1.0 / 10_000, f.fee(), 1e-15);
        assertTrue(ex.isResting(1));
        ex.onMarketEvent(trade(4, 9_990, 1_000));
        assertEquals(70, fills.get(1).quantity());
        assertFalse(ex.isResting(1));
    }

    @Test
    void askFillsWhenTradeAboveIt() {
        ex.onOrderEvent(OrderEvent.submit(1, Order.limit(1, Side.SELL, 10_000, 100, 1)));
        ex.onMarketEvent(trade(2, 10_001, 1_000));
        assertEquals(100, fills.get(0).quantity());
        assertEquals(Side.SELL, fills.get(0).side());
    }

    @Test
    void marketOrderTakesNextTradePriceAndPaysTakerFee() {
        ex.onOrderEvent(OrderEvent.submit(5, Order.market(1, Side.BUY, 250, 5)));
        assertTrue(fills.isEmpty());
        ex.onMarketEvent(trade(6, 10_050, 1));
        Fill f = fills.get(0);
        assertEquals(10_050, f.priceTicks());
        assertEquals(250, f.quantity()); // full size, liquidity assumed sufficient
        assertEquals(Fill.Liquidity.TAKER, f.liquidity());
        assertEquals(f.notional() * 5.0 / 10_000, f.fee(), 1e-15);
    }

    @Test
    void cancelledOrderIsNeverFilled() {
        ex.onOrderEvent(OrderEvent.submit(1, Order.limit(1, Side.BUY, 10_000, 100, 1)));
        assertTrue(ex.onOrderEvent(OrderEvent.cancel(2, 1)));
        assertFalse(ex.onOrderEvent(OrderEvent.cancel(3, 1)));
        ex.onMarketEvent(trade(4, 9_000, 1_000));
        assertTrue(fills.isEmpty());
        assertEquals(100, ex.acceptedQuantity());
        assertEquals(0, ex.filledQuantity());
    }
}
