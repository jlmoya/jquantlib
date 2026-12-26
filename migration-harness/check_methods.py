#!/usr/bin/env python3
"""Compare public QuantLib method names to Java declarations and reject new stubs.

Run python3 migration-harness/check_methods.py [--source <QuantLib source root>].
This complements check_coverage.py (class coverage). Names are compared on
same-named types, including inherited declarations and record components.
Overloads count once. Java visibility and package collisions are not checked. Constructors, operators, free functions and signature
or numerical equivalence are outside this lexical check. The refusal scan
also covers Java-only classes, helpers, samples and nested implementations.
"""
from __future__ import annotations

import argparse
import csv
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
LEXEME = re.compile(r"""//[^\n]*|/\*.*?\*/|"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'""", re.S)
JAVA = re.compile(r"\b(class|interface|enum|record)\s+(\w+)([^;{}]*)\{")
CPP = re.compile(r"\b(class|struct)\s+(?:QL_DEPRECATED\s+)?(?:\w+::)*([A-Z]\w*)"
                 r"\s*(?:final\s*)?(?::(?!:)[^;{}]*)?\{")
CALL = re.compile(r"\b(\w+)\s*\(")
BRACE = re.compile("[{}]")
ACCESS = re.compile(r"\b(public|protected|private)\s*:")
ANNOTATION = re.compile(r"@\w+(?:\([^()]*\))?")
GENERIC = re.compile(r"<[^<>]*>")


def plain(name):
    return name.lower().replace("_", "")


def code(text):
    # Keep offsets so diagnostics can refer back to the original source.
    return LEXEME.sub(lambda match: " " * len(match[0]), text)


def closing_braces(text):
    ends, stack = {}, []
    for mark in BRACE.finditer(text):
        if mark[0] == "{":
            stack.append(mark.start())
        elif stack:
            ends[stack.pop()] = mark.start()
    return ends


def blocks(text, declaration):
    """Yield each class with its immediate members, excluding nested bodies."""
    ends = closing_braces(text)
    for match in declaration.finditer(text):
        start = match.end()
        end = ends.get(start - 1)
        if end is None:
            continue
        parts = []
        while (opening := text.find("{", start, end)) >= 0:
            parts.append(text[start:opening])
            start = ends[opening] + 1
        parts.append(text[start:end])
        yield match, ";".join(parts)


def java_types(text, methods, parents):
    for match, body in blocks(text, JAVA):
        owner = match[2].lower()
        names = methods[owner]
        header = match[3].split("permits")[0]
        while GENERIC.search(header):
            header = GENERIC.sub("", header)
        if match[1] == "record":
            components = header.partition("(")[2].partition(")")[0]
            for field in components.split(","):
                if field.strip():
                    names.add(plain(field.split()[-1]))
        for group in re.split(r"\b(?:extends|implements)\b", header)[1:]:
            for base in group.split(","):
                parents[owner].add(base.strip().split(".")[-1].lower())
        for member in body.split(";"):
            member = ANNOTATION.sub("", member)
            call = CALL.search(member)
            if call and "=" not in member[:call.start()]:
                names.add(plain(call[1]))
            elif field := re.search(r"\b(\w+)\s*$", member.partition("=")[0]):
                names.add("$" + plain(field[1]))


def inherited(owner, methods, parents):
    names, visited, todo = set(), set(), [owner]
    while todo:
        current = todo.pop()
        if current in visited:
            continue
        visited.add(current)
        names.update(methods.get(current, ()))
        todo.extend(parents.get(current, ()))
    return names


def cpp_methods(text):
    text = re.sub(r"\[\[.*?\]\]", "", text, flags=re.S)
    text = re.sub(r"^[ \t]*#.*", "", text, flags=re.M)
    for match, body in blocks(text, CPP):
        owner = match[2]
        sections = ACCESS.split(body)
        visibility = "public" if match[1] == "struct" else "private"
        for i in range(0, len(sections), 2):
            if (sections[i-1] if i else visibility) != "public":
                continue
            for member in sections[i].split(";"):
                # Ignore member initializers after a constructor's braced default parameter.
                if re.match(r"\s*[,):]", member):
                    continue
                member = re.sub(r"(?:std|ext)::function\s*<[^;]*?>", "Callback", member)
                call = CALL.search(member)
                if not call:
                    continue
                prefix = member[:call.start()]
                name = call[1]
                if ("=" in prefix or re.search(r"\b(operator|friend|using|typedef)\b", prefix)
                        or name == owner or name.startswith("QL_") or name == "BOOST_PREVENT_MACRO_SUBSTITUTION"
                        or name in
                        {"operator", "static_assert", "decltype", "sizeof", "noexcept", "explicit",
                         "void", "const", "defined", "function", "return", "if", "for", "while"}):
                    continue
                yield owner, name


