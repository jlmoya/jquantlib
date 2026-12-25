#!/usr/bin/env python3
"""Turn the tables of free direction integers in sobolrsg.cpp into Java classes.

The tables are pure data, and too large for Java array literals (a method may have 64 KiB of byte code). Each class
holds its table as text: rows of variable-length integers, each row led by its length, deflated and then in Base64.
The 0 that ends a row in C++ is left out.

usage: extract-sobol-tables.py <C++ QuantLib checkout> <folder of org.jquantlib.math.randomnumbers>
"""
import base64
import re
import sys
import zlib
from pathlib import Path

TABLES = {
    "Kuo": ("Kuoinitializers", "Kuo direction integers"),
    "Kuo2": ("Kuo2initializers", "second Kuo direction integers"),
    "Kuo3": ("Kuo3initializers", "third Kuo direction integers"),
    "JoeKuoD5": ("JoeKuoD5initializers", "Joe-Kuo D5 direction integers"),
    "JoeKuoD6": ("JoeKuoD6initializers", "Joe-Kuo D6 direction integers"),
}
LINE = 112
CONSTANT = LINE * 580  # a string constant holds less than 64 KiB

JAVA = '''/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */

/*
 The direction integers are due to Stephen Joe and Frances Kuo, see http://web.maths.unsw.edu.au/~fkuo/sobol/
 */
package org.jquantlib.math.randomnumbers;

/**
 * The {name} of {{@link SobolRsg}} for dimensions 2 to {last}. Generated from {{@code ql/math/randomnumbers/sobolrsg.cpp}}
 * by {{@code migration-harness/tools/extract-sobol-tables.py}}, do not edit.
 */
final class {java}Initializers {{

    /** Row k belongs to dimension k + 2. */
    static final int[][] INITIALIZERS = SobolTable.decode({rows},
{blob});

    private {java}Initializers() {{
        // only static members
    }}
}}
'''


def varint(value: int) -> bytes:
    out = bytearray()
    while value > 127:
        out.append(value & 127 | 128)
        value >>= 7
    out.append(value)
    return bytes(out)


def constant(text: str) -> str:
    lines = [text[i:i + LINE] for i in range(0, len(text), LINE)]
    return '            """\n' + "".join(f"            {line}\\\n" for line in lines) + '            """'


def main() -> None:
    cpp = (Path(sys.argv[1]) / "ql/math/randomnumbers/sobolrsg.cpp").read_text(encoding="latin-1")
    out = Path(sys.argv[2])
    arrays = {m[1]: m[2] for m in re.finditer(r"(\w+)\s*\[\d*\]\s*=\s*\{([^}]*)\}", cpp)}
    for java, (table, name) in TABLES.items():
        rows = [[int(v) for v in re.findall(r"\d+", arrays[row])] for row in re.findall(r"\w+", arrays[table])]
        assert all(row[-1] == 0 and 0 not in row[:-1] for row in rows)
        raw = b"".join(varint(len(row) - 1) + b"".join(varint(v) for v in row[:-1]) for row in rows)
        text = base64.b64encode(zlib.compress(raw, 9)).decode()
        blob = ",\n".join(constant(text[i:i + CONSTANT]) for i in range(0, len(text), CONSTANT))
        (out / f"{java}Initializers.java").write_text(
            JAVA.format(java=java, name=name, last=len(rows) + 1, rows=len(rows), blob=blob))
        print(java, len(rows), "rows,", len(text), "characters")


if __name__ == "__main__":
    main()
