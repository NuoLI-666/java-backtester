package io.github.nuoli666.backtester.event;

import java.util.PriorityQueue;

/**
 * Events ordered by timestamp; events with equal timestamps keep their insertion order
 * (a sequence number breaks ties), so the simulation is deterministic.
 */
public final class EventQueue {
    private record Entry(long timestamp, long sequence, Event event) {}

    private final PriorityQueue<Entry> heap = new PriorityQueue<>((a, b) -> {
        int c = Long.compare(a.timestamp, b.timestamp);
        return c != 0 ? c : Long.compare(a.sequence, b.sequence);
    });
    private long sequence;

    public void push(Event e) {
        heap.add(new Entry(e.timestamp(), sequence++, e));
    }

    public Event pop() {
        Entry e = heap.poll();
        return e == null ? null : e.event;
    }

    /** Timestamp of the next event, or {@link Long#MAX_VALUE} when empty. */
    public long peekTime() {
        Entry e = heap.peek();
        return e == null ? Long.MAX_VALUE : e.timestamp;
    }

    public boolean isEmpty() {
        return heap.isEmpty();
    }

    public int size() {
        return heap.size();
    }
}
