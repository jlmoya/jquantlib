"""usage: report.py <folder with .tsv>   how tight the limits of the tests are; one unit is 1e-14 + 1e-12 |x|"""
import collections, pathlib, sys
rows = collections.defaultdict(lambda: [0, 0.0, float("inf"), 0.0, 0.0, "", "", "", set()])
for f in pathlib.Path(sys.argv[1]).rglob("*.tsv"):
    for line in f.read_text().splitlines():
        site, kind, n, units, least, most, share, a, b, test = line.split("\t")
        r = rows[site]; r[0] += int(n)
        if float(units) >= r[1]: r[1], r[5], r[6], r[7] = float(units), a, b, test
        r[2] = min(r[2], float(least)); r[3] = max(r[3], float(most)); r[4] = max(r[4], float(share)); r[8].add(kind)
known = {k: v for k, v in rows.items() if v[2] != float("inf")}
tight = {k for k, v in known.items() if v[3] <= 1.01}
free = {k for k, v in known.items() if k not in tight and v[1] <= 1}
print(len(rows), "places compare numbers;", len(known), "with a known limit:", len(tight), "tight or exact,", len(free),
      "looser although tight would pass,", len(known) - len(tight) - len(free), "looser and needed")
unknown = {k: v for k, v in rows.items() if k not in known}
print(len(unknown), "with an unknown limit, of these", sum(v[1] <= 1 for v in unknown.values()), "within the tight one")
def show(title, keys):
    print("\n" + title)
    for k in sorted(keys, key=lambda k: (-rows[k][1], k)):
        v = rows[k]
        print(f"  {k}  n={v[0]} units={v[1]:.1e} limit={v[2]:.1e}..{v[3]:.1e} used={v[4]:.0%} {v[5]} {v[6]} {v[7]} {'+'.join(sorted(v[8]))}")
show("looser and needed", known.keys() - tight - free)
show("looser although tight would pass", free)
show("unknown", unknown)