# Language mappings are deliberately finite. Require the replacement
# declarations too, so deleting e.g. Array.first() breaks coverage of front().
def equivalents():
    result = {}

    def map_to(owner, names, *targets):
        for name in names.split():
            result[owner, name] = tuple(t.replace("*", name) for t in targets)

    map_to("RangeAccrualFloatersCoupon", "observationsSchedule", "RangeAccrualFloatersCoupon.observationSchedule")
    map_to("Exercise", "dateAt", "Exercise.date")  # List.get already checks the index
    for engine in ("FFTEngine", "FFTVarianceGammaEngine", "FFTVanillaEngine"):
        map_to(engine, "clone", engine + ".clone1")  # Object.clone has a different contract
    map_to("MatchHelper", "NPV", "MatchHelper.swapNpv")
    map_to("Link", "linkTo", "Handle.internalLinkTo")
    map_to("Link", "currentLink empty", "Handle.*")
    map_to("Index", "update", "InterestRateIndex.update", "EquityIndex.update", "InflationIndex.update")
    map_to("Array", "front", "Array.first")
    map_to("Array", "back", "Array.last")
    map_to("Array", "rbegin rend", "Array.begin", "Array.end")
    map_to("Matrix", "size1", "Matrix.rows")
    map_to("Matrix", "size2", "Matrix.columns")
    # Row and column views use integer begin/end offsets in either direction.
    map_to("Matrix", "begin end rbegin rend", "Matrix.get", "Matrix.rows", "Matrix.columns")
    for axis in ("row", "column"):
        for edge in ("begin", "end", "rbegin", "rend"):
            map_to("Matrix", axis + "_" + edge, "Matrix.range" + axis[:3].title(), "Array.begin", "Array.end")
    map_to("Path", "begin end rbegin rend", "Path.get", "Path.length")
    map_to("Schedule", "begin end", "Schedule.dates")
    map_to("TimeGrid", "rbegin rend", "TimeGrid.get", "TimeGrid.size")
    map_to("TimeSeries", "begin end cbegin cend", "TimeSeries.entrySet")
    map_to("TimeSeries", "rbegin rend crbegin crend", "TimeSeries.descendingMap")
    map_to("TimeSeries", "dates", "TimeSeries.keySet")
    map_to("TqrEigenDecomposition", "eigenvalues", "TqrEigenDecomposition.$d")
    map_to("TqrEigenDecomposition", "eigenvectors", "TqrEigenDecomposition.$ev")
    map_to("Settings", "baseCurrency conversionType", "Money.$*")  # Money::Settings
    map_to("Ranlux64UniformRng", "next", "RanluxUniformRng.next")
    map_to("MarketModelComposite", "finalize", "MarketModelComposite.finalizeComposite")
    map_to("Observer", "registerWith", "Observable.addObserver")
    map_to("Observer", "unregisterWith", "Observable.deleteObserver")
    map_to("Observer", "unregisterWithAll", "WithSources.unregisterWithAll", "CashFlow.unregisterWithAll")
    for owner in ("EulerDiscretization", "EndEulerDiscretization"):
        map_to(owner, "covariance diffusion drift variance", owner + ".*Discretization")
    for name in ("lower", "diag", "upper"):
        map_to("ModTripleBandLinearOp", name, "ModTripleBandLinearOp.*At", "ModTripleBandLinearOp.set" + name)
    # Template specializations become concrete Java engines and nested builders.
    map_to("MCLookbackEngine", "calculate", *(
        "MCContinuous" + kind + "LookbackEngine.calculate"
        for kind in ("Fixed", "PartialFixed", "Floating", "PartialFloating")))
    map_to("MakeMCLookbackEngine", "withAbsoluteTolerance withAntitheticVariate withBrownianBridge "
           "withMaxSamples withSamples withSeed withSteps withStepsPerYear", "FixedBuilder.*",
           "FloatingBuilder.*", "PartialFixedBuilder.*", "PartialFloatingBuilder.*")
    map_to("AbcdInterpolationImpl", "k", "AbcdInterpolation.k")
    map_to("BicubicSpline", "derivativeX derivativeY derivativeXY secondDerivativeX secondDerivativeY",
           "BicubicSplineInterpolation.*")
    map_to("KernelInterpolation2DImpl", "setInverseResultPrecision", "KernelInterpolation2D.setInverseResultPrecision")
    map_to("LagrangeInterpolationImpl", "updatedValue", "LagrangeInterpolationImpl.value")
    map_to("XABRInterpolationImpl", "update", "XABRInterpolationImpl.calculate")
    # Java splines compute coefficients locally on flat storage.
    map_to("MultiCubicSpline", "set_shared_coefficients set_shared_increments", "MultiCubicSpline.evaluate")
    map_to("FdmNdimSolver", "setValue", "FdmNdimSolver.layoutToGrid")
    map_to("Cube", "points setLayer setPoints", "Cube.setElement", "Cube.$points")
    map_to("Cube", "optionDates optionTimes swapLengths swapTenors", "Cube.$*")
    # Numerical traits use constants. C++ dilationFactor and ZabrSpecs.eps
    # are unused in the active transforms.
    map_to("NoArbSabrSpecs", "eps", "NoArbSabrSpecs.$eps")
    map_to("SviSpecs", "eps1 eps2", "SviSpecs.$*_val")
    for spec in ("SABRSpecs", "ZabrSpecs"):
        map_to(spec, "eps1 eps2", spec + ".$*")
        map_to(spec, "dilationFactor", spec + ".direct")
    map_to("ZabrSpecs", "eps", "ZabrSpecs.direct")
    return result


