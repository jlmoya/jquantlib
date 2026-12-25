# verify-g2: adversarial check of slices d, e, f, g (v1.43 -> v1.44.1)

Checked 2026-12-24 at Java 186b2b2d and Python 3780f4b, C++ from the local bare clone. Static reading plus three read-only counting
scripts in `verify-g2-work/` (`cases.py`, `refs.py`, `calkeys.py`). Nothing was compiled, no probe or test was run, neither repo was
changed. Someone else was editing Java calendar sources (23 entries in git status) during this check, so the calendar claims
describe HEAD, not the working tree.

## Corrections that change the plan
1. **f "Seven Python references have no consuming test" is wrong: it is three.** `cluster/ws1` is read by pquantlib-contrib
   (test_xorshift_random.py:39); `ws2`, `ws2_java`, `ws3fd1` by pquantlib-helpers (test_binomial_dividend_vanilla_engine.py:73-74,
   test_fd_dividend_engines.py:68, test_crr_dividend_option.py:52, test_fd_dividend_option.py:57, test_tridiagonal_operator.py:23,
   test_operators.py:25, test_finite_difference_model.py:31). Unread: `cluster/w8b/creditriskplus` (13 keys, all equal to w8b),
   `v143/experimental/creditlm`, `v143/experimental/volatility`. Plan phase 1 says "remove duplicate or unread references";
   deleting the ws* files on this item's evidence would break those tests.
2. Already fixed by later commits: Python test CI and publish gate (d54628e), CI triggers on migration/**, coverage gate exit code
   and CI job (58572b7a, d54628e), showcase dependencies (59cf1d1: lock now has streamlit 1.69.0, pillow 13.0.0, urllib3 2.8.1,
   anyio 4.16.0, certifi 2026.11.20, no gitpython), org.json 20260719 (a74b2713). No CI run result was seen.
3. Java LmFixedVolatilityModel off-by-one: Java only. Python uses bisect_right(..., hi=len-1) (lm_fixed_vol_model.py:82).
4. f "Optionlet strippers" duplicates d and is L, not M.

## Missed by the inventories
1. **Java Gaussian1dSmileSection.optionPrice always throws (:231) and volatilityImpl catches it, so with an engine set every
   volatility is silently 0.0** (:196-208). Gaussian1dSwaptionVolatility delegates to it. The builders and engines it waits for
   exist. Gaussian1dVolTest skips the engine-dependent cases (:11). C++ gaussian1dsmilesection.cpp has full bodies.
2. **Java CoxIngersollRoss never applies the Feller constraint.** The comment (:65) says the C++ default is
   withFellerConstraint=false; the header says `= true` at v1.42.1, v1.43 and v1.44.1. C++ puts VolatilityConstraint(k, theta) on
   sigma. Java uses PositiveConstraint; its own VolatilityConstraint class (:224) is unused, and there is no constructor flag here or in
   ExtendedCoxIngersollRoss. Changes constrained calibration. Python has the flag, default True.
3. Python Period equality is field by field (frozen dataclass), so 60M != 5Y; C++ says equal. Worked around locally in
   optionlet_stripper.py:64-80.
4. Python OptionletStripper.settlement_days returns 0 on a fixed-reference surface; C++ throws, so OptionletStripper2 is accepted
   where C++ rejects it (optionlet_stripper.py:243-259, documented there, in no item).
5. Python uses 1/sqrt(2) computed at run time, one ulp below the C++ literal, in cumulative_normal_distribution.py:23 and
   normal_distribution.py:35 (0x1.6a09e667f3bcc vs ...bcd). It affects every engine, not only the red test. Java has the literal.
6. 46 v1.43 C++ cases have no same-named Java test. The inventory names only the six in calendars.cpp. Some are covered under other
   names (LBFGSBTest, G2ProcessV143Test, SpreadEnginesV143Test); each needs mapping for plan criterion 4.
7. After the re-pin, the enforced coverage gate fails in both CIs until each new class is ported or allowlisted.
8. Java Israel.java:96 says C++ v1.43 removed Market::Settlement; v1.44.1 israel.hpp:105 still has it, deprecated.

## Counts reproduced
- Test cases: 1332 -> 1564, +236, -4 (testPerturbative, testItalyExchange, testTermVolatilityStripping1ON,
  testZeroTermStructureWithNominalCurve). Per-file counts match the inventory.
- Same-named tests for v1.43 cases: Java 1286, Python 27, of 1332. New cases by name: Java 5 generic collisions, Python 0.
- Java reads 20 of the 53 calendar cases in time/calendars/all.json; hong_kong, canada, united_kingdom, united_states and 29
  others are never asserted at HEAD. A full-range test is being added, uncommitted.
- Strict xfails 6 + 1 + 1 = 8; skips 2 + 3 = 5. Java gated tests 6 + 7 + 3 + 1 + 1 + 1 = 19.
- FMA: Python in 4 files, Java 1 outside the kernels and 47 inside.

## ju_call_one_day
Confirmed: the test docstring blames math.erf, but Python's M_SQRT_2 is one ulp low, and v1.44.1 rewrites the Ju formulas in terms of
alpha/h and changes the Barone-Adesi seed. Not re-measured by me: the analyst's figures (still outside 1e-12 after the constant) and the
contraction explanation. Fix the constant, port the new formulas, regenerate, then judge.

## Not verified
Compilation of probes, which references move, Linux behaviour, CI run results, live alerts, the unfixed Pillow advisory, and whether
gated or skipped tests pass once enabled.
