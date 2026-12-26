# h-open-findings: what is open in both ports

State of 25 December 2026, late evening. The findings that stood here before were each checked against C++ v1.43 by the agents of the
second round, and fixed or refuted; `git log` of both repositories tells which commit did what. What those agents met on the way is below.
The Java lists are being worked on now. Most entries were found by reading, so check them first.

## Java, cash flows and instruments (branch `wip/v144-r3m1`)

The Python side of entry 1 is done: commit `cbae454c` of PQuantLib, with the probe.

1. **Every cash flow is a LazyObject in C++** (cashflow.hpp:42), here none is. What that means and must be the same:
   - results are kept: `performCalculations` of FixedRateCoupon, FloatingRateCoupon, InflationCoupon, IndexedCashFlow, CappedFlooredCoupon,
     DigitalCoupon, CappedFlooredOvernightIndexedCoupon, StrippedCappedFlooredCoupon; `calculate()` where C++ calls it and only there;
   - `update()` passes on nothing until the cash flow was calculated, and then only the first change (lazyobject.hpp:190-220);
   - `deepUpdate` of the coupons that hold another one (strippedcapflooredcoupon.cpp:40), and of Swap (swap.cpp:162-169), Bond, CapFloor
     and the others that have it;
   - `CappedFlooredOvernightIndexedCoupon::alwaysForwardNotifications` and its call for a naked coupon (overnightindexedcoupon.cpp:300-311).
   2. FixedVsFloatingSwap.java:155 adds a leg that is never built (`.Leg()` missing). In C++ VanillaSwap, OvernightIndexedSwap and
   MultipleResetsSwap extend it (fixedvsfloatingswap.hpp): make them, without changing their results, and test the fixed leg.
   Leave the overnight caps in MakeVanillaSwap/OptionletStripper1 for v1.44.1.
3. `recalculate()` where C++ calls `deepUpdate()`: ConstNotionalCrossCurrencySwapRateHelper:169 (crosscurrencyratehelpers.cpp:516),
   IborIborBasisSwapRateHelper:165, OvernightIborBasisSwapRateHelper:172 (basisswapratehelpers.cpp:107, 186).
4. CPILeg: default interpolation AsIndex, C++ CPI::Flat (cpicoupon.hpp:246); its zero-rate FixedRateCoupon drops the ex-coupon date
   (cpicoupon.cpp:316-319); the same in CPIBond.java:273.
5. CmsSpreadCoupon, CappedFlooredCmsSpreadCoupon: ex-coupon date and fixing convention (cmsspreadcoupon.hpp:55-56, 88-94);
   CmsSpreadLeg:206-250 can use FloatingLeg. SwapSpreadIndex:77: the name is not C++'s.
6. BlackIborQuantoCouponPricer.adjustedFixing: NULL_REAL, not NaN, as the missing value.
7. Old argument order of InterestRate and deprecated overloads: CallableBond:107-123, ZeroCouponSwap:256 (and 129-130, an unused day
   counter), Forward:150; GenericIndexes:131, 176 use the deprecated constructors with an interpolation flag. Change the callers, then drop them.
8. Messages: Payoff:100 ('not a payoff visitor', payoff.hpp:63); Callability 'no price given' (callabilityschedule.hpp:47).
9. DefaultObservable keeps duplicate registrations where C++ has a set: an observer registered twice is told twice. Also
   WeakReferenceObservable: the list of observers of the evaluation date only shrinks on a notification or deleteObserver, so it grows
   in long runs. Order of notification is unspecified in C++; keep the registration order here.
10. Handle.linkTo on a plain Handle throws UnsupportedOperationException: a refusal has to be a LibraryException, or better impossible.
11. simplifynotificationgraph.hpp (v1.43) has no counterpart: port it with C++'s test if C++'s test suite uses it.
12. BondArgumentsTest contains exceptions that can go, now that all lanes are merged.
13. RangeAccrualLeg: C++ creates Leg leg(n) and then uses push_back, so its leg starts with n null cash flows (a bug of C++). Do not copy it;
    say so in one comment there.

## Java, the rest (branch `wip/v144-r3m2`)

1. SwaptionHelper: overnight branch, settlement days, averaging, addTimesTo (swaptionhelper.cpp). blackPrice gives normal volatilities to
   BlackSwaptionEngine; C++ uses BachelierSwaptionEngine. Then add the check of blackswaptionengine.cpp:52.
2. G2.swaption (G2.java:208-243) and LfmSwaptionEngine.java:63 read arguments.swap, which is null for overnight swaps.
3. CapHelper.java:126 uses a CapFloor constructor that C++ does not have.
4. BlackFormula implied standard deviation, form with 8 arguments: C++'s order is discount, displacement, guess, accuracy, maxIterations.
   Callers: quotes/EurodollarFuturesImpliedStdDevQuote:147,151, quotes/ImpliedStdDevQuote:126, termstructures/volatilities/SmileSection:188 and
   optionlet/. Both orders have the same types: check every caller by hand.
