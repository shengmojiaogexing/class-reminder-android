#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# SPDX-FileCopyrightText: 2026 Zhuang Ze
"""校验 schedule.json / config.json 是否符合「上课提醒」App 的解析规则。

用法：
    python3 validate_schedule.py path/to/schedule.json [path/to/config.json]

退出码 0 表示通过；否则会列出具体问题。
"""
import json
import re
import sys
from datetime import date, datetime

TIME_RE = re.compile(r"^([01]?\d|2[0-3]):[0-5]\d$")


def parse_weeks(spec, total):
    s = str(spec).strip()
    if s in ("全周", "all", "ALL"):
        return set(range(1, total + 1))
    if s in ("单周", "奇数", "odd"):
        return {w for w in range(1, total + 1) if w % 2 == 1}
    if s in ("双周", "偶数", "even"):
        return {w for w in range(1, total + 1) if w % 2 == 0}
    out = set()
    for part in s.split(","):
        p = part.strip()
        if not p:
            continue
        m = re.match(r"^(\d+)\s*-\s*(\d+)$", p)
        if m:
            a, b = int(m.group(1)), int(m.group(2))
            if a > b:
                raise ValueError(f"区间起点大于终点: {p}")
            out.update(range(a, b + 1))
        elif re.match(r"^\d+$", p):
            out.add(int(p))
        else:
            raise ValueError(f"无法识别的周次写法: {p}")
    return out


def validate_schedule(path):
    errs = []
    try:
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
    except Exception as e:
        print(f"[FAIL] {path}: JSON 解析失败 -> {e}")
        return errs or ["json"]

    try:
        anchor = datetime.strptime(data["anchorMonday"], "%Y-%m-%d").date()
    except Exception as e:
        errs.append(f"anchorMonday 缺失或格式错误（应为 YYYY-MM-DD）: {e}")
        anchor = None
    total = data.get("totalWeeks")
    if not isinstance(total, int) or not 1 <= total <= 70:
        errs.append("totalWeeks 必须是 1-70 的整数")
        total = total if isinstance(total, int) else 0
    classes = data.get("classes")
    if not isinstance(classes, list) or not classes:
        errs.append("classes 必须是非空数组")
        classes = []

    for i, c in enumerate(classes):
        tag = f"classes[{i}] ({c.get('title', '?')})"
        if not str(c.get("title", "")).strip():
            errs.append(f"{tag}: title 不能为空")
        if c.get("dow") not in (1, 2, 3, 4, 5, 6, 7):
            errs.append(f"{tag}: dow 必须是 1-7")
        for k in ("start", "end"):
            if not TIME_RE.match(str(c.get(k, ""))):
                errs.append(f"{tag}: {k} 需为 HH:mm，实际 {c.get(k)!r}")
        if TIME_RE.match(str(c.get("start", ""))) and TIME_RE.match(str(c.get("end", ""))):
            if c["start"] >= c["end"]:
                errs.append(f"{tag}: start 必须早于 end")
        try:
            ws = parse_weeks(c.get("weeks", ""), total)
            if not ws:
                errs.append(f"{tag}: weeks 解析结果为空")
            bad = [w for w in ws if w < 1 or w > total]
            if bad:
                errs.append(f"{tag}: weeks 超出 1-{total}: {sorted(bad)[:5]}")
        except Exception as e:
            errs.append(f"{tag}: weeks {c.get('weeks')!r} 无法解析 -> {e}")

    if errs:
        print(f"[FAIL] {path}")
        for e in errs:
            print("  -", e)
    else:
        n = len(classes)
        print(f"[OK] {path}: {n} 条课程，第1周周一 = {anchor}，共 {total} 周")
    return errs


def validate_config(path):
    errs = []
    try:
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
    except Exception as e:
        print(f"[FAIL] {path}: JSON 解析失败 -> {e}")
        return ["json"]
    if not (1 <= data.get("leadMinutes", 15) <= 120):
        errs.append("leadMinutes 建议 1-120")
    lo = data.get("leadOptions", [5, 10, 15, 20, 30])
    if not isinstance(lo, list) or not lo or not all(isinstance(x, int) for x in lo):
        errs.append("leadOptions 必须是整数数组")
    if data.get("leadMinutes") not in lo:
        errs.append("leadMinutes 最好出现在 leadOptions 中，否则界面上无对应选项")
    ds = data.get("dailySummary", {})
    if ds and not TIME_RE.match(str(ds.get("time", "20:00"))):
        errs.append("dailySummary.time 需为 HH:mm")
    if errs:
        print(f"[FAIL] {path}")
        for e in errs:
            print("  -", e)
    else:
        print(f"[OK] {path}")
    return errs


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    failed = False
    for p in sys.argv[1:]:
        if p.endswith("config.json"):
            failed |= bool(validate_config(p))
        else:
            failed |= bool(validate_schedule(p))
    sys.exit(1 if failed else 0)
