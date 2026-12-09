package io.github.nuoli666.backtester.strategy;

import io.github.nuoli666.backtester.data.Bar;
import io.github.nuoli666.backtester.event.MarketEvent;
import io.github.nuoli666.backtester.model.Fill;

/** Event callbacks of a trading strategy. Default implementations do nothing. */
public interface Strategy {
    String name();

    default void onTrade(MarketEvent trade, StrategyContext ctx) {}

    /** Called when a 1-minute bar is complete (after the first trade of the next minute). */
    default void onBar(Bar bar, StrategyContext ctx) {}

    default void onFill(Fill fill, StrategyContext ctx) {}
}
