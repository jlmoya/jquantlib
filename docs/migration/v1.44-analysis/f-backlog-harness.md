# f-backlog-harness: backlog, harness and recorded notes, re-checked against v1.44.1

Trees read: jquantlib `68590c55`, pquantlib `0dba816` (both clean before and after), upstream bare clone tags v1.43 and v1.44.1.
Method: static reading and diffs. Nothing was compiled, no probe or test suite was run. One exception, disclosed: a scratch
script (`f-work/ju_experiment.py`) imported the installed pquantlib package with bytecode writing off and priced two options in
memory, to test the recorded cause of the one red test. It wrote nothing to either repo.

Path prefixes: J = `jquantlib/src/main/java/org/jquantlib/`, P = `pquantlib/src/pquantlib/`, H = `pquantlib/migration-harness/`.

## 1. The ten upstream defects, plus one the notes miss

| # | Defect | v1.44.1 | Java | Python |
|---|---|---|---|---|
| 1 | Ziggurat wedge bracketing | FIXED, zigguratgaussianrng.hpp ~107-116, `fiPlus1 + (fi - fiPlus1) * w < pdf(x)` (20f398974, 98396d65f, PR 2722) | bug still there, J math/randomnumbers/ZigguratGaussianRng.java ~249: NEEDED | bug still there, P math/randomnumbers/ziggurat_gaussian_rng.py ~112: NEEDED |
| 2 | AssetSwap unchecked casts | not fixed, file unchanged (assetswap.cpp ~206-232) | falls back, AssetSwap.java:418-464 | raises, asset_swap.py:428-475 |
| 3 | LinearTsrPricer passes vegaRatio_ | not fixed, lineartsrpricer.cpp:310 | reproduced, LinearTsrPricer.java:363-365 | reproduced, linear_tsr_pricer.py:594 |
| 4 | RangeAccrualLeg `Leg leg(n)` then push_back | not fixed, rangeaccrual.cpp:643 | sane, RangeAccrualLeg.java:206 | sane, range_accrual.py:870 |
| 5 | Pearson spread engine | not fixed, pearsonspreadengine.cpp:73-75 | reproduced, PearsonSpreadEngine.java:83-92 | reproduced, pearson_spread_engine.py:98-110 |
| 6 | Lagrange node test | not fixed, lagrangeinterpolation.hpp:116-121 | guarded, LagrangeInterpolation.java:185-202 | guarded, lagrange_interpolation.py:128-146 |
| 7 | Garch initialGuess2 leaves alpha unset | not fixed, garch.cpp:318-369 | alpha=0, Garch11.java:217-227 | alpha=0.0, garch.py:571 |
| 8 | LmFixedVolatilityModel scalar underflow | not fixed, lmfixedvolmodel.cpp:66 | no guard | guarded |
| 9 | FdCIR with ModifiedHundsdorfer unstable | not fixed; engine only gained a `non-striked payoff given` check | FdCIRVanillaEngine.java:131-132,168 casts first, no check: small gap | already checks, fd_cir_vanilla_engine.py:104-107,165-168 |
| 10 | MakeYoYInflationCapFloor::withFirstCapletExcluded has no body | not fixed, makeyoyinflationcapfloor.hpp:49 | body supplied, :105 | body supplied, :170 |
| 11 (not in the notes) | MakeSwaption fixing-date ctor left nominal_ uninitialised | FIXED, makeswaption.cpp ~47-48 (a6b169ebf) | already matches, MakeSwaption.java:97,115 | already matches, make_swaption.py:81 |

Item 1: the recorded decision A (wait for a release with the fix) is now triggered. Port upstream `testWedgeDrawIsAccepted`
(test-suite/zigguratgaussian.cpp). The Java generator class is concrete but not final (Xoshiro256StarStarUniformRng.java:58), so
the scripted generator can be a subclass. Python moves `v143/math/randomnumbers.json` -> `ziggurat_gaussian_rng`.

## 2. Harness

### Notes that are wrong
- **cluster_l10b is not a degenerate market.** Gsr sigma is 0.01 on a flat 3% curve. The ~1e-316 values are defect 11:
  `Gaussian1dSmileSection::optionPrice` calls `MakeSwaption(swapIndex_, fixingDate_, strike)` with garbage nominal. Expected at
  v1.44.1: `opt_price_atm/call/put` and the two `vol_otm_*` keys become real with no probe repair. The consuming test
  (tests/termstructures/volatility/swaption/test_gaussian1d_swaption_volatility.py:116-121,216) reads only atm_rate and annuity.
