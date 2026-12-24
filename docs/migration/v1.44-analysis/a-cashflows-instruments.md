# Slice a-cashflows-instruments: C++ v1.43 -> v1.44.1, effect on the Java and Python ports

Read-only analysis. Judged from the actual diffs (`git diff v1.43 v1.44.1`) and the actual port sources. Nothing was built or run.

- C++ v1.43 = 6b57206e0 (this is also the pin of `migration-harness/cpp/quantlib` in both repos); v1.44.1 = 3d3fd3bab.
- J = `/Users/josemoya/Projects/IdeaProjects/jquantlib/jquantlib/src/main/java/org/jquantlib`, JT = `.../jquantlib/src/test/java/org/jquantlib/testsuite`
- P = `/Users/josemoya/Projects/PycharmProjects/pquantlib/pquantlib/src/pquantlib`, PT = `.../pquantlib/tests`, PR = `/Users/josemoya/Projects/PycharmProjects/pquantlib/migration-harness/references`
- JR = `/Users/josemoya/Projects/IdeaProjects/jquantlib/migration-harness/references`
- C++ lines are at v1.44.1. "Harness" expected values are inferences from the diff: only a probe re-run settles them.

Counts: 114 changed ql files (94 in subdirectories + 20 top-level) + 15 test-suite files = 129. 37 ql files carry something that matters; 77 are refactor-only (std::optional / std::any instead of ext::, `explicit`, const-ref handles, deprecation attributes, includes, docs).

## A. Behaviour changes: numbers move

### A1. Composite compoundings are positional; stepwise yield maths (PR #2667, gh-2172) - LARGE, HIGH RISK
C++ `ql/cashflows/cashflows.cpp:595` stepwiseYields, `:611` choose, `:637` cashFlowResults, `:715` simpleDuration, `:736` modifiedDuration, `:861` npv(yield), `:926` bps(yield), `:1052` convexity.
- SimpleThenCompounded = first interval Simple, all later intervals Compounded. CompoundedThenSimple = Simple for flows whose date equals `leg.back()->date()`, Compounded otherwise. (v1.43: chosen by comparing the time with 1/f.)
- Durations and convexity now differentiate the product of per-interval discount factors. v1.43 used `y.discountFactor(cumulative t)`. Compounded/Continuous agree up to rounding; **Simple changes materially**; both composites change.
- `bps(leg, yield)` is now a stepwise sum over coupons. v1.43 built a FlatForward and divided by discount(npvDate). Values move for Simple and for non-additive day counters (ActAct ISMA).
- Upstream quirk: the new bps(yield) has **no tradingExCoupon check**, although npv(yield) has. Replicate, do not "fix".
- IrrFinder::derivative goes through modifiedDuration (`:812-814`), so NewtonSafe roots can move in the last digits.
- Java: `J/cashflow/CashFlows.java` npv :289, modifiedDuration :362, duration :422, convexity :444/:481 use cumulative time; composite handling absent. `J/pricingengines/bond/BondFunctions.java:287` bps goes to the legacy FlatForward bps (`CashFlows.java:918`); same legacy method is used by `BlackSwaptionEngine.java:293` and `BlackStyleSwaptionEngine.java:238`. Legacy instance overloads (npv :839, duration :1062, convexity :1092) are a second implementation to align. Static npv also ignores ex-coupon flows (pre-existing gap).
- Python: `P/cashflows/cash_flows.py` _simple_duration_impl :108, _modified_duration_impl :137, npv_yield :371, convexity :480, bps_yield :1028 (FlatForward).
- References: `PR/v143/cf/irr.json` (par_10y_annual_simple, par_10y_simple_then_comp, par_10y_comp_then_simple), `PR/v143/pe/bondswap.json` (one case has yield_compounding 0 = Simple). Java has no reference JSON for this; expectations live in `JT/instruments/BondAdditionalTest.java`.
- New C++ tests to port: `test-suite/bonds.cpp:1952, :1980, :2104, :2149`.

