# Slice b-curves-fx: C++ v1.43 -> v1.44.1 port inventory

Method: every claim below comes from the C++ diff (`git diff v1.43 v1.44.1`) and from reading the port source on
`migration/v1.43` in each repo. Nothing was built or run. Expected reference moves are inferences from code, not observed.

Path roots
- J  = /Users/josemoya/Projects/IdeaProjects/jquantlib/jquantlib/src/main/java/org/jquantlib
- JT = /Users/josemoya/Projects/IdeaProjects/jquantlib/jquantlib/src/test/java/org/jquantlib/testsuite
- JR = /Users/josemoya/Projects/IdeaProjects/jquantlib/migration-harness/references
- P  = /Users/josemoya/Projects/PycharmProjects/pquantlib/pquantlib/src/pquantlib
- PT = /Users/josemoya/Projects/PycharmProjects/pquantlib/pquantlib/tests
- PR = /Users/josemoya/Projects/PycharmProjects/pquantlib/migration-harness/references

Counts: 62 ql files (termstructures/volatility excluded; the two constnotional xccy engine files included) + 17 test files = 79.
Refactor-only: 26.

## 0. Backlog question: ConstNotionalCrossCurrencySwapRateHelper
The note (docs/migration/v1.43-pending.md:135) is CORRECT for Java. It is INCOMPLETE: the Python port has the same gap,
plus a second v1.43 gap (no quote-currency payment frequency). See items 3 and 4.
Do not port the v1.43 version first: v1.44.1 rewrote the same function again. Port v1.44.1 directly.

## A. Cross-currency

### 1. CrossCurrencySwap base; principal no longer lagged  [behaviour + api]  #2642, #2723
C++ ql/instruments/crosscurrencyswap.cpp:116-147; constnotionalcrosscurrencybasisswap.cpp:125-137;
constnotionalcrosscurrencyfixedvsfloatingswap.cpp:99-107.
- New base class CrossCurrencySwap (file renamed from constnotionalcrosscurrencyswap.cpp). ConstNotionalCrossCurrencySwap is a
  thin subclass.
- addNotionalExchangesToLeg(leg, cal, earliest, maturity, bdc, nominal, paymentLag=0): args reordered, lag defaults to 0,
  leg stable-sorted by date afterwards.
- Basis swap: new useIndexedCoupons, paymentLagOnNotionalExchanges=false, pay/recStubIndexSelection.
- Fixed-vs-float: new useIndexedCoupons, floatStubIndexSelection. Its notionals are never lagged now.
Java today: J/instruments/ConstNotionalCrossCurrencySwap.java:71 extends Swap; :250-259 always lags, never sorts.
  Callers pass the lag: ConstNotionalCrossCurrencyBasisSwap.java:238-241, ConstNotionalCrossCurrencyFixedVsFloatingSwap.java:205-208.
Python today: P/instruments/const_notional_cross_currency_swap.py:281-304 same; callers
  const_notional_cross_currency_basis_swap.py:274-288, const_notional_cross_currency_fixed_vs_floating_swap.py:178-195.
References: JR/instruments/v143_xccy_swaps.json and PR/v143/xccy/swaps.json (both probes have an overnight basis case with lag 2/2).
Tests: JT/instruments/ConstNotionalCrossCurrencySwapTest.java, PT/instruments/test_const_notional_cross_currency_swap.py:276.

### 2. New: FX reset cash flows, MtMCrossCurrencyBasisSwap, discounting engine  [new-class]  #2642
C++ ql/experimental/fx/{fxresetcashflows,mtmcrosscurrencybasisswap,discountingmtmcrosscurrencybasisswapengine}.{hpp,cpp}
(252 + 282 + 220 cpp lines); tests test-suite/mtmcrosscurrencybasisswap.cpp, 15 cases, 1056 lines.
Classes: FxReset, FxResetConvention, FxResetPricer, DiscountingFxResetPricer, FxResetCoupon, FxResetNotionalExchange,
setFxResetPricer, MtMCrossCurrencyBasisSwap, DiscountingMtMCrossCurrencyBasisSwapEngine.
Java: absent (J/experimental/fx has only DeltaVolQuote.java). Python: absent (no P/experimental/fx directory).
Prerequisites present in both: ExchangeRateManager, Bkbm, Sofr, FedFunds, NewZealand, CashFlows.npvbps,
enforcesTodaysHistoricFixings. Missing in both: StubIndexSelection / StubIborCoupon (cashflows slice).
Item 5 depends on this.