- **creditriskplus.json is not consumed.** The test loads `cluster/w8b` (40 keys), which holds the same 13 cr_* keys with equal
  values. The real gap is **`cluster/w8b.json`: no producer in tree or history, read by 3 modules** (test_callable_bonds.py:58,
  test_cat_bonds.py:53, test_credit_risk_plus_and_sensitivity.py:36). Write a w8b probe; delete the duplicate.
- The 9-argument helper problem belongs to l8a, not l7d.

### Still broken
- `cluster_l7d`: two curve constructor calls (~172, ~232) pass 8 arguments that match no public ctor in v1.43 or v1.44.1.
  `l7d.json` holds `leg_size`, which no committed probe version emitted, so it came from uncommitted source. 4 consumers.
- `cluster_l8a`: `YearOnYearInflationSwapHelper` needs 9 arguments, probe passes 7. No reference exists. Repairing it exposes a port
  divergence: P termstructures/inflation/inflation_helpers.py:174-257 has no interpolation parameter, makes the nominal curve
  optional, and returns `yoy_rate(maturity - lag)` instead of building the swap.
- **Name mapping writes to the wrong file (must be fixed before regenerating).** Targets map `_` to `/`, so the probes behind
  `v143/legacy/lmm_swaption.json` and `v143/models/gsr_quotes.json` write `lmmswaption.json` and `gsr/quotes.json`. The consumed
  files (test_libor_forward_model.py:76, test_gsr_quotes.py:38) would silently stay at v1.43 values.
- Python references with no producer: w8b, w8b/creditriskplus, ws1, ws2_java, and the two names above.
- **Python references with no consumer (7 of 229):** ws1, ws2, ws2_java, ws3fd1, w8b/creditriskplus, v143/experimental/creditlm,
  v143/experimental/volatility. The ws* ones are not in the notes.

### Guards
| | Python | Java |
|---|---|---|
| Missing-binary report | yes (build -k) | no, a compile failure aborts the build |
| Orphan-binary refusal | yes | no, globs `cpp/build/probes/*_probe` |
| Probe registration check | yes | automatic (GLOB_RECURSE) |
| N-run determinism script | yes, `check_probe_determinism.sh`, manual | no; `verify-harness.sh` regenerates once and diffs |
| Reference/producer cross-check | no | no (today 0 mismatches: 212 probes, 210 references) |
| Run in CI | no | no |

pquantlib has only `release.yml`. It builds and publishes on a `v*` tag **without running any test**, and there is no push or
PR workflow. The relayed goal is to publish only when everything is green, so this gate is missing.
Stray tracked file: jquantlib `migration-harness/cpp/references/experimental/inflation/k_interpolated_yoy_optionlet_vol_surface.json`.

### v1.44.1 API breaks in probes (from reading, not compiling)
- Python `cluster_w7d/probe.cpp:166-167`: `ZeroCouponInflationSwapHelper` overload taking a nominal curve is removed.
- Python `v143_ts_traits/probe.cpp:161,163` with :213 and :218: `transformDirect/transformInverse` removed from ZeroYield and
  ForwardRate (kept on Discount, SimpleZeroYield, SpreadTraits).
- l7d and l8a as above. Java: none found.
- Deprecation warnings only: ext::optional/nullopt/any, Make* ctors taking rate, strike or spread, Italy::Exchange, CPI::AsIndex.

### Pins to move
jquantlib: migration-harness/setup.sh, ReferenceReaderTest.java:13,22, OvernightCouponV143Test.java:719, jquantlib/pom.xml:22.
pquantlib: pyproject.toml:3, text in build-cpp.sh. Both: submodule 6b57206e.

## 3. Section D divergences

### Causes now identified
- **Flat moving-reference strip (recorded "cause unidentified").** Found. C++ measures caplet expiry from the volatility
  structure: `Date today = vol_->referenceDate()` and `vol_->blackVariance(fixingDate, strike)` (blackcapfloorengine.cpp ~84-100),
  where the quote ctor builds `ConstantOptionletVolatility(0, NullCalendar(), ...)`, so today is the evaluation date. Python uses
  the **discount curve's** reference date (P pricingengines/capfloor/black_capfloor_engine.py:119,144). With a T+2 curve that is
  2 days short. Predicting 0.18*sqrt((T+2/365)/T) reproduces the first-strike C++ vol on all 19 rows to 6.7e-7, against a gap of
  2.0e-3. Java is right (BlackCapFloorEngine.java:78,93,171). The fix changes any cap/floor priced off a spot-dated curve.
