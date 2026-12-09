package io.github.nuoli666.backtester.exchange;

/**
 * Fee and latency settings of the simulated exchange.
 *
 * @param makerFeeBp fee on passive (resting) fills, in basis points of notional
 * @param takerFeeBp fee on aggressive (market order) fills, in basis points of notional
 * @param latencyMicros one-way delay between a strategy request and its arrival at the exchange
 */
public record ExchangeConfig(double makerFeeBp, double takerFeeBp, long latencyMicros) {
    public static ExchangeConfig noFees(long latencyMicros) {
        return new ExchangeConfig(0.0, 0.0, latencyMicros);
    }

    public ExchangeConfig withLatencyMillis(double ms) {
        return new ExchangeConfig(makerFeeBp, takerFeeBp, Math.round(ms * 1000));
    }
}
