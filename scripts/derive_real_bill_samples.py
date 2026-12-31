#!/usr/bin/env python3
r"""Derive repeatable, minimal JVM test fixtures from a local real bill XLSX.

The raw XLSX is read locally only and never copied into the repository.
Committed outputs contain aggregate statistics, a deterministic minimal-field
row sample, and grounded natural-language test cases. No raw notes, person
names, ledger names, or original row IDs are written into the fixtures.

Usage:
  python scripts/derive_real_bill_samples.py \
    --xlsx "D:\path\to\real-bill.xlsx" \
    --out app/src/test/resources/real-bill
"""
from __future__ import annotations

import argparse
import hashlib
import json
import random
import re
import sys
from collections import Counter, defaultdict
from datetime import date, datetime, timedelta
from decimal import Decimal
from pathlib import Path
from typing import Any, Iterable

try:
    import openpyxl
except ImportError as exc:  # pragma: no cover - local helper script
    raise SystemExit("需要 openpyxl：python -m pip install openpyxl") from exc

REFERENCE_DATE = date(2026, 12, 29)
SAMPLE_SEED = 20261220
SAMPLE_TARGET = 240
EXPECTED_HEADER = [
    "ID", "交易时间", "方向", "金额", "交易对方", "支付方式/账户",
    "一级分类", "二级分类", "关联人", "关联人_层级", "账本", "备注",
]
DIRECTION_MAP = {"支出": "EXPENSE", "收入": "INCOME", "不计收支": "EXCLUDED"}
NOTE_KEYWORDS = ["退款", "报销", "转账", "还款", "提现", "充值", "工资", "收入", "红包", "理财", "基金", "利息", "押金"]


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def to_cents(value: Any) -> int:
    return int((Decimal(str(value)) * 100).quantize(Decimal("1")))


def clean_text(value: Any, limit: int = 80) -> str:
    if value is None:
        return ""
    text = re.sub(r"\s+", " ", str(value)).strip()
    return text[:limit]


def parse_rows(xlsx_path: Path) -> tuple[list[str], list[dict[str, Any]]]:
    wb = openpyxl.load_workbook(xlsx_path, read_only=True, data_only=True)
    try:
        if not wb.sheetnames:
            raise SystemExit("工作簿没有工作表")
        ws = wb[wb.sheetnames[0]]
        it = ws.iter_rows(values_only=True)
        try:
            raw_header = next(it)
        except StopIteration as exc:
            raise SystemExit("工作表为空") from exc
        header = [str(h).strip() if h is not None else "" for h in raw_header]
        missing = [name for name in EXPECTED_HEADER if name not in header]
        if missing:
            raise SystemExit(f"缺少预期列：{missing}；实际列：{header}")
        rows: list[dict[str, Any]] = []
        for idx, raw in enumerate(it):
            if not any(v is not None and str(v).strip() != "" for v in raw):
                continue
            item = {header[i]: (raw[i] if i < len(raw) else None) for i in range(len(header))}
            item["_idx"] = idx
            rows.append(item)
        return header, rows
    finally:
        wb.close()


def channel_of(account: str) -> str:
    return account.split("-", 1)[0].strip() if account else ""


def parse_time(text: str) -> datetime | None:
    for fmt in ("%Y-%m-%d %H:%M:%S", "%Y-%m-%d %H:%M", "%Y-%m-%d"):
        try:
            return datetime.strptime(text, fmt)
        except ValueError:
            continue
    return None


