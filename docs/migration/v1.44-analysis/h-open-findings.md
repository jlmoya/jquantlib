# h-open-findings: what is open in both ports

State of 25 December 2026, late evening. The findings that stood here before were each checked against C++ v1.43 by the agents of the
second round, and fixed or refuted; `git log` of both repositories tells which commit did what. What those agents met on the way is below.
It is being worked on now: delete an entry in the commit that fixes it. Most entries were found by reading, so check them first.

## Java, cash flows and instruments (branch `wip/v144-r3m1`)

The Python side of entry 1 is done: commit `cbae454c` of PQuantLib, with the probe.

1. **Every cash flow is a LazyObject in C++** (cashflow.hpp:42), here none is. What that means and must be the same:
   - results are kept: `performCalculations` of FixedRateCoupon, FloatingRateCoupon, InflationCoupon, IndexedCashFlow, CappedFlooredCoupon,
     DigitalCoupon, CappedFlooredOvernightIndexedCoupon, StrippedCappedFlooredCoupon; `calculate()` where C++ calls it and only there;
   - `update()` passes on nothing until the cash flow was calculated, and then only the first change (lazyobject.hpp:190-220);
   - `deepUpdate` of the coupons that hold another one (strippedcapflooredcoupon.cpp:40), and of Swap (swap.cpp:162-169), Bond, CapFloor
     and the others that have it;
   - `CappedFlooredOvernightIndexedCoupon::alwaysForwardNotifications` and its call for a naked coupon (overnightindexedcoupon.cpp:300-311).
   The Python lane has just done the same: `git -C the PQuantLib worktree log` (branch wip/v144-r3k1), with the probe
   `migration-harness/cpp/probes/java/cashflows/lazy_cash_flows_probe.cpp`. Take the probe over unchanged into
   `migration-harness/cpp/probes/cashflows/`, write the Java test, see it fail, then port. Do this first, in steps that each pass.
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

## Python, cash flows and instruments (branch `wip/v144-r3k1`)

