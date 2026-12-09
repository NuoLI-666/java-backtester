"""Rewrites the README block between the RESULTS markers from the files in results/.

Every number in that block is read from results/ (experiments.csv, jmh_*.json, replay.txt,
import.txt, tests.txt, machine.txt); nothing is typed by hand.
"""
import csv
import json
import os
import re

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
RES = os.path.join(ROOT, "results")
START, END = "<!-- RESULTS:START -->", "<!-- RESULTS:END -->"


def read(name):
    with open(os.path.join(RES, name)) as f:
        return f.read()


def kv(text):
    return dict(re.findall(r"(\w+)=([\d.]+)", text))


def main():
    runs = list(csv.DictReader(open(os.path.join(RES, "experiments.csv"))))
    tests = sum(int(m) for m in re.findall(r"Tests run: (\d+)", read("tests.txt")))
    failures = sum(int(m) for m in re.findall(r"Failures: (\d+)", read("tests.txt")))
    errors = sum(int(m) for m in re.findall(r"Errors: (\d+)", read("tests.txt")))
    imp = kv(read("import.txt"))
    replay = kv(read("replay.txt"))
    machine = read("machine.txt").strip().replace("\n", "; ")
    ob = json.load(open(os.path.join(RES, "jmh_orderbook.json")))[0]["primaryMetric"]
    rep = {b["benchmark"].rsplit(".", 1)[1]: b["primaryMetric"]
           for b in json.load(open(os.path.join(RES, "jmh_replay.json")))}
    events = int(replay["events"])
    trades = int(imp["trades"])

    mm_gross = sorted((r for r in runs if r["experiment"] == "mm_latency_gross"), key=lambda r: float(r["latency_ms"]))
    pnl0, pnl50 = float(mm_gross[0]["pnl"]), float(mm_gross[-1]["pnl"])

    lines = [START, "",
             f"**Key result:** replaying **{trades:,}** BTCUSDT trades (one month) through the engine takes "
             f"**{rep['noop']['score']:.1f} s** (≈ {events / rep['noop']['score'] / 1e6:.2f} M events/s); the matching "
             f"engine processes **{ob['score'] / 1e6:.2f} M messages/s** (JMH); the market maker's monthly PnL before fees "
             f"goes from **{pnl0:,.2f} USDT at 0 ms** to **{pnl50:,.2f} USDT at 50 ms** of latency.", "",
             "![Market maker PnL vs latency](results/mm_latency_pnl.png)", "",
             "| Experiment | Strategy | Latency (ms) | Fees (bp) | PnL (USDT) | Sharpe (ann.) | Max drawdown (USDT) "
             "| Fills | Fill ratio | Turnover | Kill-switch |",
             "|---|---|---|---|---|---|---|---|---|---|---|"]
    for r in runs:
        lines.append(f"| {r['experiment']} | {r['strategy'].split('(')[0]} | {float(r['latency_ms']):g} | "
                     f"{float(r['maker_fee_bp']):g} | {float(r['pnl']):,.2f} | {float(r['sharpe']):.2f} | "
                     f"{float(r['max_drawdown']):,.2f} | {int(r['fills']):,} | {float(r['fill_ratio']):.3f} | "
                     f"{float(r['turnover']):.1f} | {'yes' if r['kill_switch'] == '1' else 'no'} |")
    lines += ["",
              "| Benchmark (JMH) | Score |", "|---|---|",
              f"| Matching engine, synthetic order flow | {ob['score'] / 1e6:.2f} ± {ob['scoreError'] / 1e6:.2f} M messages/s |",
              f"| Replay of the month, no strategy | {rep['noop']['score']:.1f} ± {rep['noop']['scoreError']:.1f} s "
              f"({events / rep['noop']['score'] / 1e6:.2f} M events/s) |",
              f"| Replay of the month, market maker at 5 ms | {rep['marketMaker']['score']:.1f} ± "
              f"{rep['marketMaker']['scoreError']:.1f} s |",
              "",
              f"Data: {trades:,} aggTrades imported into SQLite in {float(imp['import_s']):.1f} s; "
              f"{int(imp['bars_1m']):,} one-minute bars built in SQL in {float(imp['sql_bars_s']):.1f} s. "
              f"Tests: {tests} JUnit tests, {failures} failures, {errors} errors. Machine: {machine}.",
              "", "![Cumulative PnL](results/equity_curves.png)", "", END]

    path = os.path.join(ROOT, "README.md")
    text = open(path).read()
    text = re.sub(re.escape(START) + ".*?" + re.escape(END), "\n".join(lines), text, flags=re.S)
    open(path, "w").write(text)
    print("README results block updated")


if __name__ == "__main__":
    main()
