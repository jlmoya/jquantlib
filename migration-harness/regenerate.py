#!/usr/bin/env python3
"""Run the C++ probes and compare what they write with the committed references.

    regenerate.py                 compare only; exit 1 if anything is wrong or has moved
    regenerate.py --write         also replace the references that changed
    regenerate.py heston          only the probes whose name contains "heston"

Every probe runs several times in its own empty folder, so nothing in the repository changes unless --write is given.
It refuses to go on when a reference could not be trusted: a probe source without a binary, a binary without a source, a
probe that fails, writes nothing, writes a file of another probe or gives different numbers from one run to the next.
"""
import argparse
import json
import math
import os
import re
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from fractions import Fraction
from pathlib import Path

HARNESS = Path(__file__).resolve().parent
JSON_STRING = r'"[^"\\]*(?:\\.[^"\\]*)*"'
JSON_TOKEN = re.compile(rf'"generated_at"\s*:\s*(?P<timestamp>{JSON_STRING})|{JSON_STRING}|[{{}}\[\]]')


def strip_timestamp(text):
    """Mask only ReferenceWriter's top-level timestamp, keeping the original spelling and line numbers."""
    depth = 0
    for token in JSON_TOKEN.finditer(text):
        if token[0] in ("{", "["):
            depth += 1
        elif token[0] in ("}", "]"):
            depth -= 1
        elif depth == 1 and token["timestamp"] is not None:
            start, end = token.span("timestamp")
            text = text[:start] + '""' + text[end:]
            break
    return "\n".join(text.splitlines())


def run_probe(binary, runs, timeout, root):
    """Return ({relative path: text}, problem or None) for one probe."""
    if runs <= 0:
        return {}, "runs must be positive"
    first = None
    for i in range(runs):
        cwd = root / f"{binary.name}.{i}"
        cwd.mkdir()
        try:
            done = subprocess.run([str(binary)], cwd=cwd, capture_output=True, text=True, timeout=timeout)
        except subprocess.TimeoutExpired:
            return {}, f"still running after {timeout} s"
        if done.returncode != 0:
            return {}, f"exit code {done.returncode}: {done.stderr.strip()[-200:]}"
        files = {str(p.relative_to(cwd / "references")): p.read_text() for p in cwd.glob("references/**/*.json")}
        if not files:
            return {}, "writes no reference"
        if first is None:
            first = files
        else:
            # Keep the first changed line in the report. The working directories are temporary.
            for path in sorted(first.keys() | files.keys()):
                message = f"gives different output on run {i + 1} in {path}"
                if path not in first or path not in files:
                    return first, message + " (file set changed)"
                before = strip_timestamp(first[path]).split("\n")
                after = strip_timestamp(files[path]).split("\n")
                if before != after:
                    for number, (old, new) in enumerate(zip(before, after), 1):
                        if old != new:
                            return first, f"{message} at line {number}: {old[:180]!r} -> {new[:180]!r}"
                    return first, f"{message} ({len(before)} lines -> {len(after)} lines)"
    return first, None


def scaled_move(old, new):
    """Scale a finite difference without rounding an integer to double first."""
    if type(old) is not type(new):
        old, new = Fraction(old), Fraction(new)
    scale = max(abs(old), abs(new), 1e-2)
    delta = abs(old - new)
    if isinstance(delta, float) and math.isinf(delta):
        # Opposite finite extremes overflow before division.
        return abs(old / scale - new / scale)
    size = float(delta / scale)
    if size == 0 and isinstance(delta, int):
        # One unit in a very large integer can be smaller than the least subnormal ratio.
        return Decimal(delta) / Decimal(scale)
    return size


def differences(old, new, path=""):
    """Yield (path, size) for each value that differs; the size is None when it is not a number that moved."""
    if isinstance(old, dict) and isinstance(new, dict):
        for key in sorted(old.keys() | new.keys()):
            if key in old and key in new:
                yield from differences(old[key], new[key], f"{path}/{key}")
            else:
                yield f"{path}/{key}", None
    elif isinstance(old, list) and isinstance(new, list):
        named = all(isinstance(x, dict) and "name" in x for x in old + new)
        if named:
            # Some fits share the same name across models. Preserve all of them by position.
            before = {x["name"]: x for x in old}
            after = {x["name"]: x for x in new}
            if len(before) == len(old) and len(after) == len(new):
                yield from differences(before, after, path)
                return
        if len(old) != len(new):
            yield path, None
        else:
            for i, (a, b) in enumerate(zip(old, new)):
                yield from differences(a, b, f"{path}[{i}]")
    elif isinstance(old, bool) or isinstance(new, bool):
        if old is not new:
            yield path, None
    elif isinstance(old, (int, float)) and isinstance(new, (int, float)):
        if old == new:
            if old == 0 and math.copysign(1, old) != math.copysign(1, new):
                yield path, None
            return
        if all(isinstance(x, float) and math.isnan(x) for x in (old, new)):
            return
        if any(isinstance(x, float) and not math.isfinite(x) for x in (old, new)):
            yield path, None
        else:
            yield path, scaled_move(old, new)
    elif old != new:
        yield path, None