1. **Every cash flow is a LazyObject in C++** (cashflow.hpp:42), here none is. What that means and must be the same:
   - results are kept: `performCalculations` of FixedRateCoupon, FloatingRateCoupon, InflationCoupon, IndexedCashFlow, CappedFlooredCoupon,
     DigitalCoupon, CappedFlooredOvernightIndexedCoupon, StrippedCappedFlooredCoupon; `calculate()` where C++ calls it and only there
     (cashflows/*.cpp, experimental/coupons/strippedcapflooredcoupon.cpp);
   - `update()` passes on nothing until the cash flow was calculated, and then only the first change (lazyobject.hpp:190-220);
   - `deepUpdate` of the coupons that hold another one, and of Swap (swap.cpp:162-169), Bond, CapFloor and the others that have it;
   - `CappedFlooredOvernightIndexedCoupon::alwaysForwardNotifications` and its call for a naked coupon (overnightindexedcoupon.cpp:300-311).
   Port first how C++ behaves, with a probe `java/cashflows/lazy_cash_flows_probe.cpp`: for each coupon class count what an observer sees
   (never calculated, calculated, second change without a calculation, after a failed calculation, after deepUpdate, after setPricer, when
   the index, curve, pricer or volatility changes), and the amounts after such changes. Add the number of notifications that an observer of the
   swap sees after `deepUpdate` of a swaption, before and after its price is calculated:
   `tests/patterns/test_lazy_forwarding_reference.py::test_deep_update_of_a_swaption_reaches_the_swap` fails now, because its count
   was not taken from C++; replace it by the values of the probe.
   Take care that nothing keeps an old amount: a change of the evaluation date, of a fixing, of the pricer must reach the coupon as in C++.
2. termstructures/yield_/bond_helper.py: FixedRateBondHelper has no ex-coupon arguments; C++ has four (bondhelpers.hpp:87-90).
3. cashflows: no full yoyInflationLeg builder (yoyinflationcoupon.hpp:104-117); only a plain one in instruments/make_yoy_inflation_cap_floor.py:60.
4. cashflows/cash_flow_vectors.py:227: an EmptyCalendar for ex-coupon dates (cashflowvectors.hpp:128); FixedRateLeg and CPILeg compare the
   ex-coupon period with `Period()`.
5. fixingDays == Null<Natural> means the fixing days of the index (floatingratecoupon.cpp:49).
6. instruments/make_vanilla_swap.py:95, 115: the messages print the currency, 'null currency' for an empty one.
7. indexes/index.py:53 (past_fixing): raises for a missing fixing; C++ pastFixing returns Null, and the callers decide.
8. pricingengines/conundrum_pricer.py: C++ registers the pricer with its mean reversion (conundrumpricer.cpp:83, hpp:209-211).
9. instruments/cds_option.py:146: text 'wrong results type' (cdsoption.cpp:104).
10. payoffs.py NullPayoff 'dummy payoff given' (payoffs.cpp:18); exercise.py AmericanExercise 'earliest > latest exercise date'
    (exercise.cpp:20), and no order check in the form with one date. Possibly done already.
11. Does `Instrument` register with the evaluation date where C++ does not, or the reverse? Compare `Instrument`, `Swap`, `Bond`, `CapFloor`,
    `Swaption`, `CreditDefaultSwap` constructors with C++ and pin it with observers.
12. `CompositeInstrument` sets `_error_estimate = 0.0`; instrument.py results that C++ leaves Null (instrument.hpp, compositeinstrument.cpp).
13. Two-currency swaps: the in_ccy getters return Null in C++ where the port raises 'result not available'.
14. Sums: Python's `sum` of floats is compensated, std::accumulate is not: instruments/composite_instrument.py:79,
    pricingengines/asian/analytic_discrete_geometric_average_strike_engine.py:159, .../analytic_discrete_geometric_average_price_engine.py:116.
    `pquantlib.math.array.total` adds like C++. Search for other `sum(` of floats in your packages.

## Python, the rest (branch `wip/v144-r3k2`)

1. termstructures/volatility/callable_bond_vol_structure.py:190-195, 263-267: end date `optionDate + bondTenor`, and the refusals
   'negative bond tenor (..) given' and 'bond tenor (..) is past max tenor (..)' (experimental/callablebonds/callablebondvolstructure.cpp:48-71).
2. pricingengines/vanilla/binomial_engine.py:260-270, pricingengines/barrier/binomial_barrier_engine.py:284-294: divisions for delta and gamma give
   NaN in C++ when nodes coincide (zero volatility). Use `ieee.divide`.
3. instruments/cat_risk.py:189-218: BetaRiskSimulation draws from numpy's generator without a seed; C++ (experimental/catbonds/catrisk.cpp)
   uses std::mt19937 with its default seed and std::exponential_distribution / std::gamma_distribution. The algorithms of these two depend on the
   C++ library (libc++ and libstdc++ differ), so compare the distribution in the way of C++'s own test and say in the docstring what is not pinned;
   but the results must be the same from one run to the next, as in C++.
4. time/time_series.py:74, 78: 'empty timeseries' (timeseries.hpp:201, 207).
5. math/interpolations/linear.py: equal x values divide by zero; C++ goes on. After that InterpolatedSmileSection must accept equal strikes.
6. experimental/credit/interpolated_affine_hazard_rate_curve.py:85-116: setupTimes (interpolatedaffinehazardratecurve.hpp:437); the helper in
   termstructures/interpolated_curve.py.
7. Strike limits of infinity in experimental/volatility: extended_black_variance_curve.py:133, 136, no_arb_sabr_smile_section.py:111,
   sabr_vol_surface.py:135, 138, sabr_vol_term_structure.py:69, svi_smile_section.py:101. Read what C++ returns.
8. math/optimization/end_criteria.py: the names of the types as C++ prints them (endcriteria.cpp).
9. experimental/barrieroption/partial_time_barrier_option.py:68-87, 125 (partialtimebarrieroption.cpp:47); vanillaswingoption.cpp:91.
10. experimental/barrieroption/mc_double_barrier_engine.py:254: either kind of random numbers (mcdoublebarrierengine.hpp:35, 89);
    `make_pseudo_random_rsg` refuses seed 0, where C++ takes a seed from the clock. See how e989f45c did it for the other engines.
11. experimental/finitedifferences/dyn_prog_vpp_intrinsic_value_engine.py:73 and FdSimpleKlugeExtOUVPPEngine: result type without greeks.
12. methods/lattices/discretized_swap.py about line 91: two texts (discretizedswap.cpp:36, 39).
13. models/shortrate/twofactor/g2.py:491: G2.swaption takes the swaption arguments (g2.cpp:218-246).
14. models/shortrate/gaussian1d_model.py:171-176: enforcesTodaysHistoricFixings is always taken as false.
15. models/swaption_helper.py, _make_swap: overnight indexes (swaptionhelper.cpp:201-216).
16. processes/heston_process.py:336-348: an empty dividend curve; IntegralHestonVarianceOptionEngine requires one.
17. time/date_generation.py: prints as in C++.
18. time/schedule.py: a daily schedule over 30 years takes about 100 seconds. Find out why (profile) and make it fast with the same dates.
19. experimental/commodities/commodity_curve.py:247, commodity_index.py:149: `__repr__` fails for an empty currency; and the printing operators of
    commodity index, curve, position and cost tables (experimental/commodities/*.cpp).
20. Vanna-volga engines: C++ multiplies by the inverse matrix, the port solves the system. Do it as C++ if the digits then agree better.
21. Sums: Python's `sum` of floats is compensated, std::accumulate is not. Search for `sum(` of floats in your packages; `math.array.total` adds
    like C++.
22. Functions of numpy on arrays in kahale_smile_section.py, zabr*.py, andreasen_huge_volatility_*.py, black_vol_surface_delta.py,
    piecewise_black_variance_surface.py, stripped_optionlet_adapter.py, cms_market.py, linear_tsr_pricer.py: only elementwise ones that are exact.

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
- `ExtendedBlackVarianceSurface::setVariances` reads and writes beyond its vectors.
- `RangeAccrualLeg` starts with n null cash flows: `Leg leg(n)` followed by `push_back`.
- `SquareRootCLVModel` uses `map.end()` before its check. `smartLookup` in `unitofmeasureconversionmanager.cpp` can recurse for ever.
- `particleswarmoptimization.hpp`: `DecreasingInertia` never sets `M_`, and the last index of `ClubsTopology` is out of bounds.
- `vannavolgadoublebarrierengine.hpp` uses the foreign discount twice. The Greeks of the Bjerksund-Stensland engine are left unset in one branch.
- Declared without a body: `HaganIrregularSwaptionEngine::LGMPrice`, `coterminalSwapPseudoRoots` of `marketmodeldifferences.hpp`.
- `EnergyVanillaSwap`, `EnergyBasisSwap` and `EnergyFuture` without quotes always fail with "empty timeseries";
  `IrregularSwaption::impliedVolatility` always fails.
- `testAmericanQuantoOption` builds the Black-Scholes engine again where its message speaks of local volatility.