### 3. ConstNotionalCrossCurrencySwapRateHelper: v1.43 + v1.44 rewrite  [behaviour + open-defect]  #2642, #2723, #2730
C++ ql/experimental/termstructures/crosscurrencyratehelpers.cpp:436-531.
v1.44.1: builds ConstNotionalCrossCurrencyFixedVsFloatingSwap + DiscountingConstNotionalCrossCurrencySwapEngine, quote = fairRate();
float leg on the HELPER calendar and convention (was index fixing calendar/convention); overnight index needs the new
floatPaymentFrequency; coupons lagged, principal not; new useIndexedCoupons, floatPaymentFrequency, floatStubIndexSelection, swap().
Java today: J/experimental/termstructures/ConstNotionalCrossCurrencySwapRateHelper.java is the v1.42.1 code (header :37). Legs by hand
  :115-142; float leg on index fixing calendar/convention :137-139; quote from SAMPLE_FIXED_RATE + (floatNpv-fixedNpv)/fixedBps
  :157-174; paymentLag ignored on the coupons (:123). No swap().
Python today: P/experimental/termstructures/cross_currency_rate_helpers.py:441-522, same v1.42.1 code.
Tests: JT/experimental/termstructures/CrossCurrencyRateHelpersTest.java:519 and :578 (5-day lag at :601);
  PT/experimental/termstructures/test_cross_currency_rate_helpers.py:109 (PR/cluster/w8d.json).

### 4. Basis helper base: coupon lag ignored, notionals lagged, wrong overnight leg  [open-defect, blocks 5]
Java J/experimental/termstructures/CrossCurrencyBasisSwapRateHelperBase.java:159-176 drops paymentLag from the coupons and uses IborLeg
  for an OvernightIndex. Its javadoc says IborLeg lacks withPaymentLag: STALE, J/cashflow/IborLeg.java:232 has it, and
  J/cashflow/OvernightLeg.java exists.
Python cross_currency_rate_helpers.py:106-134 drops the lag too (overnight leg is right); notionals lagged :255-264.
  Also LACKS v1.43's quoteCurrencyPaymentFrequency: ctors :281-296, :383-399; one frequency for both legs :313-320.
So with lag > 0 both ports lag principal and not coupons: the exact inverse of v1.44.1.
Java lacks three v1.43 C++ tests: AsymmetricFrequencies, TreatNoFrequencyAsUnset, QuoteFrequencyDefaultsToBase
  (the CrossCurrencyRateHelpersTest.java method list has 16 of 19).

### 5. Const-notional and MtM basis helpers  [behaviour + api]  #2642, #2723, #2730
C++ crosscurrencyratehelpers.cpp:162-186 (dates), :262-337 (const notional), :348-425 (MtM).
- Exchange dates = advance(earliest/maturity, paymentLagOnNotionalExchanges ? lag : 0).
- Const notional: swap() exposed; new useIndexedCoupons, paymentLagOnNotionalExchanges, base/quoteStubIndexSelection; frequencies optional.
- MtM: ResettingLegHelper / ResettingLegCalculator / npvbpsResettingLeg REMOVED. Quote is now
  swap_->fairFxBaseSpread()/fairFxQuoteSpread(). New fxResetFixingDays, fxResetFixingCalendar, swap().
Java: resetting formula CrossCurrencyBasisSwapRateHelperBase.java:229 ff; MtMCrossCurrencyBasisSwapRateHelper.java:125-153;
  ConstNotionalCrossCurrencyBasisSwapRateHelper.java:116-135; CrossCurrencySwapRateHelperBase.java:102-121.
Python: cross_currency_rate_helpers.py:172-211 (resetting), :255-264, :281-399.
References: JR/experimental/crosscurrency.json (case "resetting_paymentLag", lag 2, certain; others need a re-run to know);
  PR/cluster/w8d.json (no lag case; expect unchanged to tolerance, unverified).

