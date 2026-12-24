# c-engines: QuantLib v1.43 -> v1.44.1, pricing engines / methods / experimental (minus fx, termstructures, credit, callablebonds, rough Heston)

Static reading only. No build, test or probe was run. J = jquantlib/src/main/java/org/jquantlib, P = pquantlib/src/pquantlib,
JT = jquantlib/src/test/java/org/jquantlib/testsuite. C++ lines are v1.44.1. v1.44 -> v1.44.1 does not touch this slice.

Files in slice: 147 (ql/). About 116 are refactor-only (make_shared, std::optional/any, explicit ctors, const-ref accessors,
OpenMP threshold, copy avoidance, line wrapping). About 31 carry the changes below.

## A. Behaviour changes to port

| # | C++ | PR | Java today | Python today |
|---|---|---|---|---|
| 1 | blackformula.cpp:293-319 RS approximation: C floored at 0; sqrtDiff returns 0 when gamma not finite | 2835 | needed: J/pricingengines/BlackFormula.java:1131-1175 | needed: P/termstructures/volatility/equity_fx/andreasen_huge_volatility_adapter.py:128,137-149 |
| 2 | blackformula.cpp:534 Li-RS returns 0 when cs == 0 (after in-out duality) | 2838 | needed: BlackFormula.java:497-551 | needed: same adapter file, after :229-234 |
| 3 | blackformula.cpp:611 blackFormulaAssetItmProbability at stdDev 0: sign fix | 2829 | needed: BlackFormula.java:659-685; feeds BlackCapFloorEngine.java:208,230 | function absent; see D4 |
| 4 | blackformula.cpp:962-975 bachelier asset ITM at stdDev 0: 1/0, not max(d,0) | 2829 | needed: BlackFormula.java:1108-1119; feeds BachelierCapFloorEngine.java:147,165 | function absent |
| 5 | blackformula.cpp:919 bachelier implied vol: close_enough(price, intrinsic) | 2792 | needed: BlackFormula.java:907-940 | needed: P/pricingengines/black_formula.py:491-530 (uses math.isclose, not 42-ulp close_enough) |
| 6 | americanpayoffathit.cpp:26-37,82-84,97-101,110-112,154-168 N(-d) direct; overflow taken in logs | 2815 | needed: J/pricingengines/AmericanPayoffAtHit.java:110,112,144-145 | needed: P/pricingengines/american_payoff_at_hit.py:129,131,162-163 (math.pow raises OverflowError) |
| 7 | analyticbinarybarrierengine.cpp:34,219-221 same treatment | 2816 | needed: J/pricingengines/barrier/AnalyticBinaryBarrierEngine.java:151,157-169 | needed: P/pricingengines/barrier/analytic_binary_barrier_engine.py:213,219-229 |
| 8 | baroneadesiwhaleyengine.cpp:73-76,175-211 | 2755, 2739 | needed: J/pricingengines/vanilla/BaroneAdesiWhaleyApproximationEngine.java:125-127,213 | needed: P/pricingengines/vanilla/barone_adesi_whaley_engine.py:104-107,204,230-260 |
| 9 | juquadraticengine.cpp:83-89,117-119,154-190,215-222 | 2755, 2739, 2812 | needed: JuQuadraticApproximationEngine.java:120,156-197 | needed: ju_quadratic_engine.py:114,150-212 |
| 10 | bjerksundstenslandengine.cpp:192-205,264,331,363-377 limit at beta==1 | 2814 | needed: BjerksundStenslandApproximationEngine.java:383-390,442,492,520+ | needed: bjerksund_stensland_engine.py:433-441,500,558,616-630 (ZeroDivisionError) |
| 11 | qdplusamericanengine.cpp:198 floor at payoff(S), QD+ and QdFp | 2813 | needed: QdPutCallParityEngine.java:90 | needed: qd_plus_american_engine.py:440,444 |
| 12 | binomialengine.hpp:138-176 greeks absent when nodes collapse | 2811 | needed, see D3 | needed: binomial_engine.py:209-228 (ZeroDivisionError) |
| 13 | binomialtree.cpp:56-60,115,157; extendedbinomialtree.cpp:72-77,179,254 | 2729 | needed: J/methods/lattices/{AdditiveEQPBinomialTree:42,LeisenReimer:51-54,Joshi4:51-54}.java, J/experimental/lattices/Extended{AdditiveEQPBinomialTree:64,74,LeisenReimer:98-99,Joshi4:97-98}.java | needed: P/methods/lattices/binomial_tree.py:254,400-415,447-460; P/experimental/lattices/extended_binomial_tree.py:177,183,282,333 |
| 14 | fdblackscholes:157, fdcir:70,111, fdheston:120 "non-striked payoff given" | 2825 | needed: raw casts (ClassCastException) at FdBlackScholesVanillaEngine.java:270, FdCIRVanillaEngine.java:131,168, FdHestonVanillaEngine.java:187 | BS and CIR match; fd_heston_vanilla_engine.py:241 has another message |
| 15 | gaussian1djamshidianswaptionengine.cpp:84-167 nominal at floating accrual end, payment-lag par adjustment | 2655 | needed: Gaussian1dJamshidianSwaptionEngine.java:158,179,200-212 | needed: gaussian1d_jamshidian_swaption_engine.py:127,159 |
| 16 | gaussian1dswaptionengine.cpp:58-66,119,274; gaussian1dnonstandardswaptionengine.cpp:36-91,174-412 compounded overnight coupons via Gaussian1dModel::compoundedRate (gaussian1dmodel.cpp:55-80) | 2655 | needed: Gaussian1dSwaptionEngine.java:444, Gaussian1dNonstandardSwaptionEngine.java:386,509; no compoundedRate. Java Swaption carries an OIS in args.ois, not args.swap | needed: gaussian1d_swaption_engine.py:270, gaussian1d_nonstandard_swaption_engine.py:240,340; no compounded_rate; OvernightIndexedCoupon has no observation shift or fixing lag |
| 17 | smilesectionrndcalculator.{cpp,hpp} rewritten, default nStd 5 -> 8 | 2772 | needed: SmileSectionRNDCalculator.java:62-188 | needed: smile_section_rnd_calculator.py:86-214 |
| 18 | farliegumbelmorgensterncopularng.hpp:65 | 2767 | needed: FarlieGumbelMorgensternCopulaRng.java:53 | needed: farlie_gumbel_morgenstern_copula_rng.py:44 |
| 19 | hybridsimulatedannealing.hpp:213 temperature termination | 2783 | needed: HybridSimulatedAnnealing.java:314-317 | needed: hybrid_simulated_annealing.py:270-277 |
| 20 | discretizedconvertible.cpp:44-50 | 2702 | matches: list already filtered in ConvertibleBondOption.java:141-147, DiscretizedConvertible.java:99-107 | needed: discretized_convertible.py:82-90. Inspector only, no price effect |
| 21 | perturbativebarrieroptionengine.cpp:1516 ctor args npoint, npoint2 | - | needed: PerturbativeBarrierOptionEngine.java:103-107,1022-1023 | needed: perturbative_barrier_option_engine.py:1013-1014,1159 |
| 22 | commoditytype.hpp:46 header now (name, code), as the .cpp always was | 2742 | needed: CommodityType.java:61 is (code, name) | matches: commodity_type.py:46 |
| 23 | triplebandlinearop.cpp:283 first pivot checked before inversion | 2677 | needed: TripleBandLinearOp.java:292-293 | needed: triple_band_linear_op.py solve_splitting, first pivot |
| 24 | AnalyticHestonEngine::Integration is now FourierIntegration, plus tanhSinh | - | needed: AnalyticHestonEngine.java:1141-1288 has no tanhSinh | needed: analytic_heston_engine.py:226-361 has no tanh_sinh |