EQUIVALENTS = equivalents()
# No callable counterpart. Scope these exceptions to their defining header.
EXCEPTIONS = {
    ("cashflows/conundrumpricer.hpp", "NumericHaganPricer", "refineIntegration"):
        "conundrumpricer.cpp:363,397-408 disables the only call and the loop never enters",
    ("experimental/credit/basecorrelationstructure.hpp", "BaseCorrelationTermStructure", "ImplicitCorrelation"):
        "declaration only at line 95",
    ("experimental/swaptions/haganirregularswaptionengine.hpp", "HaganIrregularSwaptionEngine", "LGMPrice"):
        "declaration only at line 89",
    ("termstructures/globalbootstrap.hpp", "MultiCurveBootstrap", "finalizeCalculation"):
        "declaration only at line 62",
    ("termstructures/globalbootstrap.hpp", "MultiCurveBootstrap", "setOtherContributorsToValid"):
        "declaration only at line 61, runMultiCurveBootstrap sets validity directly",
    ("math/interpolations/multicubicspline.hpp", "Data", "swap"):
        "C++ recursive storage. MultiCubicSpline uses flat arrays and Java reference assignment",
    ("methods/finitedifferences/operators/fdmlinearopiterator.hpp", "FdmLinearOpIterator", "swap"):
        "C++ iterator value exchange. Java exchanges iterator references",
}


# Statements in the reviewed inventory are matched by file, method, text and
# count. A new stub in another overload or with a different message still fails.
METHOD = re.compile(r"\b(\w+)\s*\([^;{}()]*\)\s*(?:throws\s+[\w.,\s]+)?\{")
STATEMENT = re.compile(r"\b(?:throw\b|QL\s*\.\s*(?:require|ensure|fail|error)\s*\()[^;{}]*;")
MARKER = re.compile(r"unsupportedoperationexception|notimplemented|unimplemented|"
                    r"(?:not|non)[\s_-]+(?:yet[\s_-]+)?(?:implemented|ported|supported yet|available yet|wired)|"
                    r"not yet (?:available|supported)|engine not available|does not implement|must (?:be )?implement|"
                    r"unsupported operation|\b(?:todo|fixme|placeholder)\b|\"\s*(?:stub|not supported|unsupported)\s*\"", re.I)


