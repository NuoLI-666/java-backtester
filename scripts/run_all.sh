#!/usr/bin/env bash
# Rebuilds, tests and regenerates every file in results/ from the monthly archive.
# Usage: scripts/run_all.sh [month]   (default 2026-11; run scripts/download_data.sh first)
set -euo pipefail
cd "$(dirname "$0")/.."
month=${1:-2026-11}
data="data/BTCUSDT-aggTrades-${month}.zip"
mkdir -p results
mvn -B -q clean package | tee results/build.txt
grep -h "Tests run" target/surefire-reports/*.txt | tee results/tests.txt
java -Xmx4g -cp target/backtester.jar io.github.nuoli666.backtester.app.Cli import "$data" results/trades.db | tee results/import.txt
java -cp target/backtester.jar io.github.nuoli666.backtester.app.Cli replay "$data" | tee results/replay.txt
java -cp target/backtester.jar io.github.nuoli666.backtester.app.Cli experiments "$data" results | tee results/experiments.txt
java -cp target/backtester.jar org.openjdk.jmh.Main OrderBookBenchmark -rf json -rff results/jmh_orderbook.json | tee results/jmh_orderbook.txt
java -cp target/backtester.jar org.openjdk.jmh.Main ReplayBenchmark -p path="$data" -rf json -rff results/jmh_replay.json | tee results/jmh_replay.txt
python3 scripts/plot_results.py