5. NoArbSabrInterpolatedSmileSection, SviInterpolatedSmileSection: update() always notifies; C++'s LazyObject passes on only the first
   notification after a calculation (lazyobject.hpp:186-217).
6. AbcdAtmVolCurve:224,229: strike limits QL_MIN_REAL and QL_MAX_REAL (abcdatmvolcurve.hpp:127,131).
7. InterpolatedAffineHazardRateCurve:221-229: check of the times and its text (interpolatedcurve.hpp:100-116); line 75 replaces a null calendar.
8. NormalCLVModel: order of the points; GBSMRNDCalculator.invcdf.
9. Settings.isExtraSafetyChecks is on by default; C++'s build does not define QL_EXTRA_SAFETY_CHECKS. See what it changes in
   AbstractInterpolation:288 and AbstractInterpolation2D:300,310, and follow C++.
10. Messages: PerpetualFutures:78/89, DiscountingPerpetualFuturesEngine:137, AnalyticSimpleChooserEngine:72-73 (analyticsimplechooserengine.cpp:36-42).
11. Exceptions other than LibraryException: BrownianBridge:265,267, MultiPath:72,104,121, PathGenerator:99,120, Path:81,145,
    LsmBasisSystem:134, GenericLongstaffSchwartzRegression:87, TsiveriotisFernandesLattice; look for others in methods and models.
12. Low-discrepancy variants of the American, American basket, GJR-GARCH, Heston-Hull-White, variance swap, performance and lookback Monte
    Carlo engines; constructors with Handle<ShortRateModel> (TreeSwaptionEngine, LatticeShortRateModelEngine).
13. The package of VolatilityType, if it is not where C++ has it. The comment in MethodOfLinesScheme:88-106 is no longer true.
14. sinh, cosh and tanh of java.lang.Math differ from C++ in the last digit in 26%, 24% and 9% of random arguments, log10 in 10%, atan, expm1 and
    log1p in 4 to 6%. If CORE-MATH has a short kernel for sinh, cosh and tanh, port it next to `math/transcendental/ExpKernel`; if not, leave it.
15. From j4's report (the report of the last round):
    - FdmBlackScholesMesher:149-160 takes only NaN as 'no value'; with Constants.NULL_REAL for xMin/xMax it throws (fdmblackscholesmesher.cpp).
      Look in all meshers, engines and quotes for the same: a missing value is NULL_REAL, NaN is a number that went wrong.
    - Matrix.negative():483 changes the matrix itself; C++'s unary minus gives a new one. Check its callers.
    - Problem:99 has no check 'empty constraint given' (problem.hpp:48). MersenneTwisterUniformRng has no nextReal() (mt19937uniformrng.hpp:56).
    - FuturesConvAdjustmentQuote:102-105 does not observe the evaluation date (futuresconvadjustmentquote.cpp:39).
    - ZeroInflationTermStructure:82-98 lacks the deprecated zeroRate(Date, Period, bool, bool) (inflationtermstructure.hpp:160).
    - Named results: AnalyticEuropeanEngine (analyticeuropeanengine.cpp:108-114), BjerksundStenslandApproximationEngine: strikeGamma, exerciseType
      (bjerksundstenslandengine.cpp:152-172, 418-420, 491), exerciseProbability of the American Monte Carlo engines.
    - ReflectConstants:14 WRONG_ARGUMENT_TYPE is used where C++ says 'wrong argument type', 'wrong result type' or 'no results returned from
      pricing engine' (instrument.hpp:159). Leave the classes of package instruments to lane m1.
    - LazyObject:326-338: the comment says that the C++ default is true, but the build defines QL_FASTER_LAZY_OBJECTS.
    - IntegralsTest.testSegment lacks testDegeneratedDomain of C++.
    - MCLongstaffSchwartzEngineTest and MCAmericanBasketEngineTest are wider than C++ (5 sigma + 0.5); the calibration seed is right now.
    - jquantlib-samples DiscreteHedging prints 'UnsupportedOperationException: Work in progress': port C++'s example, or remove the sample.
    - Low-discrepancy numbers for the double barrier, path basket and American path Monte Carlo engines (with entry 12).
    - Duplicate classes experimental/math/MultidimIntegral and experimental/volatility/DumasParametricVolSurface (only C++'s test suite has the
      second): move the second to the tests; remove the first if the other class covers its test.

## Python

Both lists of this round are closed (branch `wip/v144-p5`). Known and left as it is:

- The market model evolvers, `legacy` and `processes` add products with numpy's `@`, which may group the terms in another way than
  `std::inner_product`. The results agree to 1e-12.
- `BetaRisk`: C++'s exponential and gamma distributions come from its standard library, which differs between macOS and Linux. The port
  gives the same draws on each run, and the tests compare the distribution, as C++'s own test does.

## For v1.44.1 (phase 3)

- Overnight caps: `MakeVanillaSwap` and `OptionletStripper1` build 3M overnight coupons in Java, C++ v1.43 a 1-day Ibor leg.
- `GlobalBootstrap` of the inflation curves: additional helpers, dates, penalties and variables, instrument weights, several curves.
- `Gaussian1dSwaptionEngine` throws for the `Naive` and `Digital` probabilities.