def refusals(path, raw, text):
    ends = closing_braces(text)
    methods = [m for m in METHOD.finditer(text)
               if m[1] not in {"if", "while", "switch", "for", "catch", "synchronized", "try"}]
    # A generated placeholder can be a bare default return or an empty body.
    # Require an explicit stub comment to avoid flagging legitimate no-ops.
    for method in methods:
        start = method.end()
        end = ends.get(start - 1)
        if end is not None and re.fullmatch(r"\s*(?:return\s*(?:null|false|0)?\s*;)?\s*", text[start:end]):
            body = raw[start:end]
            if any(m[0].startswith("/") and MARKER.search(m[0]) for m in LEXEME.finditer(body)):
                yield (path, method[1], " ".join(body.split())), raw.count("\n", 0, start) + 1
    for statement in STATEMENT.finditer(text):
        start, end = statement.span()
        original = LEXEME.sub(lambda m: " " if m[0].startswith("/") else m[0], raw[start:end])
        method = next((m for m in reversed(methods) if m.end() <= start < ends.get(m.end()-1, 0)), None)
        unconditional = (method and not text[method.end():start].strip()
                         and text[end:].lstrip().startswith("}"))
        fail = re.match(r"throw|QL\s*\.\s*(?:fail|error|(?:require|ensure)\s*\(\s*false\b)", statement[0])
        if (unconditional and fail) or MARKER.search(original):
            yield (path, method[1] if method else "<initializer>", " ".join(original.split())), raw.count("\n", 0, start)+1


def inventory(file):
    allowed = Counter()
    with file.open(encoding="utf-8", newline="") as records:
        for row in csv.DictReader(records):
            if not row["reason"].strip():
                raise ValueError(f"Missing reason for {row}")
            allowed[row["file"], row["method"], row["statement"]] += 1
    return allowed


def audit(source, repo, allowed):
    methods, parents = defaultdict(set), defaultdict(set)
    issues = []
    remaining = Counter(allowed)
    for root in sorted(repo.glob("*/src/main/java")):
        for file in sorted(root.rglob("*.java")):
            raw = file.read_text(encoding="utf-8")
            text = code(raw)
            java_types(text, methods, parents)
            path = file.relative_to(root).as_posix()
            for key, line in refusals(path, raw, text):
                if remaining[key]:
                    remaining[key] -= 1
                else:
                    issues.append(f"{path}:{line}: unreviewed refusal in {key[1]}: {key[2]}")
    for key, count in remaining.items():
        if count:
            issues.append(f"{key[0]}: stale refusal in {key[1]}: {key[2]}")
    required = set()
    for file in sorted((source / "ql").rglob("*.hpp")):
        for owner, name in cpp_methods(code(file.read_text(encoding="utf-8", errors="replace"))):
            if owner.lower() in methods:
                required.add((file.relative_to(source / "ql").as_posix(), owner, name))
    if not required:
        issues.append("No common methods found. Check the QuantLib source and Java checkout.")
    for header, owner, name in sorted(required):
        have = inherited(owner.lower(), methods, parents)
        key = plain(name)
        if have.intersection((key, "get" + key, "is" + key)) or (header, owner, name) in EXCEPTIONS:
            continue
        targets = EQUIVALENTS.get((owner, name))
        if not targets:
            issues.append(f"{header}: missing {owner}.{name}")
            continue
        for target in targets:
            typ, member = target.split(".")
            if plain(member) not in inherited(typ.lower(), methods, parents):
                issues.append(f"{header}: missing {owner}.{name} (expected {target})")
    return len(required), issues


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=HERE / "cpp" / "quantlib")
    args = parser.parse_args()
    if not (args.source / "ql").is_dir():
        parser.error(f"no ql directory under {args.source}. Initialize the pinned submodule or pass --source")
    allowed = inventory(HERE / "method-refusals.csv")
    total, issues = audit(args.source, HERE.parent, allowed)
    print(f"{total} C++ method names, {sum(allowed.values())} reviewed refusals, {len(issues)} issues")
    for issue in issues:
        print(issue)
    return int(bool(issues))


if __name__ == "__main__":
    sys.exit(main())