- **bachelier_black_formula_implied_vol returns 0.** `math.isclose(..., abs_tol=QL_EPSILON)` at P pricingengines/black_formula.py:
  512-514 (also :509) where C++ uses close_enough, whose tolerance near zero is (42 eps)^2. v1.44.1 compares price to intrinsic
  (blackformula.cpp:913-920). Java uses Closeness.isCloseEnough on the time value (BlackFormula.java:924-927): needs the new form.

### Wrong notes
- `InverseCumulativeNormal` "omits the Halley refinement": C++ compiles it out; the `#define` is commented
  (normaldistribution.hpp:127 at v1.43, :148 at v1.44.1). The port matches. Drop the item.
- Java hang "unbounded holiday-skip loop in Calendar.advance": Calendar.java:481-505 is the same loop as calendar.cpp, and
  Date.inc()/dec() range-check (Date.java:888-904,1186), as C++ does. The loop is bounded. The hang's cause is therefore open.
- `LevenbergMarquardt` is understated. It is a scipy delegation with three strict xfails (test_levenberg_marquardt_cpp_parity.py:
  150,166,182): iterates and counts differ, the published function value is r.r instead of sqrt(mean(r^2)), and the status mapping
  is wrong. The last two are described there as independent of the lmdif port.

### Still true
Python: optionlet_stripper_2 uses brentq (upstream rewrote this file, so re-port); YieldTermStructure has no settlement_days and
check_time_range (term_structure.py:164-171) omits close_enough; XABR isAtmCalibrated branch; MC double-barrier seed 0 -> 1
(mc_double_barrier_engine.py:250-253); PiecewiseYieldCurve ignores later quote changes; ZeroInflationIndex.fixing never looks at
availability_lag or needsForecast (P indexes/inflation/inflation_index.py:301-329 against inflationindex.cpp needsForecast);
sabr_formula.py:70-76 f-strings; three FD ExtOU engines and two solvers raise NotImplementedError; process_helper placement;
OvernightIndexedCoupon modifiers absent.
Java: ConstNotionalCrossCurrencySwapRateHelper still v1.42.1 (upstream rewrote the file again, 176/164 lines);
GeneralizedHullWhite.java:511-524 snapshots; XABR traits factories allowlisted; InterpolatedDiscountCurve.java:311-312.

### Not recorded anywhere in D
- **Java ConjugateGradient.minimize never calls its line search** (J math/optimization/ConjugateGradient.java:102-127).
  `succeed_` starts true (LineSearch.java:43) and nothing in the loop changes it, so from reading, any call loops forever. It never
  tests EndCriteria and returns None. C++: linesearchbasedmethod.cpp:43-110. Consequences: NonLinearLeastSquare defaults to it,
  Garch11 bypasses the refinement C++ runs (Garch11.java:373-416), and PseudoSqrt Hypersphere/LowerDiagonal throw (:577-594)
  with a comment that blames ill-conditioned matrices. Python's ConjugateGradient is ported.
- **Java LPP3 is not ported**: HestonExpansionEngine.java:126-129 throws. The LPP3 band question is Python-only.
- **Java LmFixedVolatilityModel**: C++ searches `[begin, end-1)`, so t == last start time gives index size-2. Java searches the whole
  array and gets size-1, in both overloads.
- **Method-level stubs behind present classes.** The coverage gates compare class names, so "100%" does not see these.
  Java, whose stated blocker now exists: Swaption Normal implied vol (:408-417; BachelierSwaptionEngine exists), AssetSwap with
  deal maturity before schedule end (:179; Schedule.until exists at :587), AnalyticHestonEngine expSinh (:1288; ExpSinhIntegral
  exists), quanto in FdHeston and FdCIR makers (FdmQuantoHelper exists), FdmBatesOp with boundaries (:307; FdmDirichletBoundary
  exists), CPICouponPricer optionlets (:176; CPIVolatilitySurface exists).
  Java, other: Gaussian1d swaption, nonstandard and float-float Probabilities modes; HestonProcess.pdf; IrregularSwaption implied
  vol; CPISwap fixedRate 0; HazardRate/DefaultDensity numerical survival; FdBlackScholes localVol with quanto.
  Java LGMPrice is not a gap: C++ only declares it (haganirregularswaptionengine.hpp:89).
  Python: CDO (P experimental/credit/cdo.py, C++ class cdo.hpp:98), CmsMarket.reprice (:207; cms_coupon_pricer.py exists),
  MarkovFunctional caplet calibration and Kahale/SABR pretreatment (:391-409), LSM Hyperbolic/Legendre/Chebyshev (:289),
  FloatFloatSwap caps/floors (:238-251), CPISwap leg building (:102), TwoFactorModel.tree, MakeOIS modifiers (:379-405),
  in-arrears convexity and Hull-White overnight convexity (two skipped tests, test_legs.py:1115,1128).
