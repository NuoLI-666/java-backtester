package io.github.nuoli666.backtester.bench;

import io.github.nuoli666.backtester.book.OrderBook;
import io.github.nuoli666.backtester.model.Order;
import io.github.nuoli666.backtester.model.Side;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Matching-engine throughput on a synthetic message stream (seeded, identical every run):
 * 60% limit orders within +/-20 ticks of a drifting mid, 25% cancels of a random live order and
 * 15% market orders. One invocation replays all {@value #MESSAGES} messages into an empty book;
 * the score is messages per second.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(1)
public class OrderBookBenchmark {
    static final int MESSAGES = 1_000_000;

    private record Msg(int kind, long id, Side side, long price, long qty) {}

    private final List<Msg> messages = new ArrayList<>(MESSAGES);
    private Order[] orders;

    @Setup(Level.Trial)
    public void generate() {
        SplittableRandom rng = new SplittableRandom(20261209);
        List<Long> live = new ArrayList<>();
        long mid = 9_000_000;
        long nextId = 1;
        for (int i = 0; i < MESSAGES; i++) {
            mid += rng.nextInt(-2, 3);
            int r = rng.nextInt(100);
            Side side = rng.nextBoolean() ? Side.BUY : Side.SELL;
            if (r < 60 || live.isEmpty()) {
                long offset = rng.nextInt(0, 21);
                long price = side == Side.BUY ? mid - offset : mid + offset;
                messages.add(new Msg(0, nextId, side, price, rng.nextLong(1_000, 5_000_000)));
                live.add(nextId++);
            } else if (r < 85) {
                int k = rng.nextInt(live.size());
                long id = live.get(k);
                live.set(k, live.get(live.size() - 1));
                live.remove(live.size() - 1);
                messages.add(new Msg(1, id, side, 0, 0));
            } else {
                messages.add(new Msg(2, nextId++, side, 0, rng.nextLong(1_000, 10_000_000)));
            }
        }
        orders = new Order[MESSAGES];
    }

    @Setup(Level.Invocation)
    public void freshOrders() {
        for (int i = 0; i < MESSAGES; i++) {
            Msg m = messages.get(i);
            orders[i] = switch (m.kind) {
                case 0 -> Order.limit(m.id, m.side, m.price, m.qty, i);
                case 2 -> Order.market(m.id, m.side, m.qty, i);
                default -> null;
            };
        }
    }

    @Benchmark
    @OperationsPerInvocation(MESSAGES)
    public void processMessages(Blackhole bh) {
        OrderBook book = new OrderBook();
        long filled = 0;
        for (int i = 0; i < MESSAGES; i++) {
            Order o = orders[i];
            if (o == null) bh.consume(book.cancel(messages.get(i).id));
            else filled += book.submit(o, null);
        }
        bh.consume(filled);
        bh.consume(book.size());
    }
}