### A2. InterestRate rejects composite compoundings; new derivative methods (PR #2667)
C++ `ql/interestrate.cpp:55-56` (compoundFactor), `:158, :170` (impliedRate) QL_FAIL; construction is still allowed. New `discountFactorFirstDerivative` :63 and `discountFactorSecondDerivative` :83. impliedRate with compound == 1.0 still returns rate 0 without failing.
- Java: `J/termstructures/InterestRate.java:155, :219` still compute; no derivative methods. `J/termstructures/Compounding.java:66` **has no CompoundedThenSimple member at all**.
- Python: `P/interest_rate.py:129, :133, :196, :201` still compute; no derivative methods. `P/time/compounding.py:10-11, :28-29` documents the old "up to 1/f" meaning.
- Tests: `JT/InterestRatesTest.java` has 15 lines with SimpleThenCompounded (upstream removed those rows and added "not supported" checks). Python has no such rows.

### A3. basisPointValue gamma no longer divided by 100 (PR #2769)
C++ `cashflows.cpp:1114` `gamma = convexity*npv`. Test values: `test-suite/bonds.cpp:1806-1808` -795.459834 -> -795.098043, -793.149033 -> -792.789400.
- Java: `J/pricingengines/bond/BondFunctions.java:397-421` has its own copy with `(conv / 100.0)`, and a private copy sits in `CashFlows.java:1380`. Both change. Test `JT/instruments/BondAdditionalTest.java:936`.
- Python: `P/cashflows/cash_flows.py:1087`. References `PR/v143/pe/bondswap.json` basis_point_value_* in every case.

### A4. MakeOIS / MakeVanillaSwap: spot date counted from the actual evaluation date (PR #2653, issue #753)
C++ `ql/instruments/makeois.cpp:78-84`, `makevanillaswap.cpp:74-89`. No pre-adjustment of the evaluation date; advance on `settlementCalendar_` (new `withSettlementCalendar`), else overnight/float calendar. In MakeVanillaSwap only the explicit-settlementDays branch changes; the index valueDate branch does not.
- Java: `J/instruments/MakeOIS.java:283-285` and `MakeVanillaSwap.java:228` pre-adjust. No withSettlementCalendar.
- Python: `P/instruments/make_ois.py:330`, `make_vanilla_swap.py:378` pre-adjust. No with_settlement_calendar.
- Only non-business evaluation dates move. `JT/instruments/OvernightIndexedSwapTest.java` testMakeOISDefaultSettlementDays: EONIA from Sat 10 May 2025 goes 14 May -> 13 May 2025 (C++ `overnightindexedswap.cpp:1033`; CORRA 13 -> 12 May). Python makeswaps probe evaluates on a Monday, so its dates should not move.
- Knock-on: OISRateHelper builds through MakeOIS (Java `OISRateHelper.java:261`), so helper dates on weekends move too.

