# QuantLib 1.44.1 findings and earlier review notes

Start with the [verified findings](#findings-verified-at-v1441-on-26-december) and the [migration status](../v1.44-plan.md#status).
The first five sections preserve the leads recorded on 25 December. They describe earlier revisions and do not
represent a current list of outstanding defects.

The subsequent review covered 334 report lines. Seven behavioral differences were confirmed and corrected.
Java now creates Black–Karasinski dynamics, uses stored overnight fixings, copies the statistics accumulator and
accepts the ISO date prefixes read by C++. Python preserves the original credit probabilities on reset, keeps the
instrument when a helper relinks and constructs fixed coupons for zero gearing without demanding a floating
day counter first.

## Java, cash flows and instruments

The list and its ten follow-ups are closed (branches `wip/v144-r3m1` and `wip/v144-r3m3`, merged). In work on `wip/v144-r3m5`:

1. Classes that keep the caller's `Date` without a copy (about 25; `Date` can be changed in Java, a C++ date is copied).
2. `MakeVanillaSwap` builds an overnight leg for an overnight index; to be compared with C++.
3. Default arguments of `FloatingRateCoupon` and `CappedFlooredYoYInflationCoupon`; the text of `InterestRate` for a frequency that is not allowed.
4. The samples `Replication`, `BermudanSwaption`, `EquityOptions` and `Bonds` do not print what the C++ examples print.

## Java, the rest

The list of engines, models and maths is closed (branch `wip/v144-r3m2`, merged). What it left is in work on `wip/v144-r3m4`:

1. `FlatForward` as a lazy object, `simplifyNotificationGraph` in three swap helpers, one swap field in `Swaption` instead of two.
2. The variance swap engines do not register with their process in C++; Java has to do the same and say so in the Javadoc.
3. Visitors of a base class in the engines' and curves' packages.
4. `sinh`, `cosh` and `tanh` rounded as in C++.
5. Engines that cast a payoff without a check; three quotes that are not a `Quote`; constructors with a handle of a Gaussian model.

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
- `AlphaFinder::solve` never ends when all volatilities are 0; `sabrGuess` can fall back to the initial alpha for beta = 1 and rho > 0.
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
- `MethodOfLinesScheme` (methodoflinesscheme.cpp:34-57) never tells the boundary conditions the time, the other schemes do. A boundary that depends
  on time stays at zero or at its value of the last damping step: `FdCEVVanillaEngine` gives 0.528 for a call where the others give 0.567.
- The two variance swap engines do not register with their process, so a variance swap keeps its price when the volatility changes, until
  `recalculate()`. Also in v1.44.1.
- **v1.44 and v1.44.1: a curve of deposits fails on every weekend and holiday** (ratehelpers.cpp:228-234): the fixing date of `DepositRateHelper` lies before the
  evaluation date, and the bootstrap stops with "Missing ... fixing" unless that fixing is given. v1.43 built the curve. Known there as issue 2899,
  corrected after v1.44 by pull request 2901, which is not in v1.44.1. The ports do as v1.44.1; for the release notes: roll the evaluation
  date to a business day. The demo app does that.
- `Cmaes` (cmaes.cpp:157-187) can return a point that the constraint refuses, when the constraint has no bounds of its own.
- Second-order loop of `BarrierUPD` (perturbativebarrieroptionengine.cpp): adds `dvv` where `ddvv` seems meant. A suspicion from reading, not confirmed.
- `OptionletStripper1::capletVols()` returns a matrix whose entries are never assigned. See below.
- `JuQuadraticApproximationEngine`: delta and gamma of a put can be NaN at a tiny positive rate (1e-14); its value is fine. v1.44.1.
- `RoughHestonModel` checks the Hurst exponent in its constructor only: `setParams` accepts 0.51.
- `HestonProcess`, exact scheme with Lobatto integration: `cornishFisherEps` divides fourth differences by 1e-8. For kappa = 2 and its two neighbours it
  gives -7048, 13018 and 7895, and the sign picks the upper limit of the integration.
- The Gaussian1d engines price averaged overnight coupons as compounded ones, and lookback without observation shift, and lockout, as the plain ratio of two
  bonds. The header says so.
- `AbcdMathFunction::maximumValue` (abcdmathfunction.hpp:128-132) returns `d` when `b` is 0 or `a` is not positive: for a = 0.1, b = 0, c = 0.3, d = 0.05 it says 0.05, the function is 0.15 at 0.
- `VannaVolgaInterpolationImpl::update` (vannavolgainterpolation.hpp:99-108) appends premia and vegas at each call, so after a second update the first premia stay in use.
- `XABRCoeffHolder` (xabrinterpolation.hpp:86) keeps a reference to the forward: an interpolation made by a temporary SABR factory reads freed memory. In probes the factory must live as long as the interpolation.
- `CDO::lgd_` (cdo.hpp:173) is never initialised, so `lgd()` is undefined. The ports return the analytic value.
- `prod(SparseMatrix, Array)` (sparsematrix.hpp:57) takes the size of its result from `x`; the ports have one element for each row. They differ only for matrices that are not square.
- `LognormalCmsSpreadPricer` (lognormalcmsspreadpricer.hpp:116): with an inherited normal volatility `shift1_` and `shift2_` have no value but are used on a cube.
- Its own tests: assetswap.cpp:996 and 1028 compare the CMS bonds once more where the zero-coupon bonds are meant; andreasenhugevolatilityinterpl.cpp:253 compares `avgError` where its message prints `lvAvgError`;
  cms_normal.cpp rounds the excess over its limit before it compares; four consistency tests of defaultprobabilitycurves.cpp fail by 3.6e-4 on 20 March, June, September and December.

## Findings verified at v1.44.1 on 26 December

- The two American digital engines accept any striked payoff. For payment on hitting the strike,
  `americanpayoffathit.cpp` sets `K_` only for cash-or-nothing and asset-or-nothing payoffs. Reading it for
  plain or percentage payoffs gives indeterminate prices. The probe identifies these four combinations explicitly.
  Java's field starts at zero. Its test requires exact zero in each case and compares both supported types with C++.
- On quarterly CDS roll dates the C++ test computes maturity from the evaluation date while the helper uses protection
  start. In a sweep of the 19th, 20th and 21st across eight quarters, 116 of 384 spreads missed the input by more
  than 1e-6, all on the 20th. The largest difference fell from 3.671764364838199e-4 to 1.4901274658640773e-13 when
  both schedules used protection start. Both ports check both schedules against all 768 C++ results.
- In C++ the caplet calibration constructor leaves `calibrated_` unset until the first calibration. The test fixture
  initializes it to false before verifying the error from calling `swapPseudoRoot` early.
- On recalculation the default and loss latent models append horizon probabilities while continuing to index the
  first block. In the C++ credit probe this preserved 1,811 events after the hazard changed. A newly constructed
  model gave 3,649 events. Recreate the model if the new probabilities must apply to the simulation.

- The C++ matrix returned by `OptionletStripper1::capletVols()` has known dimensions but no assigned values.
  Java storage starts at zero. Python uses NaN for the unwritten entries. The zeros are not calibrated volatilities.
- `AlphaFinder::solve` can stall when **only the second volatility vector** is zero. With inverse-linear times
  (0.5, 1, 1.5, 2) and first volatilities (0.20, 0.21, 0.19), the turning point is NaN and the interval never shrinks.
- `TqrEigenDecomposition` with diagonal (0, 0) and subdiagonal 1e-170 can stall. Squaring the subdiagonal
  underflows to zero. The recovery branch leaves the original subdiagonal unchanged. Bounded runs reproduced
  both stalls in C++ and both ports. Avoid these inputs.
- For shifted lognormal SABR with strikes (2.8, 3, 3.2), volatilities (0.20, 0.21, 0.23), forward 3, expiry 2,
  beta 1 and shift 0, the guess falls back to alpha 0.21. It discards a positive root near 0.1619512.
- For a 36-day Ju American put on 15 June 2026 with spot and strike 100, dividend yield 5% (Actual/Actual ISDA),
  rate 1e-14 (Actual/360) and volatility 40% (Actual/365 Fixed), the denominator `hA` is exactly zero.
  C++ returns a price of 5.2457826734151576 and NaN delta and gamma. At 15% volatility both Greeks are finite.
- Java hyperbolic functions match all 9,466 CORE-MATH reference values. Across these values and a separate grid,
  559 comparisons with macOS system math functions differed by one unit in the last place. Python matched the
  system library on all 39,469 evaluations. These counts describe the selected inputs on that platform.
- In `particleswarmoptimization.hpp` the built-in `DecreasingInertia` leaves the particle count uninitialized
  and never increments its iteration counter. Java follows the documented linear schedule. A separate C++
  implementation of that schedule reproduced the Java result.
- For `DateParser::parseFormatted`, Boost 1.92 supplies a signed long duration. QuantLib converts the duration
  to `Date::serial_type` (`int_fast32_t`) and adds it to 367. Failed extraction, positive infinity and negative
  infinity respectively give serials 365, 366 and 367 in the macOS reference build. The first two fail the
  range check. The Linux build uses 64 bits and rejects all three. For the first two the addition overflows
  a signed integer. Python matches the observed native builds, including the error text. Java uses the 32-bit
  reference for `Date.add(int)` on both platforms. Ordinary dates agree in the 233-input probe.
- The hybrid Heston–Hull–White process copies the forward time at construction. Setting the time on
  the rate process afterwards leaves the original value in the hybrid. The wrong-payoff probes now set
  expiry first. In the separate process probe the hybrid retains its initial 12 years when the rate
  process changes to five years. Both implementations agree.
- In v1.44.1 `Polynomial2DSpline::update` appends the new columns to the old ones. The update
  succeeds. The next evaluation rejects the enlarged section. Rebuild the spline to use new inputs.
- The pool keeps default keys when cleared. Reusing a random default model with a new basket
  appends simulated paths, but statistics read the first block. Use a fresh model for a new basket.
- The legacy dividend helpers share their price grid at the first rollback. Rescaling it twice
  affects delta and gamma. A separate-grid control gave American put delta -0.7283029525 instead
  of -0.6835669939 at the same price. These helpers have no direct v1.44.1 equivalent. Both ports
  retain the shared grid for compatibility.
- Explicit Gatheral pricing has a branch at volatility of variance 1e-5. C++ on macOS and Linux
  agrees at the cutoff but differs by 1.84036e-7 in price one binary64 step above it in the
  128-point Laguerre example (spot 100, strike 105, one year, rates expressed as discounts
  0.97 and 0.99, kappa 1.5, theta and initial variance 0.04, correlation -0.7). Both ports
  use exactly 256 evaluations. Rounding in the complex square root and logarithm accounts
  for the observed differences. The measurements keep the two formula branches separate.
- In v1.44.1 the digital Ibor, CMS and CMS spread leg constructors leave `nakedOption_`
  uninitialized. A Linux run omitted the underlying coupon in eight Ibor payments.
  Explicitly requesting the option alone reproduced all eight amounts. The probes now
  specify the flag even for rejected legs. Both ports include the underlying by default.