Notes
- 8, 9: early exercise is never optimal for calls when dDisc >= 1 and dDisc >= rDisc, and for puts when rDisc >= 1 and rDisc >= dDisc.
  A call with negative q but still more negative r therefore no longer takes the European arm. variance < QL_EPSILON gives max(European, intrinsic).
- 6: at variance exactly 0 with r == q the value stays NaN upstream (the log branch needs variance >= QL_EPSILON).
- 15: no change for a swap whose last fixed payment date equals the floating accrual end, up to the split of the last cashflow into two options.
- 24: the moved integration code was diffed and is otherwise identical.

## B. Already matching / stale notes
- ExtendedBlackVarianceSurface::setVariances (extendedblackvariancesurface.cpp:56-82, PR 2793): both ports already do the right thing
  (J/experimental/volatility/ExtendedBlackVarianceSurface.java:129-145; P/experimental/volatility/extended_black_variance_surface.py:134-148).
  The Java comment at :134-138 and the Python docstring at :16-27 ("C++ is broken") go stale. The upstream test (new file) can now be ported and probed.
- HybridSimulatedAnnealing comments in both ports describe the old bug as intended parity; they go with item 19.

## C. No port work, or optional
- JamshidianSwaptionEngine (PR 2664): discount ratios precomputed; same mathematics, rounding-level differences only.
- PerturbativeBarrierOptionEngine arithmetic: sqrt for pow, constants hoisted; rounding-level only.
- MakeVanillaSwap call style in cvaswapengine.cpp and haganirregularswaptionengine.cpp: API change belongs to the instruments slice.

