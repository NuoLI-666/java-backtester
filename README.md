# java-backtester

[![CI](https://github.com/NuoLI-666/java-backtester/actions/workflows/ci.yml/badge.svg)](https://github.com/NuoLI-666/java-backtester/actions/workflows/ci.yml)
[![Results](https://github.com/NuoLI-666/java-backtester/actions/workflows/results.yml/badge.svg)](https://github.com/NuoLI-666/java-backtester/actions/workflows/results.yml)

An event-driven backtesting platform in Java 17: it replays a month of Binance BTCUSDT trades, simulates an exchange with a price-time priority order book, fees and latency, runs two strategies under pre-trade risk controls, and stores the performance metrics in SQLite.

<!-- RESULTS:START -->

Results are generated on GitHub Actions by the [Results workflow](.github/workflows/results.yml), which downloads the data, runs `scripts/run_all.sh` and rewrites this section from the files in `results/`. Until it has run, this section stays empty on purpose: no number here is typed by hand.

<!-- RESULTS:END -->

## Architecture

```mermaid
flowchart LR
    CSV[Binance aggTrades<br/>zip / CSV] --> R[AggTradeCsvReader<br/>streaming replay]
    CSV --> DB[(SQLite via JDBC<br/>trades, SQL 1-min bars)]
    R --> L[Backtester event loop]
    Q[EventQueue<br/>orders in flight, fills] <--> L
    L --> X[SimulatedExchange<br/>trade-through fills, fees]
    X --> OB[OrderBook<br/>TreeMap price levels + HashMap index]
    L --> BA[BarAggregator<br/>1-minute bars]
    L --> S[Strategy<br/>MA crossover / market maker]
    S -->|orders, cancels + latency| RK[RiskManager<br/>max position, max order, kill-switch]
    RK --> Q
    X -->|fills| A[Account<br/>cash, position, fees]
    A --> M[Metrics<br/>PnL, Sharpe, drawdown, fill ratio, turnover]
    M --> DB
    M --> OUT[CSV + plots]
```

| Package | Content |
|---|---|
| `event` | `MarketEvent` (public trade), `OrderEvent` (order or cancel reaching the exchange), `FillEvent`; `EventQueue` ordered by timestamp, ties broken by insertion order |
| `data` | streaming reader for the monthly zip, `BarAggregator`, `SqliteStore` (import, 1-minute bars built in SQL) |
| `book` | `OrderBook`: price-time priority, `TreeMap<price, ArrayDeque<Order>>` per side and `HashMap<id, Order>` for O(1) cancel lookup; limit and market orders, cancels, partial fills |
| `exchange` | `SimulatedExchange`: trade-through fill model, maker/taker fees in bp, latency |
| `strategy` | `Strategy` interface, `MovingAverageCrossover` (1-minute bars), `FixedSpreadMarketMaker` (two-sided quotes, inventory limit) |
| `risk` | `RiskManager`: max position and max order size before every order, drawdown kill-switch |
| `report` | `Metrics`, `ResultStore` (SQLite tables `runs` and `equity`, CSV export) |
| `app`, `bench` | command-line entry point and experiment grid; JMH benchmarks |

Prices are integer ticks of 0.01 USDT, quantities integer lots of 1e-8 BTC and time is in microseconds, so the order book and the replay never use floating point.

**No look-ahead.** Market data is pulled one trade at a time and merged with the internal queue by timestamp; strategies are only called with the event being processed, and a 1-minute bar is only released after the first trade of the next minute. A test replays two tapes that are identical up to a cut-off and different afterwards, and checks that every decision taken before the cut-off is identical.

## Data

- **Source:** [data.binance.vision](https://data.binance.vision), spot, `aggTrades`, BTCUSDT, monthly archive (default month 2026-11), checked against Binance's SHA-256 checksum by `scripts/download_data.sh`.
- **Fields used:** aggregate trade id, price, quantity, timestamp, buyer-is-maker flag. Binance timestamps are in milliseconds before 2025 and microseconds since; both are read.
- **Processing:** the archive is streamed directly from the zip for the replay; `Cli import` also loads it into SQLite and builds 1-minute OHLCV bars with SQL (the streaming bars used by strategies are tested to be identical).
- The archive (several hundred MB) is not committed; the download script reproduces it exactly.

## How to run

Requirements: JDK 17+, Maven, Python 3 with matplotlib (plots only), curl.

```bash
git clone https://github.com/NuoLI-666/java-backtester.git
cd java-backtester
mvn -B verify                          # build + JUnit tests
./scripts/download_data.sh 2026-11     # data/BTCUSDT-aggTrades-2026-11.zip
./scripts/run_all.sh 2026-11           # import, replay, experiments, JMH, plots -> results/
python3 scripts/update_readme.py       # refresh the results section above
```

Single commands:

```bash
java -cp target/backtester.jar io.github.nuoli666.backtester.app.Cli import data/BTCUSDT-aggTrades-2026-11.zip results/trades.db
java -cp target/backtester.jar io.github.nuoli666.backtester.app.Cli replay data/BTCUSDT-aggTrades-2026-11.zip
java -cp target/backtester.jar io.github.nuoli666.backtester.app.Cli experiments data/BTCUSDT-aggTrades-2026-11.zip results
java -cp target/backtester.jar org.openjdk.jmh.Main OrderBookBenchmark
```

**Experiments** (all parameters in `app/Experiments.java`, initial capital 100,000 USDT):

- market maker, quotes ±2 bp around the last trade, 0.01 BTC per side, inventory limit 0.05 BTC, re-quoted every second and after each fill, at 0, 1, 5, 10 and 50 ms latency, before fees and with Binance's standard 10 bp maker/taker fee;
- moving-average crossover (20 vs 60 one-minute bars, ±0.05 BTC), 5 ms latency, before and after fees;
- risk limits for every run: |position| ≤ 0.1 BTC, order ≤ 0.1 BTC, kill-switch at a 5,000 USDT drawdown.

## Tests & CI

JUnit 5 tests cover price-time priority, partial fills, cancels and market orders in the book; the trade-through fill model, fees and latency; no look-ahead; PnL conservation (cash plus marked position recomputed from the fill ledger equals the reported PnL); the risk limits and kill-switch; streaming bars equal to SQL bars; metric formulas and the SQLite/CSV export. The [CI workflow](.github/workflows/ci.yml) runs them on every push.

## Limitations

- **Trades only, no order book data:** the exchange sees public trades, not quotes or depth, so queue position is unknown.
- **Trade-through fill model:** a resting order fills, at its limit price, only when a public trade prints strictly through it, and for at most that trade's size. Orders at the trade price never fill. Market orders fill in full at the next trade price (no slippage beyond it, unlimited liquidity).
- **No market impact:** the strategy's orders do not change the historical tape.
- **Latency** applies to orders and cancels reaching the exchange; fill notifications are instantaneous.
- **Sharpe ratio** uses 1-minute equity changes over a single month, annualised with √525,600 and a zero risk-free rate; one month is a short sample.

## License

[MIT](LICENSE)
