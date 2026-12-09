#!/usr/bin/env bash
# Downloads one month of Binance spot BTCUSDT aggTrades and checks its SHA-256 checksum.
# Usage: scripts/download_data.sh 2026-11
set -euo pipefail
cd "$(dirname "$0")/.."
month=${1:-2026-11}
file="BTCUSDT-aggTrades-${month}.zip"
url="https://data.binance.vision/data/spot/monthly/aggTrades/BTCUSDT/${file}"
mkdir -p data
curl -fL -o "data/${file}" "$url"
curl -fL -o "data/${file}.CHECKSUM" "${url}.CHECKSUM"
(cd data && sha256sum -c "${file}.CHECKSUM")