- Not green in the plain sense: 3 strict xfails and 2 skips in Python; 1 ignored Java regression test
  (AndreasenHugeVolatilityInterplTest.java:1036); slow tests off by default (6 Python marks, 6 Java files).

## 4. Section E
- E1 true: creditlm (154 keys) and volatility (179) have no consumer; creditts has 66 of 259 keys named in its two tests.
  The "KNOWN GAP" notes it mentions were not found in tests, sources or probes.
- E2 true: all five modules load no reference (53 tests).
- E3 **stale**: test_pe_hestonbates_v143.py:610 and :694 sweep integration order for Bates and piecewise-time-dependent Heston.
- E4 true: test_bates_engine.py is LOOSE on `cluster/l6b.json`, last changed 2026-05-28.
- E5 true by reading: analytic_heston_engine.py:833-854 calls math.exp/cmath.exp unguarded.

## 5. FMA
- Flags: both oracles use /usr/bin/c++, Release `-O3 -DNDEBUG`, no -ffp-contract anywhere; v1.44.1 sets none either.
- Sites that mimic the compiler: Python 15 in 4 files, Java 1 (HaltonRsg.java:114). The other 47 Java Math.fma calls are part of the
  CORE-MATH kernels and must stay. "Both ports ~15" is wrong.
- The one red test, `ju_call_one_day`, relative error in memory:

| variant | npv | delta | gamma |
|---|---|---|---|
| port as is | 3.00e-13 | 2.67e-12 | 4.63e-11 |
| M_SQRT_2 literal | 1.77e-13 | 1.56e-12 | 2.67e-11 |
| fdlibm erf only | 3.00e-13 | 2.67e-12 | 4.63e-11 |
| both, with or without fma inside erf | 1.77e-13 | 1.56e-12 | 2.67e-11 |
| both plus density literals | 1.77e-13 | 1.56e-12 | 2.67e-11 |

  So the test docstring (:63-96), which blames math.erf, is **wrong for this case**. A1 is partly right: the constant matters, and
  fixing it alone moves bs_call_otm npv from 7.63e-13 to 1.42e-12; adding the fdlibm erf brings it back to 7.63e-13. A residual
  outside TIGHT remains. Contraction in the engine formulas is the recorded explanation; I did not test it.
  v1.44.1 rewrites the Ju formulas and the Barone-Adesi seed, so re-measure after porting before ruling on this test.
- For `-ffp-contract=off`: JVM and CPython never contract; baseline x86-64 has no FMA; references are regenerated anyway; the 16
  mimic sites could go. Against: the oracle stops matching the default arm64 build; the flag must reach library and probes in
  both harnesses; mimic sites must go in the same change; it may not turn the red test green.
- Suggested order: regenerate v1.43 with the flag first, so FMA effects are separable from v1.44.1 effects.

## 6. LPP3
hestonexpansionengine.{cpp,hpp} are identical in v1.43 and v1.44.1, so upstream does not settle the 5e-4 band. It lives only in the
Python test (test_heston_expansion_engine.py:145-148), not in the engine as A2 says. Decision still the user's.

## 7. Upstream churn behind the recorded items
52 individual files checked: 28 unchanged, 24 changed. Read and refactor-only: hundsdorferscheme.cpp, blackcapfloorengine.cpp,
bacheliercapfloorengine.cpp, overnightindexedcoupon.cpp.
Also seen, owned by other slices: ErrorFunction::tiny is now 1e-300 (Java ErrorFunction.java:127 still QL_EPSILON, so erf(|x|>=6)
is not exactly 1); optionlet strippers 1 and 2 gained overnight legs and paymentLag; Ju and Barone-Adesi early-exercise and
zero-variance branches; Bachelier and Black edge cases.

## 8. Not checked
- No compile of any probe against v1.44.1, no regeneration, no test run. Predicted breaks and value changes are inferences.
- Dependabot count (needs network). carve-outs.md: only confirmed that it is partly obsolete (:236 says LazyObject is replaced,
  while P patterns/lazy_object.py exists); its other claims were not re-verified.
- Real cause of the Java hang; Java slow tests; the Java ConjugateGradient loop was read, not executed.
- The stub list comes from message greps plus reading each hit; silent omissions with no message would be missed.
- C5 commit-ordering nit.
