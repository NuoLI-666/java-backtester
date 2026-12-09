package io.github.nuoli666.backtester.report;

import io.github.nuoli666.backtester.engine.BacktestResult;
import io.github.nuoli666.backtester.engine.EquityPoint;
import io.github.nuoli666.backtester.model.Fill;
import java.util.List;

/**
 * Performance metrics of one run.
 *
 * <ul>
 *   <li>Sharpe: mean / standard deviation of 1-minute equity changes, annualised with
 *       sqrt(525,600) minutes per year (crypto trades 24/7), risk-free rate 0;
 *   <li>max drawdown: largest fall of the 1-minute equity curve from its running peak;
 *   <li>fill ratio: filled quantity / quantity of orders that reached the exchange;
 *   <li>turnover: traded notional / initial capital.
 * </ul>
 */
public record Metrics(
        double pnl,
        double returnPct,
        double sharpe,
        double maxDrawdown,
        double maxDrawdownPct,
        double fillRatio,
        double turnover,
        double fees,
        long fills,
        long makerFills,
        long rejectedOrders,
        boolean killSwitch) {

    static final double MINUTES_PER_YEAR = 365.0 * 24 * 60;

    public static Metrics of(BacktestResult r) {
        List<EquityPoint> eq = r.equity();
        double mean = 0, m2 = 0;
        int n = 0;
        double prev = r.initialCash(), peak = r.initialCash(), maxDd = 0;
        for (EquityPoint p : eq) {
            double d = p.equity() - prev;
            prev = p.equity();
            n++;
            double delta = d - mean; // Welford
            mean += delta / n;
            m2 += delta * (d - mean);
            peak = Math.max(peak, p.equity());
            maxDd = Math.max(maxDd, peak - p.equity());
        }
        double sd = n > 1 ? Math.sqrt(m2 / (n - 1)) : 0;
        double sharpe = sd > 0 ? mean / sd * Math.sqrt(MINUTES_PER_YEAR) : 0;
        long maker = r.fills().stream().filter(f -> f.liquidity() == Fill.Liquidity.MAKER).count();
        double fillRatio = r.acceptedQuantity() > 0 ? (double) r.filledQuantity() / r.acceptedQuantity() : 0;
        return new Metrics(r.pnl(), 100 * r.pnl() / r.initialCash(), sharpe, maxDd, 100 * maxDd / r.initialCash(),
                fillRatio, r.tradedNotional() / r.initialCash(), r.fees(), r.fills().size(), maker,
                r.rejectedOrders(), r.killSwitchTriggered());
    }
}
