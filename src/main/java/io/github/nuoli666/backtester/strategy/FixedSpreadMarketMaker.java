package io.github.nuoli666.backtester.strategy;

import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.model.Fill;
import io.github.nuoli666.backtester.model.Side;

/**
 * Quotes a bid and an ask {@code halfSpreadBp} around the last trade price. Quotes are replaced
 * after a fill, when the reference price has moved by more than {@code repriceBp}, or after
 * {@code refreshMicros}. A side is not quoted if a fill there would push |inventory| above
 * {@code maxInventory}.
 */
public final class FixedSpreadMarketMaker implements Strategy {
    private final double halfSpreadBp;
    private final long quantity;
    private final long maxInventory;
    private final long refreshMicros;
    private final double repriceBp;
    private long quotedReference;
    private long quotedAt = Long.MIN_VALUE;
    private boolean requote = true;

    public FixedSpreadMarketMaker(double halfSpreadBp, long quantityLots, long maxInventoryLots, long refreshMicros,
                                  double repriceBp) {
        this.halfSpreadBp = halfSpreadBp;
        this.quantity = quantityLots;
        this.maxInventory = maxInventoryLots;
        this.refreshMicros = refreshMicros;
        this.repriceBp = repriceBp;
    }

    @Override
    public String name() {
        return "FixedSpreadMarketMaker(" + halfSpreadBp + "bp)";
    }

    @Override
    public void onTrade(MarketEvent trade, StrategyContext ctx) {
        long ref = trade.priceTicks();
        boolean moved = quotedReference > 0
                && Math.abs(ref - quotedReference) * 10_000.0 > repriceBp * quotedReference;
        boolean stale = ctx.now() - quotedAt >= refreshMicros;
        if (!(requote || moved || stale)) return;

        for (LiveOrder o : ctx.openOrders()) ctx.cancel(o.id());
        long bid = (long) Math.floor(ref * (1.0 - halfSpreadBp / 10_000.0));
        long ask = (long) Math.ceil(ref * (1.0 + halfSpreadBp / 10_000.0));
        long pos = ctx.position();
        if (pos + quantity <= maxInventory) ctx.submitLimit(Side.BUY, bid, quantity);
        if (pos - quantity >= -maxInventory) ctx.submitLimit(Side.SELL, ask, quantity);
        quotedReference = ref;
        quotedAt = ctx.now();
        requote = false;
    }

    @Override
    public void onFill(Fill fill, StrategyContext ctx) {
        requote = true;
    }
}