def build_dataset_stats(xlsx_path: Path, header: list[str], rows: list[dict[str, Any]]) -> dict[str, Any]:
    row_count = len(rows)
    direction_counts: Counter[str] = Counter()
    direction_sums: Counter[str] = Counter()
    year_counts: Counter[str] = Counter()
    yearly: dict[str, dict[str, int]] = {}
    monthly: dict[str, dict[str, int]] = {}
    l1_by_direction: dict[str, dict[str, list[int]]] = defaultdict(lambda: defaultdict(lambda: [0, 0]))
    channel_counts: Counter[str] = Counter()
    type_counts: dict[str, Counter[str]] = {name: Counter() for name in header}
    filled_counts: Counter[str] = Counter()
    distinct_values: dict[str, set[str]] = {name: set() for name in header}
    date_formats: Counter[str] = Counter()
    year_values: list[str] = []
    amount_values: list[int] = []
    note_lengths: list[int] = []
    note_keyword_counts: Counter[str] = Counter()

    for raw in rows:
        for col in header:
            value = raw.get(col)
            if value is None or str(value).strip() == "":
                continue
            filled_counts[col] += 1
            type_counts[col][type(value).__name__] += 1
            # 只保留非自由文本的 distinct 统计；备注等自由文本只记录填充数，避免派生明细。
            if col not in {"交易对方", "备注", "关联人", "账本"}:
                distinct_values[col].add(str(value).strip())

        time_text = str(raw.get("交易时间") or "").strip()
        dt = parse_time(time_text)
        if dt is None:
            raise SystemExit("发现无法解析的交易时间")
        date_formats["yyyy-MM-dd HH:mm:ss" if re.match(r"^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$", time_text) else "other"] += 1
        year = f"{dt.year:04d}"
        month = f"{dt.year:04d}-{dt.month:02d}"
        year_counts[year] += 1
        year_values.append(time_text)

        direction = str(raw.get("方向") or "").strip()
        if direction not in DIRECTION_MAP:
            raise SystemExit(f"未知方向：{direction}")
        cents = to_cents(raw.get("金额"))
        amount_values.append(cents)
        direction_counts[direction] += 1
        direction_sums[direction] += cents
        year_bucket = yearly.setdefault(year, {"count": 0, "EXPENSE": 0, "INCOME": 0, "EXCLUDED": 0})
        year_bucket["count"] += 1
        year_bucket[DIRECTION_MAP[direction]] += cents
        month_bucket = monthly.setdefault(month, {"count": 0, "EXPENSE": 0, "INCOME": 0, "EXCLUDED": 0})
        month_bucket["count"] += 1
        month_bucket[DIRECTION_MAP[direction]] += cents

        l1 = clean_text(raw.get("一级分类"))
        l1_bucket = l1_by_direction[DIRECTION_MAP[direction]][l1]
        l1_bucket[0] += 1
        l1_bucket[1] += cents

        account = clean_text(raw.get("支付方式/账户"))
        channel_counts[channel_of(account)] += 1

        note = str(raw.get("备注") or "").strip()
        if note:
            note_lengths.append(len(note))
            for kw in NOTE_KEYWORDS:
                if kw in note:
                    note_keyword_counts[kw] += 1

    amount_min = min(amount_values)
    amount_max = max(amount_values)
    buckets = {"le5": 0, "le20": 0, "le100": 0, "le500": 0, "le1000": 0, "gt1000": 0}
    for cents in amount_values:
        if cents <= 500:
            buckets["le5"] += 1
        elif cents <= 2000:
            buckets["le20"] += 1
        elif cents <= 10000:
            buckets["le100"] += 1
        elif cents <= 50000:
            buckets["le500"] += 1
        elif cents <= 100000:
            buckets["le1000"] += 1
        else:
            buckets["gt1000"] += 1

    column_stats = []
    for col in header:
        entry: dict[str, Any] = {
            "name": col,
            "filled": filled_counts[col],
            "types": dict(sorted(type_counts[col].items())),
        }
        if col not in {"交易对方", "备注", "关联人", "账本"}:
            entry["distinct"] = len(distinct_values[col])
        column_stats.append(entry)

    l1_stats = {}
    for direction_key in ("EXPENSE", "INCOME", "EXCLUDED"):
        entries = []
        for name, (count, cents) in sorted(
            l1_by_direction[direction_key].items(), key=lambda kv: (-kv[1][0], kv[0])
        ):
            entries.append({"name": name, "count": count, "amountCents": cents})
        l1_stats[direction_key] = entries

    return {
        "fixtureVersion": 1,
        "sourceFile": xlsx_path.name,
        "sourceSha256": sha256_file(xlsx_path),
        "rowCount": row_count,
        "columns": column_stats,
        "date": {
            "min": min(year_values),
            "max": max(year_values),
            "formats": dict(sorted(date_formats.items())),
            "yearCounts": dict(sorted(year_counts.items())),
        },
        "directions": {
            key: {"count": direction_counts.get(key, 0), "amountCents": direction_sums.get(key, 0)}
            for key in ("支出", "收入", "不计收支")
        },
        "amount": {
            "minCents": amount_min,
            "maxCents": amount_max,
            "totalCents": sum(amount_values),
            "zeroCount": sum(1 for v in amount_values if v == 0),
            "negativeCount": sum(1 for v in amount_values if v < 0),
            "integerCount": sum(1 for raw, c in zip(rows, amount_values) if (Decimal(str(raw.get("金额"))) % 1) == 0),
            "moreThanTwoDecimalsCount": sum(
                1 for raw in rows if -Decimal(str(raw.get("金额"))).as_tuple().exponent > 2
            ),
            "buckets": buckets,
        },
        "fields": {
            "merchant": {
                "filled": filled_counts["交易对方"],
                "distinct": len({clean_text(r.get("交易对方")) for r in rows if clean_text(r.get("交易对方"))}),
            },
            "account": {
                "filled": filled_counts["支付方式/账户"],
                "distinct": len({clean_text(r.get("支付方式/账户")) for r in rows if clean_text(r.get("支付方式/账户"))}),
                "channels": dict(channel_counts.most_common()),
            },
            "category": {
                "l1Distinct": len({clean_text(r.get("一级分类")) for r in rows if clean_text(r.get("一级分类"))}),
                "l2Distinct": len({clean_text(r.get("二级分类")) for r in rows if clean_text(r.get("二级分类"))}),
            },
            "person": {"filled": filled_counts["关联人"], "distinct": len({clean_text(r.get("关联人")) for r in rows if clean_text(r.get("关联人"))})},
            "ledger": {"filled": filled_counts["账本"], "distinct": len({clean_text(r.get("账本")) for r in rows if clean_text(r.get("账本"))})},
            "note": {
                "filled": filled_counts["备注"],
                "distinct": len({str(r.get("备注")).strip() for r in rows if str(r.get("备注") or "").strip()}),
                "minLength": min(note_lengths) if note_lengths else 0,
                "maxLength": max(note_lengths) if note_lengths else 0,
                "avgLength": round(sum(note_lengths) / len(note_lengths), 2) if note_lengths else 0.0,
                "keywords": dict(sorted(note_keyword_counts.items())),
            },
        },
        "yearly": {k: yearly[k] for k in sorted(yearly)},
        "monthly": {k: monthly[k] for k in sorted(monthly)},
        "l1ByDirection": l1_stats,
    }


