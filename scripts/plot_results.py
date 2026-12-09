"""Builds the README figures from results/experiments.csv and results/equity_curves.csv."""
import csv
import os
from collections import defaultdict

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
RES = os.path.join(ROOT, "results")
INK, MUTED, GRID = "#1f2933", "#7b8794", "#e4e7eb"
BLUE, ORANGE = "#2f6fdb", "#e07a1f"


def style(ax):
    for side in ("top", "right"):
        ax.spines[side].set_visible(False)
    for side in ("left", "bottom"):
        ax.spines[side].set_color(MUTED)
    ax.tick_params(colors=INK, labelsize=9)
    ax.grid(axis="y", color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)


def read(name):
    with open(os.path.join(RES, name)) as f:
        return list(csv.DictReader(f))


def latency_figure(runs):
    fig, ax = plt.subplots(figsize=(7, 3.6), dpi=150)
    style(ax)
    for exp, color, label in (("mm_latency_gross", BLUE, "Before fees"), ("mm_latency_net", ORANGE, "After fees (10 bp)")):
        rows = sorted((r for r in runs if r["experiment"] == exp), key=lambda r: float(r["latency_ms"]))
        xs = [float(r["latency_ms"]) for r in rows]
        ys = [float(r["pnl"]) for r in rows]
        ax.plot(range(len(xs)), ys, "o-", color=color, lw=2, ms=5, label=label)
        ax.set_xticks(range(len(xs)), labels=[f"{x:g}" for x in xs])
    ax.axhline(0, color=MUTED, lw=0.8)
    ax.set_xlabel("Order-entry latency (ms)", color=INK)
    ax.set_ylabel("Monthly PnL (USDT)", color=INK)
    ax.set_title("Market maker PnL vs latency, BTCUSDT", color=INK, fontsize=11, loc="left")
    ax.legend(frameon=False, fontsize=9)
    fig.tight_layout()
    fig.savefig(os.path.join(RES, "mm_latency_pnl.png"))


def equity_figure():
    curves = defaultdict(list)
    for r in read("equity_curves.csv"):
        curves[(r["experiment"], r["latency_ms"])].append((int(r["ts"]) / 86_400e6, float(r["equity"])))
    fig, ax = plt.subplots(figsize=(7, 3.6), dpi=150)
    style(ax)
    spec = {("mm_latency_gross", "5.0"): (BLUE, "-", "Market maker, before fees"),
            ("mm_latency_net", "5.0"): (BLUE, "--", "Market maker, after fees"),
            ("ma_gross", "5.0"): (ORANGE, "-", "MA crossover, before fees"),
            ("ma_net", "5.0"): (ORANGE, "--", "MA crossover, after fees")}
    for key, (color, ls, label) in spec.items():
        pts = curves.get(key)
        if not pts:
            continue
        t0 = pts[0][0]
        ax.plot([t - t0 for t, _ in pts], [e - 100_000 for _, e in pts], ls, color=color, lw=1.5, label=label)
    ax.axhline(0, color=MUTED, lw=0.8)
    ax.set_xlabel("Days", color=INK)
    ax.set_ylabel("PnL (USDT)", color=INK)
    ax.set_title("Cumulative PnL, 5 ms latency", color=INK, fontsize=11, loc="left")
    ax.legend(frameon=False, fontsize=8)
    fig.tight_layout()
    fig.savefig(os.path.join(RES, "equity_curves.png"))


if __name__ == "__main__":
    runs = read("experiments.csv")
    latency_figure(runs)
    equity_figure()
    print("figures written to results/")