### 6. IborIbor / OvernightIbor basis swap helpers  [behaviour + api]  #2674, #2696, #2735, #2730
C++ basisswapratehelpers.cpp:30-153 (IborIbor), :156-303 (OvernightIbor).
- Schedules generated Backward by default (was forwards) to the UNADJUSTED earliest + tenor (was calendar.advance): dates can move.
- maturityDate_ = max schedule end; latestRelevantDate_ also covers the last payment date (and last overnight fixing end).
- IborIbor: null checks, useIndexedCoupons, rule, paymentLag, stub selections (rejected on the bootstrapped leg).
- OvernightIbor: bootstrapBaseCurve, paymentLag, overnightPaymentFrequency, useIndexedCoupons, rule, averagingMethod,
  telescopicValueDates, basisOnIborLeg, iborStubIndexSelection; discount handle relinked in setTermStructure.
Java: IborIborBasisSwapRateHelper.java:132-157; OvernightIborBasisSwapRateHelper.java:150-177.
Python: basis_swap_rate_helpers.py:120-160, :162-184 (IborIbor); :219-306 (OvernightIbor).
Tests: JT/experimental/termstructures/IborIborBasisSwapRateHelperTest.java, JT/termstructures/yieldcurves/BasisSwapRateHelpersTest.java,
  PT/experimental/termstructures/test_basis_swap_rate_helpers.py (PR/cluster/w8d.json). C++ went from 4 to 24 cases.

