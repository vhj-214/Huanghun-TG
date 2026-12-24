#!/usr/bin/env python3
"""Inventory tracked files against an official Git ref; never modifies source files.

File differences are NOT a feature-completeness claim. Gitlinks are listed as
submodules rather than pretending their contents are absent ordinary files.
"""
from __future__ import annotations

import argparse
import csv
import json
import subprocess
from collections import Counter
from pathlib import Path


def git(root: Path, *args: str) -> bytes:
    return subprocess.check_output(["git", "-C", str(root), *args])


def tree(root: Path, ref: str) -> dict[str, tuple[str, str, str]]:
    result = {}
    for record in git(root, "ls-tree", "-rz", "--full-tree", ref).split(b"\0"):
        if not record:
            continue
        meta, path = record.split(b"\t", 1)
        mode, kind, oid = meta.decode().split()
        result[path.decode("utf-8", "surrogateescape")] = (mode, kind, oid)
    return result


def classify(base, local, official) -> str:
    if local == official:
        return "identical"
    if official is None:
        return "local_only"
    if local is None:
        return "official_only"
    if local == base:
        return "upstream_changed_only"
    if official == base:
        return "local_changed_only"
    return "both_changed"


def scope(path: str) -> str:
    if path.startswith("TMessagesProj/src/main/java/org/telegram/"):
        return "telegram_java"
    if path.startswith("TMessagesProj/src/main/res/"):
        return "android_resources"
    if path.startswith("TMessagesProj/jni/"):
        return "native"
    if path.startswith("TMessagesProj/src/main/java/"):
        return "other_java"
    return "build_and_other"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local-ref", default="HEAD")
    parser.add_argument("--official-ref", default="telegram/master")
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    local_oid = git(root, "rev-parse", args.local_ref).decode().strip()
    official_oid = git(root, "rev-parse", args.official_ref).decode().strip()
    base_oid = git(root, "merge-base", local_oid, official_oid).decode().strip()
    base, local, official = (tree(root, ref) for ref in (base_oid, local_oid, official_oid))
    rows = []
    for path in sorted(local.keys() | official.keys()):
        b, l, o = base.get(path), local.get(path), official.get(path)
        rows.append({
            "path": path,
            "scope": scope(path),
            "status": classify(b, l, o),
            "kind": "submodule" if any(x and x[1] == "commit" for x in (b, l, o)) else "file",
            "base_oid": b[2] if b else "",
            "local_oid": l[2] if l else "",
            "official_oid": o[2] if o else "",
        })
    args.output_dir.mkdir(parents=True, exist_ok=True)
    csv_path = args.output_dir / "official-13.4.6-file-inventory.csv"
    with csv_path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    counts = {name: dict(Counter(r["status"] for r in rows if r["scope"] == name))
              for name in sorted({r["scope"] for r in rows})}
    summary = {
        "local_ref": args.local_ref, "local_oid": local_oid,
        "official_ref": args.official_ref, "official_oid": official_oid,
        "base_oid": base_oid, "total_paths": len(rows), "counts_by_scope": counts,
        "note": "Committed trees only; local working-tree patches are intentionally excluded. File-level differences do not imply missing features. Submodule contents require separate analysis.",
    }
    (args.output_dir / "official-13.4.6-inventory-summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    print(f"CSV: {csv_path}")


if __name__ == "__main__":
    main()
