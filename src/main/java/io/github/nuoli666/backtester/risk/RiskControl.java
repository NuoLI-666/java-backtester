package io.github.nuoli666.backtester.risk;

import io.github.nuoli666.backtester.model.OrderType;
import io.github.nuoli666.backtester.model.Side;

/** Hooks the engine calls before every order and after every mark-to-market. */
public interface RiskControl {
    /**
     * @param position current position in lots
     * @param openBuy remaining quantity of the strategy's open buy orders
     * @param openSell remaining quantity of the strategy's open sell orders
     */
    boolean allowOrder(Side side, OrderType type, long priceTicks, long quantity, long position, long openBuy, long openSell);

    /** Called with the marked equity; returns true once the kill-switch is (or has been) triggered. */
    boolean onEquity(long timestamp, double equity);

    boolean killed();

    long rejectedOrders();

    RiskControl NONE = new RiskControl() {
        @Override
        public boolean allowOrder(Side s, OrderType t, long p, long q, long pos, long ob, long os) {
            return true;
        }

        @Override
        public boolean onEquity(long timestamp, double equity) {
            return false;
        }

        @Override
        public boolean killed() {
            return false;
        }

        @Override
        public long rejectedOrders() {
            return 0;
        }
    };
}