## D. Pre-existing port defects found on the way (wrong against v1.43 too; not in the v1.43 handoff notes that were grepped)
1. Java JuQuadraticApproximationEngine.java delta/gamma (after :199): uses d1_Sk instead of d1_S, an extra phi on the gamma leading term,
   lambda*(1-lambda) instead of lambda*(lambda-1), and no delta=phi / gamma=0 in the immediate-exercise branch.
   v1.43 juquadraticengine.cpp:158-177 is right. Java testJu checks NPV only.
2. Java BaroneAdesiWhaleyApproximationEngine.java:137-139 falls back to K = 0.0 at rDisc == 1, and :247 has no fallback at all (0/0).
   v1.43 baroneadesiwhaleyengine.cpp:83,205 uses 2/variance when close(rDisc, 1, 1000).
3. Java BinomialVanillaEngine.java:197-204 computes one-sided (Odegaard) delta and gamma. v1.43 already uses Hull's central differences.
   The existing consistency test passes because its tolerance is wide enough. Item 12 has to be applied on top of the Hull form.
4. Python black_capfloor_engine.py:125,239 publishes optionletsDelta as a list of zeros that is never filled.
   C++ fills it from blackFormulaAssetItmProbability, which Python does not have.
5. Java blackFormulaImpliedStdDevLiRS (BlackFormula.java:497-551): seeds from Corrado-Miller instead of RS, applies the displacement in another
   order, and uses Acklam instead of Maddock for the inverse normal.
6. Java base LeisenReimer and Joshi4 have no "strike must be positive" check (v1.43 has it).

## E. References and tests likely to move
Python (migration-harness/references):
- v143/pe/american.json: baw_rejects_negative_rate, baw_call_zero_vol and baw_put_zero_vol pin a throw and should return values; ju_* move at rounding
  level; hit_*_call_* move at rounding level; deep-ITM ju cases may hit the floor.
- v143/pe/qdfp.json: only cases priced below intrinsic. v143/smilesection/rnd.json: most cdf/invcdf/grid entries, and the default nStd.
- v143/ts/andreasenhuge.json li_rs: only if an entry sits at intrinsic. v143/methods/lattices.json and v143/pe/barriermc.json: only if a
  sweep point trips a new guard. GaussianCopulaSpreadEngine expectations (test_spread_engines_v143.py) move with item 17.
