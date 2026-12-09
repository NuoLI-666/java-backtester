package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.Backtester;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;
import io.github.nuoli666.backtester.risk.RiskManager;
import io.github.nuoli666.backtester.strategy.Strategy;
import io.github.nuoli666.backtester.strategy.StrategyContext;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RiskTest {

    @Test
    void preTradeLimits() {
        RiskManager r = new RiskManager(1_000, 400, 1e9);
        assertTrue(r.allowOrder(Side.BUY, OrderType.LIMIT, 1, 400, 0, 0, 0));
        assertFalse(r.allowOrder(Side.BUY, OrderType.LIMIT, 1, 401, 0, 0, 0)); // order too large
        assertFalse(r.allowOrder(Side.BUY, OrderType.LIMIT, 1, 300, 500, 300, 0)); // 500+300+300 > 1000
        assertTrue(r.allowOrder(Side.SELL, OrderType.LIMIT, 1, 300, 500, 300, 0)); // reduces risk
        assertFalse(r.allowOrder(Side.SELL, OrderType.MARKET, 0, 400, -700, 0, 0)); // -1100 < -1000
        assertEquals(3, r.rejectedOrders());
    }

    @Test
    void killSwitchCancelsFlattensAndStopsStrategy() {
        // Buy 1 BTC at 90,000 then the price falls 100 USDT per minute.
        List<MarketEvent> tape = new ArrayList<>();
        for (int i = 0; i < 60; i++)
            tape.add(new MarketEvent(Synthetic.START + i * 60_000_000L, i, 9_000_000 - 10_000L * i, 1_000, false));
        int[] callsAfterKill = {0};
        RiskManager risk = new RiskManager(200_000_000, 200_000_000, 500.0);
        Strategy s = new Strategy() {
            boolean bought;

            @Override
            public String name() {
                return "long-and-hold";
            }

            @Override
            public void onTrade(MarketEvent t, StrategyContext ctx) {
                if (risk.killed()) callsAfterKill[0]++;
                if (!bought) {
                    ctx.submitMarket(Side.BUY, 100_000_000);
                    ctx.submitLimit(Side.BUY, 1_000_000, 1_000); // far below market, stays open
                    bought = true;
                }
            }
        };
        BacktestResult r = new Backtester(s, ExchangeConfig.noFees(0), 200_000, risk, true).run(tape.iterator());
        assertTrue(r.killSwitchTriggered());
        assertEquals(0, r.position(), "position not flattened");
        assertEquals(0, callsAfterKill[0], "strategy still called after the kill-switch");
        // Bought at 89,900; equity is marked once a minute, so the switch fires at a 600 USDT
        // drawdown (first mark beyond 500) and the flattening order fills one trade later at 89,100.
        assertEquals(-800.0, r.pnl(), 1e-6);
        assertTrue(risk.killedAt() > 0);
    }
}