## For phase 4 (tests and structure), not checked again

- Weaker than the C++ test: market model tests with 127 or 31 paths instead of 32767 or 8191, `RiskNeutralDensityCalculatorTest` (no local
  volatility part), `VppTest`. Java's test classes were searched for weak limits, not compared line by line with C++.
- Tests with little more than a smoke test: `PathwiseAccountingEngineTest`, `MCExoticEnginesTest`, `ZabrAndNoArbSabrSmokeTest`.
- `-Dql.slowTests` still keeps tests of a few classes out of the normal run.
- Java keeps classes that C++ no longer has (`DividendVanillaOption`, `FDAmericanEngine` and others).

## C++ itself

Matched in both ports. Nothing is sent upstream without Jose's explicit yes.
- `FdmDividendHandler::applyTo` with three or more dimensions shifts only the strips where the other coordinates are 0, so
  `FdHestonHullWhiteVanillaEngine` all but ignores dividends (8.80, and 8.71 without dividends). Also in v1.44.1.
- `HestonProcess::pdf`: the integration bound comes from a fourth derivative by finite differences. With v0 = 0.04 and t = 0.5 the density
  goes from 0.14 to 0.85 when v0 changes in its last bit.
- `HybridHestonHullWhiteProcess` test: the rho error is divided by a negative number, so that check can never fail.
- `Gaussian1dSmileSection` for an `IborIndex` always throws in its constructor.
- `AlphaFinder::solve` never ends when all volatilities are 0; `sabrGuess` can pick a wrong root for beta = 1 and rho > 0.
- The recursive loss model places the i-th attainable loss at i times the loss unit, so percentiles of a mixed pool are wrong.
  `BinomialLossModel::percentile(1)` returns the loss of the portfolio, not of the tranche.
- SABR-type fits with several restarts return the values of the last start, even if an earlier one was better.
- `modifiedBesselFunction_i` uses its expansion for large x from x = 13 for every order: order 25 gives 0.0075 instead of 1.5e-10.
- `OptionletStripper2` prices the at-the-money cap without the displacement of the other side, and refuses normal volatilities.
- `blackFormulaImpliedStdDev` and `...LiRS` add the displacement twice in their first guess.
- Overnight coupons: with a spread compounded daily, the telescopic discount ratio leaves the spread out; the arithmetic average divides by 0
  for a coupon that trades ex-coupon at its end.
- `PerturbativeBarrierOptionEngine`: the bivariate normal squares `1 - XS` for a correlation above 0.925 where Genz's code takes the square
  root; the result is off by up to 2e-5.
- `AnalyticBarrierEngine`: `mu` divides the rate by the variance per year although the two can have different day counters. Then knock-in plus
  knock-out is not the European option; C++'s own `testParity` fails on 1038 of 1500 evaluation dates.
- `SmileSection()` leaves its volatility type and shift unset, so a class derived from it gives random results unless it sets them.
- `CDO::lgd_` is never set (`cdo.hpp:173`). `mclongstaffschwartzengine.hpp:148` compares the calibration
  seed with `Null<Real>()`, its default is `Null<Size>()`, so the comment's "seed + 1768237423" never happens.
- `ExtendedBlackVarianceSurface::setVariances` reads and writes beyond its vectors (corrected in v1.44).
- `RangeAccrualLeg` starts with n null cash flows: `Leg leg(n)` followed by `push_back`.
- `SquareRootCLVModel` uses `map.end()` before its check. `smartLookup` in `unitofmeasureconversionmanager.cpp` can recurse for ever.
- `particleswarmoptimization.hpp`: `DecreasingInertia` never sets `M_`, and the last index of `ClubsTopology` is out of bounds.
- `vannavolgadoublebarrierengine.hpp` uses the foreign discount twice. The Greeks of the Bjerksund-Stensland engine are left unset in one branch.
- Declared without a body: `HaganIrregularSwaptionEngine::LGMPrice`, `coterminalSwapPseudoRoots` of `marketmodeldifferences.hpp`.
- `EnergyVanillaSwap`, `EnergyBasisSwap` and `EnergyFuture` without quotes always fail with "empty timeseries";
  `IrregularSwaption::impliedVolatility` always fails.
- `testAmericanQuantoOption` builds the Black-Scholes engine again where its message speaks of local volatility.
- Cash flows keep their results: a pricer that several coupons share can give another value for a capped, digital or year-on-year coupon
  whose underlying was already calculated. A capped year-on-year coupon made by `yoyInflationLeg` keeps its rate for ever, and a second
  pricer for one that is already calculated is read through a null pointer.
- `EquityCashFlow` with a pricer passes no change on; `LinearTsrPricer` does not observe the mean reversion given to its constructor; bonds
  do not listen to their own cash flows.
- The plain overnight pricers read the time series of the index, the Black ones call `pastFixing`.