### A5. OIS: paymentAdjustment now reaches the fixed leg and paymentConvention() (PR #2649)
C++ `overnightindexedswap.cpp:155` passes paymentAdjustment (v1.43: nullopt, i.e. the overnight schedule's convention).
- Java: `J/instruments/OvernightIndexedSwap.java` fixed leg already uses paymentAdjustment_ (matches v1.44.1 by accident). **But the same builder call sets neither paymentLag nor paymentCalendar**, so the fixed leg of a lagged OIS pays on the accrual end. C++ has passed both in v1.43 and v1.44.1. Open defect; it affects every OISRateHelper with a payment lag. Existing tests with lag 2 did not expose it.
- Python: `P/instruments/overnight_indexed_swap.py` deliberately passes payment_convention=None with a comment quoting v1.43; must become payment_adjustment. Lag and calendar are already passed.
- References: `PR/v143/inst/makeswaps.json`: `payment_convention` is 1 or 2 today in every ois_* case and becomes 0 (Following default) or 2 (Preceding) in ois_payment_adjustment. Pay dates move only where lag and convention interact.

### A6. MakeMultipleResetsSwap: end date no longer adjusted (PR #2833)
C++ `makemultipleresetsswap.cpp:62` `startDate + tenor_`.
- Java `J/instruments/MakeMultipleResetsSwap.java` value(): `cal.advance(startDate, tenor_, bdc)`. Python `P/instruments/make_multiple_resets_swap.py` build(): `cal.advance_period(...)`. Both needed.
- The Python reference pins the old bug: `PR/v143/inst/makeswaps.json` `mrs_raises_adjusted_end_stub = {"raises": true}`, test `PT/instruments/test_v143_make_swaps.py:779-788`, and `PT/termstructures/yield_/test_multiple_resets_swap_rate_helper.py:296` (test_odd_reset_count_is_rejected). Under v1.44.1 the case should build. `PR/v143/ts/ratehelpers.json` mrs_* cases may move on interior dates.

### A7. Callable bond effective duration/convexity use the dirty price (PR #2671)
C++ `callablebond.cpp:362-369, :397-404`.
- Java `J/experimental/callablebonds/CallableBond.java:222-225, :237-240` and Python `P/instruments/callable_bond.py:327-329, :347-349` divide by the clean price. Both needed.
- No Java test covers these methods. Python `PR/cluster/w8b.json` tree_effective_duration has evaluation date = issue date, accrued 0, so it should not move and cannot verify the fix. **w8b.json has no probe source in the harness** (`generate-references.sh:29` says so).

### A8. Discretized callable bond: coupon lost when a callability falls on a coupon date (PR #2748)
C++ `discretizedcallablefixedratebond.cpp:100-107`: after the snapping loop, add `couponAmounts[j]` to the adjusted price when the callability is on coupon date j and coupon j is "pre".
- Java `J/experimental/callablebonds/DiscretizedCallableFixedRateBond.java:59-101` and Python `P/methods/lattices/discretized_callable_fixed_rate_bond.py` ctor lack the loop. Both needed.
- Triggers only if one callability was snapped to a coupon date and another lies exactly on it, so existing references probably do not move.

### A9. OvernightIndexFuture: accrual of today's fixing stops at maturity (PR #2726)
C++ `overnightindexfuture.cpp:110` `min(tomorrow, maturityDate_)`.
- Java `J/instruments/OvernightIndexFuture.java` compoundedRate() and Python `P/instruments/overnight_index_future.py` compounded_rate() use uncapped `tomorrow`. Both needed. Python reference maturity is 19 Jun 2024 (a SOFR holiday) but its evaluation dates are not the day before, so no move expected.

### A10. Zero-BPS guards on fair rate and fair spread (PR #2690, #2692, #2678)
C++ `fixedvsfloatingswap.cpp:201, :206`; `cpiswap.cpp:197, :202`; `yearonyearinflationswap.cpp:188, :193`; `floatfloatswap.cpp:560, :566`.
| Class | Java | Python |
|---|---|---|
| FixedVsFloatingSwap | needed (`FixedVsFloatingSwap.java` fetchResults; class has no subclass) | needed (`fixed_vs_floating_swap.py` fetch_results). In Python the division raises ZeroDivisionError, so even npv() fails |
| VanillaSwap | needed (`VanillaSwap.java:369, :375`, extends Swap directly) | inherits |
| MultipleResetsSwap | needed (`MultipleResetsSwap.java:307, :312`) | inherits |
| OvernightIndexedSwap | guard already present in fetchResults | inherits |
| CPISwap | needed (`CPISwap.java:269, :280`) | already-matches (`cpi_swap.py` fair_rate/fair_spread) |
| YoY swap | needed (`YearOnYearInflationSwap.java:323, :335`) | already-matches |
| FloatFloatSwap | needed (`FloatFloatSwap.java:665, :671`) | class has no fair_spread1/2 accessors at all; add with the guard |

Related Java open defect: `VanillaSwap.java:184, :190`, `MultipleResetsSwap.java:224, :230` and `OvernightIndexedSwap.fairRate()` test only `!isNaN`, but setupExpired stores `Constants.NULL_REAL` = Double.MAX_VALUE. An expired swap returns 1.797e308 instead of "result not available". The new C++ test testExpiredSwapFairRateAndSpread (`swap.cpp:703`) covers this.

### A11. Const-notional cross-currency swaps (PR #2723)
C++ `constnotionalcrosscurrencybasisswap.cpp:42-45, :125-136`; `constnotionalcrosscurrencyfixedvsfloatingswap.cpp:40, :99-107`. Notional exchanges no longer carry the coupon payment lag (basis swap: opt in with paymentLagOnNotionalExchanges; fixed-vs-floating: no option). New useIndexedCoupons and stub selections. The base class work (addNotionalExchangesToLeg argument order, stable sort, `crosscurrencyswap.cpp:116-145`) is in another slice.
- Java `ConstNotionalCrossCurrencyBasisSwap.java:238-240`, `...FixedVsFloatingSwap.java:205-207`, `ConstNotionalCrossCurrencySwap.java:250-259`: always lag, no sort. Python `const_notional_cross_currency_basis_swap.py:274-288`, `..._fixed_vs_floating_swap.py:178-192`: same. Both needed.
- References: `JR/instruments/v143_xccy_swaps.json` and `PR/v143/xccy/swaps.json`: the overnight basis case uses lag 2 on both legs, so its exchange dates, NPV and fair spreads move.

### A12. NonstandardSwap: payment lag/calendar and overnight legs (part of PR #2655 plus commits dfb8e8baa, 8c99e350f)
C++ `nonstandardswap.cpp:56-69` conversion ctor, `:84-85, :118-119` args, `:176-211` legs, `:336-339` FloatingRateCoupon.
- Java `J/instruments/NonstandardSwap.java`: no lag/calendar, IborLeg only, setupArguments tests `instanceof IborCoupon`, conversion from VanillaSwap only (an OIS is not a VanillaSwap in Java). Needed.
- Python `P/instruments/nonstandard_swap.py`: no conversion ctor, no lag/calendar, no overnight leg, capital exchanges rejected ("carved out"), and the default payment convention is taken from the **fixed** schedule where C++ uses the floating schedule (pre-existing defect). Needed, larger.
- Prerequisite for the GSR overnight work in the models/engines slice.

## B. New API and classes

### B1. StubIborCoupon, StubIndexSelection, WeightedIndex, IborLeg::withStubIndexSelection (PR #2730)
C++ `stubiborcoupon.{hpp,cpp}` (new, 466 lines), `iborcoupon.cpp:279-316`, `iborcoupon.hpp:61` (hasFixed virtual), `:169`. Both ports lack all of it.
- Rules: indexed coupons required; no caps/floors, no in-arrears; schedule must have regularity info; candidate indices share fixing days, calendar, day counter and currency; duplicate maturities rejected; closest index (tie goes to the shorter) or interpolation by calendar days; WeightedIndex has no own fixings and clone throws.
- Java prerequisites: IborLeg has no withIndexedCoupons/withAtParCoupons (only the global IborCoupon.Settings). IborCoupon.hasFixed (:115) is already overridable. Bkbm index exists.
- Python prerequisites: IborCoupon has no has_fixed method; IborLeg.with_indexed_coupons exists; Bkbm and New Zealand calendar exist.
- 5 new tests: `test-suite/cashflows.cpp:624, :718, :765, :829, :874`.

### B2. OIS rounding precision (PR #2666)
C++ `overnightindexedswap.cpp:177-181` (range 0..16), `makeois.cpp:155, :182, :401`. Test `overnightindexedswap.cpp:1173`.
- Java: OvernightLeg.withRoundingPrecision exists (`OvernightLeg.java:180`) and the coupon rounds (`OvernightIndexedCoupon.java:393`); swap and MakeOIS do not expose it. Small.
- Python: a grep for rounding_precision under P/cashflows is empty: coupon, leg, swap and builder all lack it. `overnight_indexed_swap.py` also cannot carry averaging, lookback, lockout or observation shift, and MakeOIS rejects them (v1.43 gap; must be closed first).

### B3. Builder setters; old constructors deprecated (PR #2763)
withFixedRate/withForwardStart on MakeVanillaSwap (`:226, :231`) and MakeOIS (`:212, :217`); withStrike/withForwardStart on MakeCapFloor (`:111, :116`, also sets firstCapletExcluded); withIborSpread/withForwardStart on MakeCms (`:171, :176`). Neither port has them on these four builders. Additive; keep the old constructors.

### B4. MakeSwaption nominal default in the fixing-date ctor (PR #2790)
C++ `makeswaption.cpp:48`. Java already 1.0 (`MakeSwaption.java:115`). Python already 1.0 (`make_swaption.py:81`, from_fixing_date uses the same __init__). No work.

### B5. FixedVsFloatingSwap::paymentLag()/paymentCalendar()
C++ `fixedvsfloatingswap.hpp`, `.cpp:51`. Python stores both (`_payment_lag`, `_payment_calendar`) without accessors. Java base class stores neither. Needed for A12.

## C. Settings, observers, parser

- **SavedSettings (PR #2644)**, C++ `settings.cpp:65, :72`: saves the raw date, so an unset date is restored as unset. Python `P/patterns/observable_settings.py:135-186` deliberately anchors to today; `PT/patterns/test_saved_settings.py` test_unset_evaluation_date_comes_back_anchored and the reference flag `unset_entry_restores_to_today` (`PR/v143/root/tail.json`) invert. Java `J/SavedSettings.java` is an **empty class** (body commented out): implement (AutoCloseable) or drop.
- `QL_REQUIRE_EXPLICIT_EVALUATION_DATE`: C++ compile option. Not applicable; an opt-in flag is optional.
- **Observable duplicate registration (PR #2765)**, C++ `observable.cpp:153-158`. Python already matches (WeakSet, `observer.py:27-30`). Java does not: `J/util/DefaultObservable.java:93` appends to an ArrayList, so a double registration notifies twice (already different from v1.43 default builds). Test testDuplicateRegistration (`test-suite/observable.cpp:190`). Medium risk: hot path, identity vs equals, weak references.
- **PeriodParser hardening (fd8139934, new in v1.44.1)**, C++ `dataparsers.cpp:42, :50`: max 50 characters, "no units found". Neither port can loop. Python `P/time/period_parser.py:55-74` lacks only the length limit. Java `J/time/PeriodParser.java:41-56` lacks both length checks and cannot parse composites such as 1Y6M (NumberFormatException), a pre-existing gap with no test.
- version.hpp 1.44.1 / 0x014401f0. Pins to change: Java `pom.xml:42`, `jquantlib/pom.xml:22` still say 1.42.1.1, `migration-harness/setup.sh:9-18` v1.43; Python `pyproject.toml:3` 1.42.1; both submodule pins.

## D. Pre-existing gaps found on the way (not caused by v1.44)
1. Java OIS fixed leg ignores paymentLag and paymentCalendar (A5).
2. Java fairRate()/fairSpread() on expired swaps return Double.MAX_VALUE (A10).
3. Java and Python MakeOIS lack the Corra -> 1 day default (`MakeOIS.java:275-279`; `make_ois.py:69`). The Python docstring (:17) and the Java test comment (OvernightIndexedSwapTest, about :1306) say Corra is not ported; `J/indexes/ibor/Corra.java` and `P/indexes/ibor/corra.py` exist. Stale notes.
4. Java MakeOIS: one end-of-month/rule/frequency for both legs, schedules built with the payment adjustment, no engine attached when no discount curve is given.
5. Python OvernightIndexedSwap cannot carry averaging/lookback/lockout/shift (B2).
6. Python NonstandardSwap default payment convention and carved-out capital exchanges (A12).
7. Python FloatFloatSwap has no fair spread accessors (A10).
8. Java CashFlows static npv ignores ex-coupon flows.

## E. Test-only upstream additions touching other slices
cms.cpp testCmsMarketCalibration and testSabrCubeRecalibrationInitializesLazily (#2828); digitaloption.cpp testCashAtHitOrNothingAmericanLowVolatility (#2815, engine change in pricingengines); period.cpp testNegativePeriodComparison (#2830, ql/time); sofrfutures.cpp testOvernightIndexFutureRateHelperNotification and testHelperFuture (#2824); multipleresetsswap.cpp testRateHelperSwap, testRateHelperLastRelevantDate (termstructures).

## F. Suggested order
1. A2 + A1 + A3 together (one probe run, shared references). 2. A5, A4, B2, B3, B5 (swap builders), including D1-D5. 3. A10 with D2. 4. A12. 5. B1, then A11 (needs B1 and the cross-currency base). 6. A6-A9, C independently.

## G. Not checked
- No test, probe or build was run; every "moves / does not move" is inferred from source.
- Reference JSONs were searched by name and by a few keys, not case by case. Cash-settled swaption and CMS references were not checked for the bps(yield) change.
- Java legacy CashFlows overloads: callers outside BondFunctions and the two swaption engines were not traced.
- Java MultipleResetsSwapTest and both helper test sets: evaluation dates were not checked against holidays for A4/A6.
- Period::operator< (#2830), GSR, rate helpers and the cross-currency base class belong to other slices.
