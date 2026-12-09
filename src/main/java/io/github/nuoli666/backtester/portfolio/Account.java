package io.github.nuoli666.backtester.portfolio;

import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Units;

/** Cash and position bookkeeping. Cash in USDT, position in lots (1e-8 BTC). */
public final class Account {
    private final double initialCash;
    private double cash;
    private long position;
    private double fees;
    private double tradedNotional;
    private long fillCount;

    public Account(double initialCash) {
        this.initialCash = initialCash;
        this.cash = initialCash;
    }

    public void apply(Fill f) {
        cash -= f.side().sign() * f.notional();
        cash -= f.fee();
        position += f.side().sign() * f.quantity();
        fees += f.fee();
        tradedNotional += f.notional();
        fillCount++;
    }

    /** Cash plus the position marked at {@code priceTicks}. */
    public double equity(long priceTicks) {
        return cash + Units.notional(priceTicks, position);
    }

    public double pnl(long priceTicks) {
        return equity(priceTicks) - initialCash;
    }

    public double initialCash() { return initialCash; }
    public double cash() { return cash; }
    public long position() { return position; }
    public double fees() { return fees; }
    public double tradedNotional() { return tradedNotional; }
    public long fillCount() { return fillCount; }
}
