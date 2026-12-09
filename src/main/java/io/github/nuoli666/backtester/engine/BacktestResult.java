package io.github.nuoli666.backtester.engine;

import io.github.nuoli666.backtester.model.Fill;
import java.util.List;

/** Raw output of one run; metrics are computed by {@code report.Metrics}. */
public record BacktestResult(
        String strategy,
        double initialCash,
        double finalEquity,
        double cash,
        long position,
        long lastPrice,
        double fees,
        double tradedNotional,
        long acceptedQuantity,
        long filledQuantity,
        long rejectedOrders,
        boolean killSwitchTriggered,
        long marketEvents,
        long totalEvents,
        long firstTimestamp,
        long lastTimestamp,
        List<EquityPoint> equity,
        List<Fill> fills) {

    public double pnl() {
        return finalEquity - initialCash;
    }
}
