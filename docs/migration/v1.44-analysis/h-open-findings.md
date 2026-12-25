# h-open-findings: defects found while fixing phase 2, not fixed yet

Collected on 2026-12-24 and 25 from the work on phase 2. Each item was seen while comparing the port with C++ v1.43, most of them by
reading only. Check an item against the code before changing anything. Delete it here in the commit that fixes it.

"v1.44.1" marks items where that release changes the same code: do them together with phase 3.

## Java

### Wrong numbers
- `Bond.notional(date)` returns the notional before a redemption on its date, C++ the one after it (`bond.cpp:130-138`).
- `BondFunctions.dirtyPrice` and `bps` from a curve pass no npv date, so the price is wrong when settlement is not the reference date.
  `CashFlows` from a curve: C++ defaults to the evaluation date and the settlement date. `atmRate` takes a target npv of 0 as "not given".
- `DiscountingBondEngine` has no `includeSettlementDateFlows`; its settlement value depends on the settings, in C++ it does not.
- `AverageBMACouponPricer` line 68 compares a date with itself, so no average BMA coupon, `BMASwap` or `BMASwapRateHelper` can be priced.
  `AverageBMACoupon` lacks the move of the first fixing to an earlier valid date.
- `MultipleResetsSwap`: the fixed leg ignores payment lag and calendar; the default payment convention comes from the wrong schedule.
- `Schedule` keeps end of month for tenors in days and weeks. The constructor from dates checks too little.
- `Handle.internalLinkTo` notifies the observers of the new object and not those of the handle.
- `PiecewiseYieldCurve.discount` and `zeroRate` do not apply jumps (also `b-curves-fx.md` item 19).
- `PiecewiseZeroInflationCurve.update` and `PiecewiseDefaultCurve.update` drop the previous solution, C++ reuses it.
- `ZeroCouponInflationSwapHelper`: no check of the observation lag for linear interpolation; without a start date it does not follow the
  evaluation date.
- `BlackFormula`: `blackFormulaCashItmProbability`, `blackFormulaForwardDerivative` and `blackFormulaAssetItmProbability` check other
  arguments than C++ or none.
- `BlackCalculator.elasticity` and `elasticityForward` return the smallest positive number where C++ returns the most negative one.
  `Constants.DBL_MIN` and `QL_MIN_POSITIVE_REAL` are 4.9e-324, C++ has 2.2e-308.
- `SyntheticCdo.fetchResults` keeps the engine's list, so a second CDO with the same engine changes the first one's result.
- `BaseCorrelationLossModel` does not register with the evaluation date.
- `Coupon` does not set missing reference period dates to the accrual dates.
- `ForwardRateAgreement` has no `setupExpired` and still extends the old `Forward` class.
- Overnight caps: `MakeVanillaSwap` and `OptionletStripper1` build 3M overnight coupons, C++ v1.43 a 1-day Ibor leg. v1.44.1.
- `Array.range(a, b).fill` fills from index 0; `Matrix.range(...).fill` leaves the matrix as it was; `Matrix.range` with index arrays throws.
- `Gaussian1dModel` and `AbcdAtmVolCurve` keep the live evaluation date object, `Schedule` keeps the caller's list of dates.
- `DiscretizedSwap` always counts today's cash flows; `TreeVanillaSwapEngine` lacks the C++ arguments for it.
- `IncrementalStatistics` differs from C++ for few or no samples. An empty `Currency` throws `NullPointerException`.
- `LowDiscrepancySequencesTest` uses Jaeckel's direction integers where C++ uses Kuo and JoeKuoD7, and leaves out C++'s bounds.

### Missing
- `Compounding.CompoundedThenSimple`, in `InterestRate` and in the duration and convexity of `CashFlows`.
- `OISRateHelper`: convention, rule, calendars, end of month, fixed frequency, forward start, lookback, lockout, shift, spread.
- `PiecewiseDefaultCurve`: constructors with settlement days and with jumps. Inflation `GlobalBootstrap`: additional helpers, dates,
  penalties and variables, instrument weights, several curves. v1.44.1.
- `Swap`: `numberOfLegs`, `legs`, `payer(j)`, `deepUpdate`, the check of the sizes.
- `VanillaSwap`, `OvernightIndexedSwap` and `MultipleResetsSwap` do not extend `FixedVsFloatingSwap`. v1.44.1.
- `SwapIndex` without its own discount curve; `Gaussian1dModel`, `BasketGeneratingEngine`, `SwaptionVolatilityCube`,
  `LognormalCmsSpreadPricer` and `MakeSwaption` depend on it. `MakeSwaption` has no branch for overnight indexes and ignores the coupon type.
- `Gaussian1dSwaptionEngine` throws for the `Naive` and `Digital` probabilities. v1.44.1.
- `SwaptionVolatilityStructure.smileSection(double, double, boolean)`; the overload with dates skips the range checks.
- `BlackFormula.blackFormulaVolDerivative`, `AtmAdjustedSmileSection.density`, `HestonProcess.pdf`; `HaltonRsg` does not implement
  `UniformRandomSequenceGenerator`.
- `TanhSinhIntegral` is not Boost's algorithm; its test passes, the numbers were not compared with C++.
- `CalibratedModel.problemValues` and `functionEvaluation`. The default arguments of `ExtendedCoxIngersollRoss`.
- `test-suite/cdo.cpp` (`testHW`) has no Java equivalent, `IntegralCdoEngine` has no test.