def load_reference(text):
    # JSON routes bare -0 through the integer parser, which would discard its sign.
    return json.loads(text, parse_int=lambda token: -0.0 if token == "-0" else int(token))


def case_differences(old, new):
    if ("cases" in old) != ("cases" in new):
        yield "/cases", None
    elif "cases" in old:
        yield from differences(old["cases"], new["cases"])


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("pattern", nargs="?", default="", help="part of a probe name")
    parser.add_argument("--write", action="store_true", help="replace the references that changed")
    parser.add_argument("--runs", type=int, default=3, help="positive number of runs per probe (default 3)")
    parser.add_argument("--jobs", type=int, default=max(1, (os.cpu_count() or 4) // 2))
    parser.add_argument("--timeout", type=int, default=600, help="seconds allowed for one run")
    parser.add_argument("--probes", type=Path, default=HARNESS / "cpp/build/probes", help="folder of the built probes")
    parser.add_argument("--references", type=Path, default=HARNESS / "references")
    args = parser.parse_args()
    if args.runs <= 0:
        parser.error("--runs must be positive")
    if args.jobs < 1:
        parser.error("--jobs must be positive")

    problems = []
    names = [p.stem for p in (HARNESS / "cpp/probes").rglob("*_probe.cpp")]
    sources = set(names)
    problems += [f"{n}: two sources with this name" for n in sorted(sources) if names.count(n) > 1]
    binaries = {p.name: p for p in args.probes.glob("*_probe") if os.access(p, os.X_OK)}
    missing = sorted(n for n in sources - binaries.keys() if args.pattern in n)
    orphans = sorted(n for n in binaries.keys() - sources if args.pattern in n)
    problems += [f"{n}: no binary, so it does not compile or was never built" for n in missing]
    problems += [f"{n}: a binary without a source" for n in orphans]
    selected = [binaries[n] for n in sorted(sources & binaries.keys()) if args.pattern in n]
    if not selected:
        problems.append(f"no probe matches {args.pattern!r}")

    produced, owner = {}, {}
    with tempfile.TemporaryDirectory() as tmp, ThreadPoolExecutor(args.jobs) as pool:
        results = list(pool.map(lambda b: run_probe(b, args.runs, args.timeout, Path(tmp)), selected))
    for binary, (files, problem) in zip(selected, results):
        if problem:
            problems.append(f"{binary.name}: {problem}")
            continue
        for rel, text in files.items():
            if rel in owner:
                problems.append(f"{binary.name}: writes {rel}, as {owner[rel]} does")
            owner[rel] = binary.name
            produced[rel] = text

    committed = {str(p.relative_to(args.references)) for p in args.references.rglob("*.json")}
    if not args.pattern:
        problems += [f"{r}: no probe writes this reference" for r in sorted(committed - produced.keys())]

    moved = []
    for rel, text in sorted(produced.items()):
        target = args.references / rel
        old = target.read_text() if target.exists() else None
        if old is not None and strip_timestamp(old) == strip_timestamp(text):
            continue
        found = [] if old is None else list(case_differences(load_reference(old), load_reference(text)))
        numbers = [d for d in found if d[1] is not None]
        worst = max(numbers, key=lambda d: d[1], default=None)
        note = "new" if old is None else f"{len(found)} values"
        if worst:
            note += f", largest move {worst[1]:.1e} at {worst[0]}"
        if len(numbers) < len(found):
            note += f", not a number: {next(p for p, size in found if size is None)}"
        moved.append((worst[1] if worst else 0.0, rel, note))
        if args.write:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text)

    print(f"{len(selected)} probes, {args.runs} runs each; {len(produced)} references, {len(moved)} changed")
    for _, rel, note in sorted(moved, reverse=True):
        print(f"  {rel}: {note}")
    for p in problems:
        print(f"PROBLEM {p}")
    if problems or (moved and not args.write):
        sys.exit(1)


if __name__ == "__main__":
    main()