### 7. Java OvernightIbor helper prices the overnight leg as an IborLeg  [open-defect]
J/experimental/termstructures/OvernightIborBasisSwapRateHelper.java:160, reason given at :60-65 ("does not yet have OvernightIndex or
OvernightLeg") is STALE. Wrong whenever compounding matters. Fix inside item 6. Python is right here (uses overnight_leg).

### 8. New OvernightOvernightBasisSwapRateHelper  [new-class]  #2700
C++ basisswapratehelpers.cpp:306-435; 6 C++ cases. Absent in both ports.
Python also needs averaging / telescopic support: P/cashflows/overnight_leg.py `overnight_leg` has neither argument.

### 9. New OvernightIndexedFundingRateHelper  [new-class]  #2746
C++ overnightindexedfundingratehelper.cpp:29-168; test file has 3 cases. Two ctors (relative, dated). Absent in both.
Needs OvernightLeg.withTelescopicValueDates: Java has it (OvernightLeg.java:139), Python does not.

## B. Rate helpers

### 10. Spot dates from the actual evaluation date  [behaviour]  #2653
C++ ratehelpers.cpp:232-233 (deposit), :396-397 (FRA), :677-678 (BMA). Pre-adjusting the evaluation date to a business day is gone.
Java: ALREADY MATCHES. DepositRateHelper.java:201-202, FraRateHelper.java:262-263, BMASwapRateHelper.java:99-100 never pre-adjusted
  (so Java was wrong against v1.43 on holidays, and is right now).
Python: NEEDED. deposit_rate_helper.py:97-100 (adjust then value_date), fra_rate_helper.py:133-136, bma_swap_rate_helper.py:189-199
  (joint calendar adjust). ois_rate_helper.py:101-102 has its own pre-adjust as well; C++ delegates to MakeOIS, whose rule changed in
  the same PR (instruments slice).
References: PR/v143/ts/ratehelpers.json, cases bma_5y_saturday/_sunday/_us_holiday/_uk_holiday, bma_us_cal_*/bma_uk_cal_*,
  bma_target_cal_5y_saturday (probe v143_ts_ratehelpers lines 290-306).
New C++ test testHelperDatesFromNonBusinessEvaluationDate (piecewiseyieldcurve.cpp:2422) to port to both.

### 11. MultipleResetsSwapRateHelper: maturity and last relevant date  [behaviour]  #2833
C++ multipleresetsswaphelper.cpp:71-85: maturityDate_ = swap maturity; latest = max(fixed pay, float pay, last fixing's index maturity).
Without it a curve can end a day short and the bootstrap throws (testRateHelperLastRelevantDate).
Java: MultipleResetsSwapRateHelper.java:170-179, max of the two payments only, maturity unset. swap() already exists (:203).
Python: multiple_resets_swap_rate_helper.py:149-161, same; swap() exists (:182).
Same PR, other slice: MakeMultipleResetsSwap no longer adjusts the end date (makemultipleresetsswap.cpp:58-62); still adjusted at
  MakeMultipleResetsSwap.java:108 and make_multiple_resets_swap.py:212.
References: PR/v143/ts/ratehelpers.json multiple-resets cases (the 2Y and 3Y tenors end on a weekend, probe :620).

### 12. OISRateHelper fixedDayCount  [api]  #2821
C++ oisratehelper.cpp:161-162, last ctor arg on both ctors.
Java: OISRateHelper.java:145-150, :201-206 no such arg; MakeOIS.withFixedLegDayCount exists (MakeOIS.java:205). Small.
Python: ois_rate_helper.py:28-43 no such arg; make_ois(fixed_leg_day_count=...) exists. See also 13.

### 13. Python OISRateHelper is a reduced port  [open-defect]
P/termstructures/yield_/ois_rate_helper.py:28-43: no dated ctor, payment frequency, payment calendar, overnight spread, averaging method,
rule, lookback/lockout/observation shift, or coupon pricer. Dates computed by hand (:99-140) instead of from the swap.

### 14. swap()/future() accessors and future-helper notifications  [api]  #2824, #2759
C++ ratehelpers.hpp:315 BMA swap(); overnightindexfutureratehelper.hpp:58 future(); overnightindexfutureratehelper.cpp:59 unregisterWith.
Java: no swap() in BMASwapRateHelper.java, no future() in OvernightIndexFutureRateHelper.java (private field at :62). NEEDED.
Python: both present (bma_swap_rate_helper.py:253, overnight_index_future_rate_helper.py:137). Matches; no handles, so no unregister.
Java unregister: comment in MultipleResetsSwapRateHelper.java:126-129 says clone() does not observe the handle; not verified for the future helper.

## C. Yield curves and bootstrap

### 15. Derived curves inherit the extrapolation flag  [behaviour]  #2715
C++ ql/termstructures/yield/derivedtermstructure.hpp:58-117. Newly propagated for piecewise zero-spreaded, piecewise forward-spreaded
and spread-discount curves, at construction and on update.
Java: none propagate. InterpolatedPiecewiseZeroSpreadedTermStructure.java:98-124 and :179; InterpolatedPiecewiseForwardSpreadedTermStructure.java:102-122
  and :169; InterpolatedSpreadDiscountCurve.java:95-123 and :326.
Python: none propagate. piecewise_zero_spreaded_term_structure.py:66-92, piecewise_forward_spreaded_term_structure.py:62-88,
  interpolated_spread_discount_curve.py:68-107.
Tests that expect a throw past max date on an extrapolating base would flip. None found by grep; not proven.

### 16. Java Forward/ZeroSpreadedTermStructure never propagated it  [open-defect, since v1.42.1]
C++ v1.42.1 and v1.43 forwardspreadedtermstructure.hpp:77,109 and zerospreadedtermstructure.hpp:92,131 already did.
Java ForwardSpreadedTermStructure.java:73-80 and ZeroSpreadedTermStructure.java:28-39 do not, and have no update().
Python matches (forward_spreaded_term_structure.py:39,65; zero_spreaded_term_structure.py:42,67). Fix with 15, one shared base.

### 17. ImpliedTermStructure  [behaviour + api]  #2715
C++ impliedtermstructure.hpp:51-52, :70-77. calendar()/settlementDays() no longer forwarded from the original curve; new moving ctor
(handle, settlementDays, calendar).
Java: ImpliedTermStructure.java:108-115 forwards both; one ctor (:73).
Python: implied_term_structure.py:65-66 forwards calendar only; one ctor (:32).
Caching and extrapolation (v1.43) are in place in both.

### 18. GlobalBootstrap initial guess  [behaviour + api]  #2714
C++ globalbootstrap.hpp:119,128,137 (new initialGuessFn ctor arg), :404-434 (makeInitialGuess); bootstraptraits.hpp:84-97 (Discount:
flat -avgRate*t in log space), :184, :275, :365; inflationtraits.hpp:72, :151. Identity transforms removed from traits.
Java: J/termstructures/yieldcurves/GlobalBootstrap.java:385-402 seeds every pillar from Traits.initialValue: for ZeroYield, ForwardRate,
  SimpleZeroYield that is avgRate, equal to the new C++ guess BY LUCK; for Discount it is 1.0 (log 0), equal to neither version.
  Same in setupCostFunction (multi-curve path, :601). No initialGuessFn. J/termstructures/inflation/GlobalBootstrap.java:204-211
  already starts at the initial value everywhere.
Python: P/termstructures/global_bootstrap.py:641-656 is the v1.43 chained Traits.guess. No initial_guess_fn (ctor :386-397).
References: PR/v143/ts/globalbootstrap.json "guess" arrays WILL move (asserted at PT/termstructures/test_global_bootstrap.py:398, :433),
  and probe-point values derived from them. Converged curves should only move at solver tolerance.
New C++ test testGlobalBootstrapInitialGuessFn (piecewiseyieldcurve.cpp:1552), 24 discount factors at 1e-10.

### 19. Java yield curves have no jumps in the base class  [open-defect, since v1.42.1]
J/termstructures/AbstractYieldTermStructure.java has no jump support at all, so only PiecewiseYieldCurve takes jumps. There,
PiecewiseYieldCurve.java:557-567 stops at the first jumpTime >= t, applies past jumps, and rejects jumps > 1. C++ v1.43
yieldtermstructure.cpp discount() loops over all with 0 < jumpTime < t and only requires > 0.
Matters now: C++ testJumps (item 20) compares the credit curve with an InterpolatedZeroCurve that has jumps; Java cannot port it as written.
Python matches: yield_term_structure.py:118-131.

## D. Credit

### 20. Credit-curve jumps  [behaviour]  #2771
C++ ql/termstructures/defaulttermstructure.cpp:88-89. Only 0 < jumpTime < t applies; order no longer matters.
Java: DefaultProbabilityTermStructure.java:181, old loop. Python: default_probability_term_structure.py:144-147, old loop.
No jump tests exist in either port's credit tests. New C++ test testJumps.

### 21. CDS helpers: trade date  [behaviour + api]  #2698
C++ defaultprobabilityhelpers.cpp:48-54, :143, :203. New last arg tradeDate = Date(); the CDS now gets that, not evaluationDate_.
Empty means creditdefaultswap.cpp:110-116: protectionStart for CDS/CDS2015, protectionStart - 1 otherwise.
With settlementDays = 1 and a non-CDS rule nothing changes. It changes for CDS rules, or settlementDays != 1.
Java: SpreadCdsHelper.java:110, UpfrontCdsHelper.java:153 pass evaluationDate_. Python: default_probability_helpers.py:194, :291 pass it too.
Tests: JT/termstructures/credit/DefaultProbabilityCurvesTest.java upfront case (CDS rule, settlementDays 1, builds its check CDS with
  `true, today, 3`) must drop `today`, as C++ did. :287 uses settlementDays 0. CdsHelperTest.java and the Python tests use lag 1 with
  Forward/Backward: no move expected.

### 22. CDS helpers ignore the CDS date rules  [open-defect, since v1.42.1]
C++ defaultprobabilityhelpers.cpp:80-108: no start adjustment for CDS/CDS2015, end = cdsMaturity(...), +1 day for ISDA.
Java CdsHelper.java:225-244: always adjusts, always start + tenor, no ISDA day. Reasons given are STALE: DateGeneration.java:82-93 has
  OldCDS/CDS/CDS2015, CreditDefaultSwap.java:221 has cdsMaturity, and IsdaCdsEngine is wired (SpreadCdsHelper.java:116-124).
Python default_probability_helpers.py:141-148: start not adjusted (also for OldCDS, which C++ adjusts), but end = ref + tenor;
  cds_maturity exists (credit_default_swap.py:622). ISDA model silently priced with MidPointCdsEngine (:196-200, :293-295) though
  pricingengines/credit/isda_cds_engine.py exists. UpfrontCdsHelper.implied_quote (:297-303) does not force includeTodaysCashFlows,
  and its midpoint engine is built without that flag.
Fix together with 21: same functions, same tests.

## E. Inflation

### 23. Removed / deprecated members  [removal]  #2659, #2661
C++ inflationhelpers.cpp: ZeroCouponInflationSwapHelper ctor with nominalTermStructure removed; flat 0% curve built internally (:155-163).
InflationTermStructure observationLag()/hasExplicitBaseDate() removed. Test testZeroTermStructureWithNominalCurve deleted.
Java: ZeroCouponInflationSwapHelper.java:209-228 deprecated ctor and field :87 still there; delete, plus any test using it.
  InflationTermStructure already has no observationLag.
Python: inflation_helpers.py:81, :92, :138 nominal_yts still there. inflation_term_structure.py:62,78,95 keeps observation_lag on purpose
  (docstring :13-17); keep or drop is an owner decision. No numbers move: discounts cancel.

### 24. Python YearOnYearInflationSwapHelper is a shortcut  [open-defect]
inflation_helpers.py:249-258 returns ts.yoy_rate(maturity - lag). C++ (and Java, YearOnYearInflationSwapHelper.java:213-230) prices a real
swap on the nominal curve. Existing notes are right on this one. The nominal curve argument has no effect in Python.

### 25. Zero-BPS / expired YoY and CPI swaps  [behaviour, source in instruments slice]  #2692
C++ yearonyearinflationswap.cpp and cpiswap.cpp: fair values only set when legBPS != 0, else "result not available".
Tests in this slice: testZeroBps*, testExpired* in inflation.cpp and inflationcpiswap.cpp (4 cases).
Java: YearOnYearInflationSwap.java:323-337 and CPISwap.java:269-282 test NaN/null only, so a zero BPS returns Infinity or NaN. NEEDED.
Python: year_on_year_inflation_swap.py:184-205, cpi_swap.py:203-220 already raise on zero. Matches; port the tests.

## F. Test-only
- fittedbonddiscountcurve.cpp #2778: error-code check replaced by a cost comparison. No matching assertion found in Java's Fitted* tests.
- inflationcapfloor.cpp testVolatilityQuoteObservability, inflationvolatility.cpp testConstantVolatilityQuoteIsObserved: source is in the
  volatility slice (#2747).
- multipleresetsswap.cpp testPaymentLagPreservedOnConversion, testMaturityOnHoliday: instruments slice.

## G. Refactor-only (26, no port work)
ql (21): experimental/credit defaultevent.hpp, defaultlossmodel.hpp, loss.hpp, syntheticcdo.{cpp,hpp}; three Makefile.am and three all.hpp;
hazardratestructure.hpp; interpolatedhazardratecurve.hpp; inflationtermstructure.cpp; nonlinearfittingmethods.hpp; yieldtermstructure.cpp;
forwardspreadedtermstructure.hpp; zerospreadedtermstructure.hpp; ultimateforwardtermstructure.hpp;
discountingconstnotionalcrosscurrencyswapengine.{cpp,hpp}.
tests (5): creditdefaultswap, ultimateforwardtermstructure, inflationcapflooredcoupon, inflationcpibond, inflationcpicapfloor.

## H. Order
1. From other slices: StubIndexSelection/StubIborCoupon and per-leg useIndexedCoupons in IborLeg (neither port has them: J/cashflow/IborLeg.java,
   P/cashflows/ibor_leg.py); MakeVanillaSwap/MakeOIS settlement rule; MakeMultipleResetsSwap end date; Python OvernightIndexedCoupon
   averaging, telescopic, lookback, lockout, observation shift.
2. Item 1 -> items 3, 4 -> item 2 -> item 5. Items 6+7 -> 8, 9. Item 19 -> 20 (test). Items 21+22 together. Items 15+16+17 together.

## I. Not checked
- No build or test run; every "will move" is read from code. No reference JSON was regenerated or compared.
- C++ basisswapratehelpers tests read only in part (about the first 330 changed lines); mtmcrosscurrencybasisswap test bodies not read in
  full, only the case list.
- Whether other v1.43 changes in this slice are fully ported (only met in passing).
- Java clone()/observer behaviour behind the future-helper notification fix.
- Contents of the reference JSON cases other than the names and lags cited; other tests that use these curves indirectly.
- PR numbers come from merge subjects and branch commits in the local clone; GitHub was not consulted.
- Java MultiCurveBootstrap guess path read only through a filtered listing.
