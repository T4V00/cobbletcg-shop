#!/usr/bin/env python3
"""
1.6.0: before/after report of two price files (tools/fetch_prices.py output, tcgshop_prices/cards.json format).

Flags every card whose price changed by more than --factor (default 5x) in either direction, plus cards that gained
or lost a real price, sealed products and rarity medians that moved more than the factor.

Usage:
  python tools/price_diff.py OLD.json NEW.json [--factor 5] [--top 40] [--extra old_extra.json] [--json report.json]
                             [--min-ratio 0.9]
  OLD/NEW may also be URLs (e.g. the previous "prices" release asset).
  --extra       also layer this file over OLD (e.g. tcgshop_prices/extra_cards.json, which the mod loads after
                cards.json), so the comparison is against what players really saw.
  --min-ratio   exit code 2 when NEW has fewer real card prices than MIN_RATIO x OLD (sanity gate for the Action).
Standard library only.
"""
import argparse
import json
import math
import statistics
import sys
import urllib.request
from pathlib import Path


def load(src):
    if src.startswith(("http://", "https://")):
        req = urllib.request.Request(src, headers={"User-Agent": "masterball-price-tool/2.0"})
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read())
    return json.loads(Path(src).read_text(encoding="utf-8"))


def flat(nested):
    return {f"{a}|{b}": v for a, inner in (nested or {}).items() for b, v in inner.items()}


def ratio(a, b):
    return b / a if a > 0 else math.inf


def moved(old, new, factor):
    out = []
    for k in sorted(old.keys() & new.keys()):
        a, b = old[k], new[k]
        if a <= 0 or b <= 0:
            continue
        r = ratio(a, b)
        if r >= factor or r <= 1 / factor:
            out.append((k, a, b, r))
    out.sort(key=lambda t: -abs(math.log(t[3])))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("old")
    ap.add_argument("new")
    ap.add_argument("--factor", type=float, default=5.0)
    ap.add_argument("--top", type=int, default=40)
    ap.add_argument("--extra", help="file layered over OLD's cards_usd (e.g. extra_cards.json)")
    ap.add_argument("--json", help="write the full report here")
    ap.add_argument("--min-ratio", type=float, default=0.0)
    args = ap.parse_args()

    old, new = load(args.old), load(args.new)
    oc, nc = dict(old.get("cards_usd") or {}), dict(new.get("cards_usd") or {})
    if args.extra:
        oc.update(load(args.extra).get("cards_usd") or {})

    common = oc.keys() & nc.keys()
    gained, lost = sorted(nc.keys() - oc.keys()), sorted(oc.keys() - nc.keys())
    cards_moved = moved(oc, nc, args.factor)
    sealed_moved = moved(flat(old.get("sealed_usd")), flat(new.get("sealed_usd")), args.factor)
    med_moved = moved(flat(old.get("rarity_median_usd")), flat(new.get("rarity_median_usd")), args.factor)
    logs = [math.log(nc[k] / oc[k]) for k in common if oc[k] > 0 and nc[k] > 0]

    print(f"OLD {args.old}: {len(oc)} cards (generated {old.get('generated')})")
    print(f"NEW {args.new}: {len(nc)} cards (generated {new.get('generated')})")
    print(f"common {len(common)}, gained {len(gained)}, lost {len(lost)}")
    if logs:
        print(f"median change x{math.exp(statistics.median(logs)):.3f}; "
              f"within 1.5x: {sum(1 for x in logs if abs(x) <= math.log(1.5)) / len(logs):.1%}; "
              f"over {args.factor:g}x: {len(cards_moved)} ({len(cards_moved) / len(logs):.2%})")
    up = sum(1 for t in cards_moved if t[3] > 1)
    print(f"\nCards changed more than {args.factor:g}x: {len(cards_moved)} ({up} up, {len(cards_moved) - up} down)")
    for k, a, b, r in cards_moved[:args.top]:
        print(f"  {k:55s} {a:>10.2f} -> {b:>10.2f}  x{r:.2f}")
    by_set = {}
    for k, *_ in cards_moved:
        s = k.split(":", 1)[-1].split("/")[0]
        by_set[s] = by_set.get(s, 0) + 1
    if by_set:
        print("  by set: " + ", ".join(f"{s} {n}" for s, n in sorted(by_set.items(), key=lambda t: -t[1])))
    if sealed_moved:
        print(f"\nSealed changed more than {args.factor:g}x: {len(sealed_moved)}")
        for k, a, b, r in sealed_moved[:args.top]:
            print(f"  {k:40s} {a:>10.2f} -> {b:>10.2f}  x{r:.2f}")
    if med_moved:
        print(f"\nRarity medians changed more than {args.factor:g}x: {len(med_moved)}")
        for k, a, b, r in med_moved[:args.top]:
            print(f"  {k:40s} {a:>10.2f} -> {b:>10.2f}  x{r:.2f}")
    if lost:
        print(f"\nLost a real price ({len(lost)}): " + ", ".join(lost[:args.top]) + (" ..." if len(lost) > args.top else ""))

    if args.json:
        Path(args.json).write_text(json.dumps({
            "old": len(oc), "new": len(nc), "gained": gained, "lost": lost,
            "cards_moved": [{"id": k, "old": a, "new": b, "x": round(r, 3)} for k, a, b, r in cards_moved],
            "sealed_moved": [{"id": k, "old": a, "new": b, "x": round(r, 3)} for k, a, b, r in sealed_moved],
            "medians_moved": [{"id": k, "old": a, "new": b, "x": round(r, 3)} for k, a, b, r in med_moved],
        }, indent=1), encoding="utf-8")
    if args.min_ratio and len(nc) < args.min_ratio * len(oc):
        print(f"\nFAIL: {len(nc)} card prices < {args.min_ratio:g} x {len(oc)}", file=sys.stderr)
        sys.exit(2)


if __name__ == "__main__":
    main()