def minimal_row(raw: dict[str, Any]) -> dict[str, Any] | None:
    time_text = str(raw.get("交易时间") or "").strip()
    dt = parse_time(time_text)
    if dt is None:
        return None
    cents = to_cents(raw.get("金额"))
    if cents <= 0:
        return None
    direction = DIRECTION_MAP.get(str(raw.get("方向") or "").strip())
    if direction is None:
        return None
    account = clean_text(raw.get("支付方式/账户"))
    return {
        "date": dt.date().isoformat(),
        "direction": direction,
        "amountCents": cents,
        "merchant": clean_text(raw.get("交易对方"), 60),
        "account": account,
        "channel": channel_of(account),
        "categoryL1": clean_text(raw.get("一级分类")),
        "categoryL2": clean_text(raw.get("二级分类")),
        "_idx": raw["_idx"],
    }


def select_sample(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    rng = random.Random(SAMPLE_SEED)
    minimal = [m for m in (minimal_row(r) for r in rows) if m is not None]
    selected: list[dict[str, Any]] = []
    seen: set[int] = set()

    def add(candidates: Iterable[dict[str, Any]], limit: int) -> int:
        pool = [c for c in candidates if c["_idx"] not in seen]
        rng.shuffle(pool)
        added = 0
        for item in pool:
            if added >= limit or len(selected) >= SAMPLE_TARGET:
                break
            selected.append(item)
            seen.add(item["_idx"])
            added += 1
        return added

    def ordered(candidates: Iterable[dict[str, Any]]) -> list[dict[str, Any]]:
        return sorted(candidates, key=lambda c: c["_idx"])

    # 1) Grounded merchants used by natural-language and batch samples.
    preferred = [
        ("高德打车", 6), ("滴滴出行", 4), ("盒马", 4), ("淘宝闪购", 4),
        ("铁路12306", 4), ("京东外卖", 3), ("中国移动", 3), ("海狸洗衣", 3),
        ("肯德基", 3), ("安踏", 3), ("瑞幸", 2), ("华为技术有限公司", 2),
        ("京东平台商户", 4), ("起点中文网", 2), ("中国铁路网络有限公司", 2),
    ]
    for keyword, limit in preferred:
        hits = [m for m in minimal if keyword in m["merchant"]]
        # Prefer 2026 rows first, then all years, without losing determinism.
        hits_2026 = [m for m in hits if m["date"].startswith("2026")]
        add(ordered(hits_2026), limit)
        add(ordered(hits), max(0, limit))

    # 2) Recent windows used by query/follow-up tests (2026-12/11/10), stratified by direction/L1.
    for prefix, quota in (("2026-12", 40), ("2026-11", 30), ("2026-10", 20)):
        groups: dict[tuple[str, str], list[dict[str, Any]]] = defaultdict(list)
        for m in minimal:
            if m["date"].startswith(prefix):
                groups[(m["direction"], m["categoryL1"])].append(m)
        keys = sorted(groups)
        rng.shuffle(keys)
        for group in groups.values():
            rng.shuffle(group)
        cursor = 0
        added = 0
        while added < quota and len(selected) < SAMPLE_TARGET:
            progressed = False
            for key in keys:
                bucket = groups[key]
                if cursor < len(bucket):
                    item = bucket[cursor]
                    if item["_idx"] not in seen:
                        selected.append(item)
                        seen.add(item["_idx"])
                        added += 1
                        if added >= quota or len(selected) >= SAMPLE_TARGET:
                            break
                    progressed = True
            if not progressed:
                break
            cursor += 1

    # 3) Income across L1/L2.
    income = [m for m in minimal if m["direction"] == "INCOME"]
    by_l1: dict[str, list[dict[str, Any]]] = defaultdict(list)
    for m in income:
        by_l1[m["categoryL1"]].append(m)
    for bucket in by_l1.values():
        rng.shuffle(bucket)
    income_keys = sorted(by_l1)
    cursor = 0
    income_added = 0
    while income_added < 45:
        progressed = False
        for key in income_keys:
            bucket = by_l1[key]
            if cursor < len(bucket):
                item = bucket[cursor]
                if item["_idx"] not in seen and len(selected) < SAMPLE_TARGET:
                    selected.append(item)
                    seen.add(item["_idx"])
                    income_added += 1
                progressed = True
        if not progressed:
            break
        cursor += 1

    # 4) All EXCLUDED rows (only a couple in real data).
    add(ordered(m for m in minimal if m["direction"] == "EXCLUDED"), 10)

    # 5) Expense coverage: up to two rows per L1 across all years.
    for l1 in sorted({m["categoryL1"] for m in minimal if m["direction"] == "EXPENSE"}):
        add(ordered(m for m in minimal if m["direction"] == "EXPENSE" and m["categoryL1"] == l1), 2)

    # 6) Deterministic fill to target.
    add(ordered(minimal), SAMPLE_TARGET - len(selected))

    selected = selected[:SAMPLE_TARGET]
    selected.sort(key=lambda m: (m["date"], m["_idx"]))
    for i, item in enumerate(selected, start=1):
        item["sampleId"] = f"rb-{i:04d}"
    return selected


def sample_stats(rows: list[dict[str, Any]]) -> dict[str, Any]:
    direction_counts = Counter()
    direction_amounts = Counter()
    monthly: dict[str, dict[str, int]] = {}
    channel_counts = Counter()
    l1_counts = Counter()
    for row in rows:
        direction = row["direction"]
        direction_counts[direction] += 1
        direction_amounts[direction] += row["amountCents"]
        month = row["date"][:7]
        bucket = monthly.setdefault(month, {"count": 0, "EXPENSE": 0, "INCOME": 0, "EXCLUDED": 0})
        bucket["count"] += 1
        bucket[direction] += row["amountCents"]
        channel_counts[row["channel"]] += 1
        l1_counts[f'{direction}:{row["categoryL1"]}'] += 1
    canonical = json.dumps(
        [{k: r[k] for k in ("sampleId", "date", "direction", "amountCents", "merchant", "account", "channel", "categoryL1", "categoryL2")} for r in rows],
        ensure_ascii=False, sort_keys=True, separators=(",", ":"),
    )
    return {
        "count": len(rows),
        "directionCounts": {key: direction_counts.get(key, 0) for key in ("EXPENSE", "INCOME", "EXCLUDED")},
        "directionAmountsCents": {key: direction_amounts.get(key, 0) for key in ("EXPENSE", "INCOME", "EXCLUDED")},
        "monthly": {k: monthly[k] for k in sorted(monthly)},
        "channelCounts": dict(sorted(channel_counts.items())),
        "l1Counts": dict(sorted(l1_counts.items())),
        "merchantDistinct": len({r["merchant"] for r in rows if r["merchant"]}),
        "dateMin": min(r["date"] for r in rows),
        "dateMax": max(r["date"] for r in rows),
        "rowsSha256": hashlib.sha256(canonical.encode("utf-8")).hexdigest(),
    }


def amount_text(cents: int, spoken: bool) -> str:
    yuan, rem = divmod(cents, 100)
    jiao, fen = divmod(rem, 10)
    if spoken and yuan > 0 and fen == 0:
        if jiao == 0:
            return f"{yuan}块"
        return f"{yuan}块{jiao}"
    if spoken and yuan > 0 and jiao > 0 and fen > 0:
        return f"{yuan}块{jiao}毛{fen}分"
    if jiao or fen:
        plain = f"{yuan}.{jiao}{fen}".rstrip("0").rstrip(".")
        return f"{plain}元"
    return f"{yuan}元"


def date_text(row_date: str) -> str:
    d = date.fromisoformat(row_date)
    if d == REFERENCE_DATE - timedelta(days=1):
        return "昨天"
    if d == REFERENCE_DATE - timedelta(days=2):
        return "前天"
    if d == REFERENCE_DATE:
        return "今天"
    if d.year == REFERENCE_DATE.year:
        return f"{d.month}月{d.day}日"
    return f"{d.year}年{d.month}月{d.day}日"


def build_natural_cases(sample_rows: list[dict[str, Any]]) -> dict[str, Any]:
    scenarios: list[dict[str, Any]] = [
        {
            "category": "打车",
            "predicate": lambda r: r["direction"] == "EXPENSE" and r["categoryL1"] == "交通出行"
            and "高德打车" in r["merchant"],
            "expectedCategory": "打车网约车",
            "templates": ["{date}在高德打车花了{amount}", "{date}打车花了{amount}，用支付宝付的"],
        },
        {
            "category": "滴滴",
            "predicate": lambda r: r["direction"] == "EXPENSE" and "滴滴出行" in r["merchant"],
            "expectedCategory": "打车网约车",
            "templates": ["{date}打滴滴花了{amount}", "{date}用滴滴出行叫车花了{amount}"],
        },
        {
            "category": "买菜",
            "predicate": lambda r: r["direction"] == "EXPENSE" and "盒马" in r["merchant"]
            and r["categoryL2"] == "做饭食材",
            "expectedCategory": "买菜做饭",
            "templates": ["{date}在盒马买菜花了{amount}", "{date}去菜市场买菜花了{amount}"],
        },
        {
            "category": "外卖",
            "predicate": lambda r: r["direction"] == "EXPENSE" and "淘宝闪购" in r["merchant"]
            and r["categoryL2"] == "外卖",
            "expectedCategory": "三餐正餐",
            "templates": ["{date}在淘宝闪购点外卖花了{amount}", "{date}点了份外卖花了{amount}"],
        },
        {
            "category": "高铁",
            "predicate": lambda r: r["direction"] == "EXPENSE" and "铁路12306" in r["merchant"],
            "expectedCategory": "高铁机票",
            "templates": ["{date}在铁路12306买高铁票花了{amount}", "{date}买高铁票花了{amount}"],
        },
        {
            "category": "话费",
            "predicate": lambda r: r["direction"] == "EXPENSE" and "中国移动" in r["merchant"],
            "expectedCategory": "话费宽带",
            "templates": ["{date}交话费花了{amount}", "{date}给中国移动交话费{amount}"],
        },
        {
            "category": "服饰",
            "predicate": lambda r: r["direction"] == "EXPENSE" and r["categoryL1"] == "服饰美妆"
            and ("安踏" in r["merchant"] or r["categoryL2"] == "服饰鞋包"),
            "expectedCategory": "服饰鞋包",
            "templates": ["{date}在安踏买了双运动鞋花了{amount}", "{date}买衣服花了{amount}"],
        },
        {
            "category": "数码",
            "predicate": lambda r: r["direction"] == "EXPENSE" and r["categoryL2"] == "数码产品",
            "expectedCategory": "数码电子",
            "templates": ["{date}在京东买耳机花了{amount}", "{date}买手机花了{amount}"],
        },
        {
            "category": "咖啡",
            "predicate": lambda r: r["direction"] == "EXPENSE" and "瑞幸" in r["merchant"],
            "expectedCategory": "奶茶咖啡",
            "templates": ["{date}在瑞幸咖啡买拿铁花了{amount}", "{date}喝咖啡花了{amount}"],
        },
        {
            "category": "晚餐",
            "predicate": lambda r: r["direction"] == "EXPENSE" and r["categoryL1"] == "餐饮食品"
            and "肯德基" in r["merchant"],
            "expectedCategory": "三餐正餐",
            "templates": ["{date}在肯德基吃晚饭花了{amount}", "{date}吃晚饭花了{amount}"],
        },
        {
            "category": "水果",
            "predicate": lambda r: r["direction"] == "EXPENSE" and r["categoryL1"] == "餐饮食品"
            and r["categoryL2"] == "水果",
            "expectedCategory": "零食水果",
            "templates": ["{date}买水果花了{amount}", "{date}在盒马买水果花了{amount}"],
        },
        {
            "category": "日用",
            "predicate": lambda r: r["direction"] == "EXPENSE" and r["categoryL1"] == "日用购物"
            and r["categoryL2"] == "日用百货",
            "expectedCategory": "日用百货",
            "templates": ["{date}在京东买日用品花了{amount}", "{date}买日用品花了{amount}"],
        },
        {
            "category": "工资",
            "predicate": lambda r: r["direction"] == "INCOME" and r["categoryL2"] == "工资收入",
            "expectedCategory": "工资薪水",
            "templates": ["{date}工资到账{amount}", "{date}发工资了，到账{amount}"],
        },
        {
            "category": "兼职",
            "predicate": lambda r: r["direction"] == "INCOME" and r["categoryL2"] == "副业兼职",
            "expectedCategory": "副业兼职",
            "templates": ["{date}兼职收入{amount}", "{date}副业赚了{amount}"],
        },
        {
            "category": "红包",
            "predicate": lambda r: r["direction"] == "INCOME" and r["categoryL2"] == "红包礼金",
            "expectedCategory": "红包礼金",
            "templates": ["{date}收到红包{amount}", "{date}收到微信红包{amount}"],
        },
        {
            "category": "闲置",
            "predicate": lambda r: r["direction"] == "INCOME" and r["categoryL2"] == "闲置二手",
            "expectedCategory": "闲置二手",
            "templates": ["{date}把闲置耳机卖出{amount}", "{date}在闲鱼把二手耳机卖出{amount}"],
        },
        {
            "category": "理财",
            "predicate": lambda r: r["direction"] == "INCOME" and r["categoryL1"] == "理财收益",
            "expectedCategory": "余额宝/理财通",
            "templates": ["{date}余额宝收益到账{amount}", "{date}余额宝收益到账{amount}"],
        },
    ]

    cases: list[dict[str, Any]] = []
    for index, scenario in enumerate(scenarios):
        matches = [r for r in sample_rows if scenario["predicate"](r)]
        # Deterministic pick: prefer 2026 rows when available.
        matches.sort(key=lambda r: (not r["date"].startswith("2026"), r["sampleId"]))
        if not matches:
            continue
        for variant in range(min(2, len(matches))):
            row = matches[min(variant, len(matches) - 1)]
            template = scenario["templates"][variant % len(scenario["templates"])]
            spoken = (index + variant) % 2 == 1
            text = template.format(
                date=date_text(row["date"]),
                amount=amount_text(row["amountCents"], spoken),
                merchant=row["merchant"],
            )
            cases.append({
                "id": f"{index + 1:02d}-{scenario['category']}-{variant + 1}",
                "text": text,
                "expected": {
                    "rootType": row["direction"],
                    "amountCents": row["amountCents"],
                    "categoryName": scenario["expectedCategory"],
                    "occurredDate": row["date"],
                },
                "source": {
                    "sampleId": row["sampleId"],
                    "merchant": row["merchant"],
                    "categoryL2": row["categoryL2"],
                },
            })

    # One simulated repayment using an actual excluded amount.
    excluded_rows = [r for r in sample_rows if r["direction"] == "EXCLUDED"]
    if excluded_rows:
        excluded_amount = excluded_rows[0]["amountCents"]
        cases.append({
            "id": "excluded-repay-1",
            "text": f"还花呗{amount_text(excluded_amount, False)}",
            "expected": {
                "rootType": "EXCLUDED",
                "amountCents": excluded_amount,
                "categoryName": "花呗/白条还款",
                "occurredDate": REFERENCE_DATE.isoformat(),
            },
            "source": {"sampleId": excluded_rows[0]["sampleId"], "merchant": "", "categoryL2": "excluded"},
        })

    rejections = [
        {"id": "rej-refund-1", "text": "昨天淘宝退款到账88元", "localAction": "REJECTED", "modelExpectedAction": "chat", "reason": "refund"},
        {"id": "rej-refund-2", "text": "收到退款66.5元", "localAction": "REJECTED", "modelExpectedAction": "chat", "reason": "refund"},
        {"id": "rej-transfer-1", "text": "从微信转了两千到银行卡", "localAction": "REJECTED", "modelExpectedAction": "chat", "reason": "internal_transfer"},
        {"id": "rej-transfer-2", "text": "从支付宝转了200元到自己的银行卡", "localAction": "REJECTED", "modelExpectedAction": "chat", "reason": "internal_transfer"},
        {"id": "rej-not-arrived", "text": "这个月工资还没到账", "localAction": "REJECTED", "modelExpectedAction": "chat", "reason": "not_arrived"},
        {"id": "rej-no-write", "text": "这笔不用记账，午饭28", "localAction": "REJECTED", "modelExpectedAction": "chat", "reason": "explicit_no_write"},
    ]
    return {
        "fixtureVersion": 1,
        "referenceDate": REFERENCE_DATE.isoformat(),
        "referenceTime": "12:00:00",
        "timezone": "Asia/Shanghai",
        "bookkeepingCases": cases,
        "rejectionCases": rejections,
    }


def write_json(path: Path, payload: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=False) + "\n", encoding="utf-8")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="从真实账单 XLSX 派生最小测试样本（不复制原始明细）")
    parser.add_argument("--xlsx", required=True, help="本机真实账单 XLSX 路径（仅本地读取）")
    parser.add_argument("--out", default="app/src/test/resources/real-bill", help="输出目录")
    args = parser.parse_args(argv)
    xlsx_path = Path(args.xlsx).expanduser().resolve()
    if not xlsx_path.is_file():
        print(f"找不到 XLSX：{xlsx_path}", file=sys.stderr)
        return 2
    out_dir = Path(args.out)
    if not out_dir.is_absolute():
        out_dir = (Path.cwd() / out_dir).resolve()

    header, raw_rows = parse_rows(xlsx_path)
    stats = build_dataset_stats(xlsx_path, header, raw_rows)
    sample_rows = select_sample(raw_rows)
    rows_payload = {
        "fixtureVersion": 1,
        "seed": SAMPLE_SEED,
        "count": len(sample_rows),
        "stats": sample_stats(sample_rows),
        "rows": [
            {k: r[k] for k in ("sampleId", "date", "direction", "amountCents", "merchant", "account", "channel", "categoryL1", "categoryL2")}
            for r in sample_rows
        ],
    }
    cases_payload = build_natural_cases(sample_rows)

    write_json(out_dir / "dataset_stats.json", stats)
    write_json(out_dir / "sample_rows.json", rows_payload)
    write_json(out_dir / "natural_cases.json", cases_payload)

    # 只输出聚合摘要，不打印任何原始明细/商户/备注。
    print("derived real-bill fixtures written (aggregate summary only)")
    print(json.dumps({
        "datasetRows": stats["rowCount"],
        "dateMin": stats["date"]["min"],
        "dateMax": stats["date"]["max"],
        "directions": {k: v["count"] for k, v in stats["directions"].items()},
        "amountTotalCents": stats["amount"]["totalCents"],
        "sampleRows": len(sample_rows),
        "sampleDirections": rows_payload["stats"]["directionCounts"],
        "bookkeepingCases": len(cases_payload["bookkeepingCases"]),
        "rejectionCases": len(cases_payload["rejectionCases"]),
        "outDir": str(out_dir),
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
