package io.github.nuoli666.backtester.risk;

import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;

/**
 * Pre-trade limits and a drawdown kill-switch.
 *
 * <ul>
 *   <li>max order size: a single order above {@code maxOrderLots} is rejected;
 *   <li>max position: an order is rejected if, together with the strategy's other open orders on
 *       the same side, it could take |position| above {@code maxPositionLots};
 *   <li>kill-switch: once equity falls {@code maxDrawdown} USDT below its running peak, the engine
 *       cancels all orders, flattens the position and the strategy is switched off.
 * </ul>
 */
public final class RiskManager implements RiskControl {
    private final long maxPositionLots;
    private final long maxOrderLots;
    private final double maxDrawdown;
    private double peak = Double.NEGATIVE_INFINITY;
    private boolean killed;
    private long killedAt = -1;
    private long rejected;

    public RiskManager(long maxPositionLots, long maxOrderLots, double maxDrawdownUsdt) {
        this.maxPositionLots = maxPositionLots;
        this.maxOrderLots = maxOrderLots;
        this.maxDrawdown = maxDrawdownUsdt;
    }

    @Override
    public boolean allowOrder(Side side, OrderType type, long priceTicks, long quantity, long position, long openBuy,
                              long openSell) {
        boolean ok = !killed && quantity <= maxOrderLots;
        if (ok && side == Side.BUY) ok = position + openBuy + quantity <= maxPositionLots;
        if (ok && side == Side.SELL) ok = position - openSell - quantity >= -maxPositionLots;
        if (!ok) rejected++;
        return ok;
    }

    @Override
    public boolean onEquity(long timestamp, double equity) {
        peak = Math.max(peak, equity);
        if (!killed && peak - equity > maxDrawdown) {
            killed = true;
            killedAt = timestamp;
        }
        return killed;
    }

    @Override
    public boolean killed() {
        return killed;
    }

    public long killedAt() {
        return killedAt;
    }

    @Override
    public long rejectedOrders() {
        return rejected;
    }
}