Java:
- methods/v143_smilesection_rnd.json; pricingengines/swaption/gaussian1djamshidianswaptionengine.json; pricingengines/bachelier-impl/bachelier_implied_vol.json
  (intrinsic points only); experimental/perturbative_barrier_engine.json (rounding); SpreadEnginesV143Test expectations.
- pricingengines/exchange/analytic_american_margrabe_engine.json only if a case has beta near 1.
FGM and hybrid annealing tests in both ports check structure or loose bounds, not C++ draws, so they will not detect items 18 and 19: new probes are needed.

## F. Upstream tests to port
- americanoption: testBaroneAdesiWhaleyValuesAtNonPositiveRate, testJuValuesAtZeroRate, testBaroneAdesiWhaleyAndJuAtLowVolatility, testJuNotBelowExerciseValue,
  testBjerksundStenslandAtUnitBeta, testQdEnginesNotBelowExerciseValue; changed testBaroneAdesiWhaleyNegativeRates and Bjerksund greeks tests.
- blackformula: testItmProbabilitiesWithZeroVolatility, testBachelierImpliedVolAtIntrinsic, testDeepInTheMoneyPricesNotBelowIntrinsic,
  testImpliedStdDevApproximationRSStaysFinite, testImpliedStdDevLiRSAtIntrinsic.
- binaryoption testCashOrNothingLowVolatility; digitaloption testCashAtHitOrNothingAmericanLowVolatility.
- europeanoption: testFarOutOfTheMoneyBinomialEngines, testLargeDriftBinomialEngines, testBinomialGreeksWithCoincidentNodes, testFdEnginesWithNonStrikedPayoff.
- basketoption testGaussianCopulaSpreadEngineParityAcrossVols; four new riskneutraldensitycalculator SmileSectionRND tests.
- gsr: nine new Ibor/SOFR swaption tests. copulas (new file): FGM, Clayton, Frank. optimizers: three hybrid annealing tests (testCMAES is another slice).
- convertiblebonds testDividendsSpanningSettlementDate; extendedblackvariancesurface (new file); commodityunitofmeasure testCommodityType;
  barrieroption perturbative split by order.
- hestonmodel testKahlJaeckelCase now also runs QMC with the trapezoidal and Lobatto Broadie-Kaya schemes, and testAllIntegrationMethods adds tanhSinh.
- swaption, markovfunctional, bermudanswaption: builder call style, plus testMakeSwaptionFixingDateNominal (instruments slice).

## G. Dependencies on other slices
- Item 17 needs the new SmileSection digital/density gap floors (ql/termstructures/volatility/smilesection.cpp).
- Item 16 needs Gaussian1dModel::compoundedRate (models), and in Python the overnight coupon's observation shift and lookback.
- Item 24 is needed by the rough Heston engine.
- ql/processes/hestonprocess.cpp drops its private Si() for ExponentialIntegral::Si (processes slice); the hestonmodel test change exercises it.
- Items 1, 2 affect AndreasenHugeVolatilityAdapter (J line 58). Item 5 affects the normal-vol path of OptionletStripper1 (J line 217).
- Item 10 flows into AnalyticAmericanMargrabeEngine; item 17 into GaussianCopulaSpreadEngine.

## H. Not checked
- Nothing was built or run: every "references move" entry is a prediction from reading, not a measured difference.
- Whether each existing reference case actually lands in a changed branch (Ju floor, Li-RS cs == 0, tree guards, beta near 1).
- BinomialVanillaEngine Java vs C++ greeks were compared by formula only; the size of the difference was not measured.
- The new GSR test bodies were listed by name, not read. The hidden cost of the Java OIS underlying in the Gaussian1d engines was not scoped.
- PR numbers were derived from the first merge commit after each fix; items marked "-" have no number.