### Other exception than C++
- All 1-D solvers and several integrals and distributions throw `ArithmeticException` where C++ throws its own error.
  `BlackFormula` (negative result), `TimeGrid.index`, `ConstantParameter`, `MakeVanillaSwap` (unknown currency) use Java's exceptions too.
- `ExtendedLeisenReimer` and `ExtendedJoshi4` check probabilities, C++ does not. `LazyObject.unfreeze` always notifies.

### Structure
- Two classes for one: `HybridHestonHullWhiteProcess`, `HestonBlackVolSurface`, `NoExceptLocalVolSurface`, `NonCentralCumulativeChiSquare(d)Distribution` and its
  inverse, `VolatilityType`, `CallableBondTest`.
- `BlackFormula.blackFormulaImpliedStdDev` has its arguments in another order than C++. All are doubles, so a change would silently give
  existing calls another meaning.
- `Settings.todaysPayments` has no effect on cash flows any more. Several tests save the live evaluation date, so their clean-up
  restores nothing.
- Weaker than the C++ test: `ForwardOptionTest.testMCPrices` (1e-2, C++ 5e-4 to 2e-3), market model tests with 127 or 31 paths instead of
  32767 or 8191, `AmericanOptionTest.testFdShoutGreeks` (old engine), `RiskNeutralDensityCalculatorTest` (no local volatility part).
- Little more than smoke tests: `PathwiseAccountingEngineTest`, `HaganPricerTest`, `LinearTsrPricerTest`, `MCExoticEnginesTest`,
  `GemanRoncoroniProcessTest`, `CallableBondTest`, `AssetSwapTest`, `VolatilityInterpolationSpecifierTest`,
  `MarkovFunctionalTest.testSabrSmileNoLongerThrows`.
- `-Dql.slowTests` still keeps tests of a few classes out of the normal run.
- `Gaussian1dSwaptionEngineTest`, `Gaussian1dCapFloorEngineTest`, `GaussianLHPLossModelTest`, `BaseCorrelationLossModelTest` and `CDOTest`
  compare at 1e-8 or 1e-9 without a reason.

## Python

### Wrong numbers
- `TreeSwaptionEngine` with `HullWhite` gives other prices than C++ (calibration error 3.4 % lower at a = 0.1, sigma = 0.01).
- `JamshidianSwaptionEngine` cannot price with `HullWhite` at all: `TypeError`, `discount_bond` expects a vector.
- `InterestRateIndex.fixing`, `IborCoupon.index_fixing` and `ZeroInflationIndex.fixing` do not look at the evaluation date: a missing past
  fixing is forecast without an error, and a stored future fixing is used.
- `InflationIndex.add_fixing` stores a fixing on one day only, C++ for the whole period. `Index.add_fixing` notifies nobody.
- `ZeroCouponInflationSwapHelper` changes the caller's index and has other dates; `YearOnYearInflationSwap` takes a leg, not a schedule.
- `PiecewiseYoYInflationCurve` bootstraps once and does not react to quotes.
- `SwapRateHelper`, `DepositRateHelper`, `FraRateHelper` and `FxSwapRateHelper` follow no change of the evaluation date.
- `CapFloorTermVolSurface` holds the first pillar constant where C++ extrapolates (0.24 against 0.238016 for a 6M cap).
- `bachelier_black_formula_implied_vol` returns 0 where C++ gives 0.006.
- `AnalyticCapFloorEngine` ignores the settings for flows on the reference date. `black_capfloor_engine` publishes zeros as optionlet deltas.
- The SABR, ZABR and abcd vega weights are written out by hand with a floor of 1e-12. Not checked.
- `StrippedOptionlet` takes floats and no quotes; `StrippedOptionletAdapter` is not lazy and has no smile section.

### SciPy where C++ has its own algorithm
- `least_squares` in `svi_interpolation`, `no_arb_sabr_interpolation`, `abcd_interpolation`, `abcd_calibration`, `sabr_interpolation`,
  `zabr_interpolation`, `local_bootstrap`, `cms_market_calibration`. The ported `LevenbergMarquardt` can replace it now.
- `brentq` in `optionlet_stripper_2` and `kahale_smile_section`; `numpy.linalg.solve` in `kernel_interpolation`.
- `np.dot` in `bicgstab`, which adds in another order than C++.

### Missing
- `calculate` of `FdSimpleExtOUJumpSwingEngine`, `FdSimpleExtOUStorageEngine` and `FdSimpleKlugeExtOUVPPEngine`; `value_at` of
  `FdmSimple2dExtOUSolver` and `FdmSimple3dExtOUJumpSolver`; the caplet calibration of `MarkovFunctional`.
- `ConstNotionalCrossCurrencySwap` refuses lookback, lockout, shift, averaging and telescopic dates, which the leg builder supports now.
- Overnight branches in `make_swaption.py` and `linear_tsr_pricer.py`; `CapFloor.atmRate` and `impliedVolatility`.
- `blackFormulaAssetItmProbability` and its Bachelier twin.
- `set_coupon_pricer` checks the pricer type for overnight coupons only.
- `GaussianLHPLossModel` has an interface of its own, so `Basket` cannot use it. `Basket` keeps no account of defaulted names.
- The SVI, SABR and no-arbitrage SABR smile sections take no quotes and are not lazy. The swaption cubes for these models lack the C++
  calibration arguments and do not fail when the error exceeds the tolerance.
- `PiecewiseDefaultCurve` bootstraps once and has no constructor with settlement days; neither has `FlatForward`.
- `SavedSettings.restore()` pins the evaluation date to today when none was set.
- `heston_process.py` and `analytic_heston_forward_european_engine.py` use SciPy's Bessel function, not the ported one.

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
