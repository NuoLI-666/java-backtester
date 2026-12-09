package io.github.nuoli666.backtester;

import static org.junit.jupiter.api.Assertions.*;

import io.github.nuoli666.backtester.data.Bar;
import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.Backtester;
import io.github.nuoli666.backtester.engine.EquityPoint;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.exchange.ExchangeConfig;
import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Side;
import io.github.nuoli666.backtester.model.Units;
import io.github.nuoli666.backtester.strategy.FixedSpreadMarketMaker;
import io.github.nuoli666.backtester.strategy.MovingAverageCrossover;
import io.github.nuoli666.backtester.strategy.Strategy;
import io.github.nuoli666.backtester.strategy.StrategyContext;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EngineTest {
    private static final ExchangeConfig FEES = new ExchangeConfig(1.0, 5.0, 5_000);

    /** Wraps a strategy and records every callback and every decision with its timestamp. */
    private static final class Recorder implements Strategy {
        final Strategy inner;
        final List<String> log = new ArrayList<>();
        long lastSeen = Long.MIN_VALUE;

        Recorder(Strategy inner) {
            this.inner = inner;
        }

        @Override
        public String name() {
            return inner.name();
        }

        private void check(long eventTime, StrategyContext ctx) {
            assertTrue(eventTime <= ctx.now(), "strategy saw an event from the future");
            assertTrue(ctx.now() >= lastSeen, "clock went backwards");
            lastSeen = ctx.now();
        }

        @Override
        public void onTrade(MarketEvent t, StrategyContext ctx) {
            check(t.timestamp(), ctx);
            int before = ctx.openOrders().size();
            inner.onTrade(t, ctx);
            log.add(ctx.now() + " trade " + t.tradeId() + " pos=" + ctx.position() + " orders " + before + "->" + ctx.openOrders().size());
        }

        @Override
        public void onBar(Bar b, StrategyContext ctx) {
            check(b.startTime(), ctx);
            assertTrue(b.startTime() + Units.MICROS_PER_MINUTE <= ctx.now() || ctx.now() == lastSeen,
                    "bar delivered before it was complete");
            inner.onBar(b, ctx);
            log.add(ctx.now() + " bar " + b.close() + " pos=" + ctx.position() + " orders=" + ctx.openOrders().size());
        }

        @Override
        public void onFill(Fill f, StrategyContext ctx) {
            check(f.timestamp(), ctx);
            inner.onFill(f, ctx);
            log.add(ctx.now() + " fill " + f);
        }
    }

    /** Tight quotes (0.1 bp = 90 ticks at 90,000 USDT) so the synthetic tapes trade through them. */
    private static Strategy marketMaker() {
        return new FixedSpreadMarketMaker(0.1, 1_000_000, 5_000_000, 30_000_000, 10.0);
    }

    private static Strategy crossover() {
        return new MovingAverageCrossover(5, 20, 1_000_000);
    }

    @Test
    void noLookAheadDecisionsBeforeCutoffIgnoreTheFuture() {
        List<MarketEvent> tape = Synthetic.tape(7, 6_000);
        long cutoff = tape.get(3_000).timestamp();
        List<MarketEvent> altered = Synthetic.alteredAfter(tape, cutoff, 5_000);
        for (boolean mm : new boolean[] {true, false}) {
            Recorder a = new Recorder(mm ? marketMaker() : crossover());
            Recorder b = new Recorder(mm ? marketMaker() : crossover());
            new Backtester(a, FEES, 100_000).run(tape.iterator());
            new Backtester(b, FEES, 100_000).run(altered.iterator());
            List<String> beforeA = a.log.stream().filter(s -> Long.parseLong(s.split(" ")[0]) < cutoff).toList();
            List<String> beforeB = b.log.stream().filter(s -> Long.parseLong(s.split(" ")[0]) < cutoff).toList();
            assertFalse(beforeA.isEmpty());
            assertEquals(beforeA, beforeB, "decisions before the cutoff depend on later data");
            assertNotEquals(a.log, b.log); // sanity: the future does differ
        }
    }

    @Test
    void pnlIsConservedFromTheFillLedger() {
        for (Strategy s : List.of(marketMaker(), crossover())) {
            BacktestResult r = new Backtester(s, FEES, 100_000).run(Synthetic.tape(11, 8_000).iterator());
            assertFalse(r.fills().isEmpty(), s.name() + " never traded");
            double cash = r.initialCash();
            long pos = 0;
            double fees = 0;
            for (Fill f : r.fills()) {
                cash -= f.side().sign() * f.notional() + f.fee();
                pos += f.side().sign() * f.quantity();
                fees += f.fee();
            }
            double pnl = cash + Units.notional(r.lastPrice(), pos) - r.initialCash();
            assertEquals(pos, r.position());
            assertEquals(fees, r.fees(), 1e-9);
            assertEquals(pnl, r.pnl(), 1e-6);
            // Change in (cash + marked position) over the run equals PnL.
            List<EquityPoint> eq = r.equity();
            assertEquals(r.finalEquity(), eq.get(eq.size() - 1).equity(), 1e-6);
            assertTrue(fees > 0);
        }
    }

    @Test
    void ordersOnlyBecomeActiveAfterLatency() {
        long latency = 50_000; // 50 ms
        List<MarketEvent> tape = List.of(
                new MarketEvent(Synthetic.START, 1, 10_000, 1_000, false),
                new MarketEvent(Synthetic.START + 20_000, 2, 9_000, 1_000, false), // before arrival
                new MarketEvent(Synthetic.START + 60_000, 3, 9_000, 1_000, false)); // after arrival
        List<Long> fillTimes = new ArrayList<>();
        Strategy s = new Strategy() {
            boolean sent;

            @Override
            public String name() {
                return "probe";
            }

            @Override
            public void onTrade(MarketEvent t, StrategyContext ctx) {
                if (!sent) {
                    ctx.submitLimit(Side.BUY, 10_000, 500);
                    sent = true;
                }
            }

            @Override
            public void onFill(Fill f, StrategyContext ctx) {
                fillTimes.add(f.timestamp());
            }
        };
        BacktestResult r = new Backtester(s, ExchangeConfig.noFees(latency), 1_000).run(tape.iterator());
        assertEquals(List.of(Synthetic.START + 60_000), fillTimes);
        assertEquals(500, r.position());
    }

    @Test
    void crossoverFollowsTheTrend() {
        List<MarketEvent> up = new ArrayList<>();
        for (int i = 0; i < 40 * 60; i++) // one trade per second for 40 minutes, steadily rising
            up.add(new MarketEvent(Synthetic.START + i * 1_000_000L, i, 9_000_000 + i, 1_000, false));
        BacktestResult r = new Backtester(crossover(), ExchangeConfig.noFees(0), 100_000).run(up.iterator());
        assertEquals(1_000_000, r.position());
    }

    @Test
    void marketMakerRespectsInventoryLimit() {
        // Price falls steadily: the bid keeps getting hit and inventory builds up to the cap.
        List<MarketEvent> down = new ArrayList<>();
        for (int i = 0; i < 3_000; i++)
            down.add(new MarketEvent(Synthetic.START + i * 500_000L, i, 9_000_000 - 20L * i, 10_000_000, false));
        BacktestResult r = new Backtester(marketMaker(), ExchangeConfig.noFees(0), 100_000).run(down.iterator());
        assertTrue(r.position() > 0);
        assertTrue(r.position() <= 5_000_000);
    }
}
