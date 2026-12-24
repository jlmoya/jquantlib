# Slice d-math-models-vol: QuantLib v1.43 -> v1.44.1

Read-only analysis from diffs and port source. No build or test was run. "By reading" marks a conclusion about runtime behaviour that was not executed.

Paths
- J = /Users/josemoya/Projects/IdeaProjects/jquantlib/jquantlib/src/main/java/org/jquantlib
- JT = /Users/josemoya/Projects/IdeaProjects/jquantlib/jquantlib/src/test/java/org/jquantlib/testsuite
- JR = /Users/josemoya/Projects/IdeaProjects/jquantlib/migration-harness/references
- P = /Users/josemoya/Projects/PycharmProjects/pquantlib/pquantlib/src/pquantlib
- PT = /Users/josemoya/Projects/PycharmProjects/pquantlib/pquantlib/tests
- PR = /Users/josemoya/Projects/PycharmProjects/pquantlib/migration-harness/references
- C++ lines are at v1.44.1. PR numbers come from the earliest merge on each commit's ancestry path.

Counts: 91 ql files in the slice (3262+/477-) plus 13 named test files = 104. 54 ql files are refactor-only (list at the end). v1.44 -> v1.44.1 changes nothing in this slice, so targeting v1.44.1 equals v1.44 here.

## 1. Ziggurat wedge (PR #2722, merge a6e82a92b; contained in v1.44 and v1.44.1) - decision is due
C++ ql/math/randomnumbers/zigguratgaussianrng.hpp:111-114: `if (fiPlus1 + (fi - fiPlus1)*w < pdf(x)) return x;`
Old form was `fiPlus1 + (fi - fiPlus1*w)`.

Java, every place touched
- J/math/randomnumbers/ZigguratGaussianRng.java:250 old form. Javadoc :50-70 justifies keeping it: expired.
- Its ctor takes the concrete Xoshiro256StarStarUniformRng (non-final). testWedgeDrawIsAccepted scripts the RNG, so needs an interface or a test subclass.
- JT/math/randomnumbers/ZigguratGaussianTest.java: add the scripted test. Existing test is moment-based (1e7 draws, seed 42), expected to survive.
- No Java reference or probe contains ziggurat. Nothing to regenerate.

Python, every place touched
- P/math/randomnumbers/ziggurat_gaussian_rng.py:115 old form. Docstring :16-45 expired. Generator is a Protocol, so a scripted RNG works.
- PT/math/randomnumbers/test_ziggurat_gaussian_rng.py: exact draws test moves; add the scripted test.
- PR/v143/math/randomnumbers.json key `ziggurat_gaussian_rng` (seeds 1, 42, 123456789; 40 draws, after_10000, weight) must be regenerated against v1.44.1. Probe migration-harness/cpp/probes/v143_math_randomnumbers/probe.cpp:261-275, 658-663 needs no source change.

Not touched: experimental ZigguratRng (ql/experimental/math/zigguratrng.*, unchanged upstream) in either port, nor PR/cluster/w6d.json and PR/v143/experimental/latent.json.

Stale notes, jquantlib/docs/migration: v1.43-resume.md:39-53 and :132-143 (decision, now due); v1.43-pending.md:45, :199 and v1.43-progress.md:466, :519-540 (still say "provably unreachable"); upstream-1-ziggurat.md; upstream-verification.md.

## 2. Distributions and special functions
| Change (C++) | Java today | Python today |
|---|---|---|
| InverseCumulativeStudent uses a direct quantile, studenttdistribution.cpp:47-62 (c09e3f38f, #2650). y=0.5 gives 0; y near 1 gives QL_MAX_REAL; \|y\|<eps gives QL_MIN_REAL; other out-of-range fails; (n, accuracy, maxIterations) ctor deprecated | J/math/distributions/InverseCumulativeStudent.java Newton to 1e-6. Used by J/experimental/math/TCopulaPolicy.java. Needs a hand-written quantile (no Boost) | P/math/distributions/student_t_distribution.py:90-110 Newton to 1e-6. No other src user |
| InverseCumulativePoisson(0)=0, poissondistribution.hpp:123 (02e882616, #2805) | InverseCumulativePoisson.java:96 returns index-1 = -1. Users: PoissonPseudoRandom, BatesProcess | poisson_distribution.py deliberately returns 2^64-1. Users: rng_traits, inverse_cumulative_rng, bates_process |
| PeizerPrattMethod2Inversion without cancellation, binomialdistribution.hpp:136 (5e447e194, #2729) | BinomialDistribution.java:97-107 old. Users LeisenReimer, ExtendedLeisenReimer | binomial_distribution.py:105-119 old. Users binomial_tree, extended_binomial_tree, binomial_double_barrier_engine |
| BivariateCumulativeStudentDistribution validates n>0 and rho, bivariatestudenttdistribution.cpp:166-168 (c715c2f15, #2805) | BivariateCumulativeStudentDistribution.java:64 none | bivariate_student_t_distribution.py:180-182 none |
| NormalDistribution::derivative is 0 when density is 0, normaldistribution.hpp:309 (#2781) | NormalDistribution.java:131-132 no guard | normal_distribution.py:50-55 no guard |
| Maddock normal classes require sigma>0, normaldistribution.cpp:178, :192 | ok, via delegate | cumulative_normal_distribution.py:79 and inverse_cumulative_normal.py:217 have no check; the inverse returns +-inf at 0 and 1 where C++ throws |
| ErrorFunction tiny = 1e-300, errorfunction.cpp (2f7c4e331, #2799): erf is exactly +-1 for \|x\|>=6 | ErrorFunction.java:127 tiny = QL_EPSILON (used :244-246) | uses math.erf: already matches |
| modifiedBesselFunction_k integer order and large argument, modifiedbessel.cpp:102-220 (f05b0587e, #2800) | ModifiedBesselFunction.java:59-92 old quotient, real and complex | no module (scipy iv/ive at use sites) |

Adjacent, probably another slice: #2729 also adds to binomialtree.cpp and extendedbinomialtree.cpp `radicand >= 0` (additive EQP) and `0 < pu < 1` (Leisen-Reimer, Joshi4). Java AdditiveEQPBinomialTree.java:42 and LeisenReimer.java have neither; ExtendedLeisenReimer.java:98 and ExtendedJoshi4.java:97 use closed bounds. Python binomial_tree.py:253 has no radicand check.

Open Java defects that the new C++ tests expose (by reading)
- InverseCumulativeNormal.java:133-153: near 0 and 1 the tail path takes log(0), giving NaN instead of the QL_MIN_REAL / QL_MAX_REAL sentinels. Python returns the sentinels.
- MaddockInverseCumulativeNormal.java delegates to Acklam (1.15e-9 relative) and MaddockCumulativeNormal.java to the general CDF. testMaddockNormalDistributions wants 1e-12 relative and throws at 0 and 1.

References that move: PR/v143/math/distributions.json keys inverse_student, inverse_cumulative_poisson (x=0), peizer_pratt (tested EXACT). Possible last-digit moves: PR/v143/methods/lattices.json, PR/v143/pe/barriermc.json, cluster l3d and l5b. Tests: PT/math/distributions/test_student_t_distribution.py (the 0..1 range message too), test_poisson_distribution.py:67-76, test_binomial_distribution.py:71. Java: no reference for these; JT InverseCumulativePoissonTest and StudentDistributionTest need new cases.

## 3. Gaussian quadrature weights (22adea9a3 #2779, 6f1b14736 #2819)
gaussianorthogonalpolynomial.cpp:48, :74, :100, :194 add virtual logW; gaussianquadratures.cpp:55-90 uses logs when w(x) underflows or the weight is not finite.
- Java GaussianQuadrature.java:82 plain quotient; GaussianOrthogonalPolynomial.java has no logW.
- Python gaussian_quadrature.py:113-115 plain quotient; gaussian_orthogonal_polynomial.py Protocol :43 and base :56 have no log_w. Protocol implementers outside the hierarchy need a default.
Low orders are unchanged by construction. The 192 cap in gaussLaguerre stays.

## 4. FourierIntegration (f47635819 #2648; tanhSinh ea1ca12e7 #2823)
AnalyticHestonEngine::Integration moved to ql/math/integrals/fourierintegration.*, kept as a typedef. New tanhSinh(relTol=1e-8) at fourierintegration.cpp:187.
- Java nested class AnalyticHestonEngine.java:1141. Python class Integration, analytic_heston_engine.py:226. Neither has a standalone class or tanhSinh.
- Both TanhSinhIntegral ports take finite [a,b] only; the C++ call integrates over [0, max), which Boost treats as half-infinite.
- Open Java defects, pre-existing: expSinh throws "not yet ported" (AnalyticHestonEngine.java:1288, :1412, :1456) though math/integrals/ExpSinhIntegral.java exists; discreteSimpson (:1262) substitutes adaptive SimpsonIntegral and says DiscreteSimpsonIntegrator is unported, though math/integrals/DiscreteSimpsonIntegrator.java exists.

## 5. New: fractional Adams and rough Heston (#2648, #2708, #2709, #2758, #2761)
fractionaladams.hpp:54 FractionalAdams, :131 RiemannLiouvilleWeights; fractionalkernelapproximation.hpp:98; roughhestonmodel.hpp:43; analyticroughhestonengine.hpp:90 (Adams, Pade, Lifted; AP_Helper; caches). roughhestonmodel.cpp has 24 cases. Neither port has any of it. Adams is O(N^2) per node: Python run time is a risk.

## 6. New: CMA-ES (#2654, #2756)
cmaes.hpp:46 Cmaes with nested Configuration. Absent from J/math/optimization and P/math/optimization. testCMAES is tolerance-based. Bit parity depends on sort tie order and summation order.

## 7. HybridSimulatedAnnealing temperature stop (5f31dbc1a, #2783)
hybridsimulatedannealing.hpp:213 `all_of(T < endTemperature)`. Both ports deliberately copy the old bug: HybridSimulatedAnnealing.java:314-317, hybrid_simulated_annealing.py:194, :275-276. Runs whose schedule cools below the end temperature will stop sooner. No numeric reference pins this; PT test_hybrid_simulated_annealing.py:86 expects StationaryPoint or MaxIterations and may see None. Three new tests.

## 8. Farlie-Gumbel-Morgenstern copula RNG (a2c3eddc2, #2767)
farliegumbelmorgensterncopularng.hpp:65 `2*v2/(sqrt(b)+1-a)`. Java FarlieGumbelMorgensternCopulaRng.java:53 and Python farlie_gumbel_morgenstern_copula_rng.py:44 have `sqrt(b)-a`. No reference pins draws in either port. New FGM, Clayton and Frank sampling tests.

## 9. Models
- ExtendedCoxIngersollRoss observes its curve (499585069, #2663). Java ExtendedCoxIngersollRoss.java:60-64 does not: needed. Python extended_cox_ingersoll_ross.py:182 already registers, and CalibratedModel.update (models/model.py:285-288) rebuilds phi: matches. Port the relink test.
- Gaussian1dModel::compoundedRate, gaussian1dmodel.cpp:55 (#2655). Missing in Gaussian1dModel.java and gaussian1d_model.py. Java coupon has valueDates :284, interestDates :288, applyObservationShift :300. Python coupon has value_dates :168 and interest_dates :174 but no observation-shift support. Nine new gsr tests also need the Gaussian1d swaption engine work in another slice.
- hestonprocess.cpp now calls ExponentialIntegral::Si (#2823): same approximation, possible ulp moves. Java HestonHelpers.java:257 has its own copy: matches. Python has no Broadie-Kaya schemes (heston_process.py:40-44): not applicable. testKahlJaeckelCase adds two low-discrepancy Broadie-Kaya variants; Java already omits that family (HestonModelTest.java:1042).

## 10. Volatility term structures
- SmileSection digital and density gaps (35e274bc2, #2768), smilesection.cpp:99, :112. Digital changes above strike 1e5; density above strike 100. Java SmileSection.java:239-245, :269-274; Python smile_section.py:265-286, :323-340: both fixed gap. Reaches equity uses, mainly the RND calculator.
- SmileSectionRNDCalculator rewrite (ecef10a40, #2772), smilesectionrndcalculator.cpp:87-256; nStd default 5 -> 8. Java SmileSectionRNDCalculator.java:75-215 and Python smile_section_rnd_calculator.py old algorithm. Moves JR/methods/v143_smilesection_rnd.json, JR/pricingengines/v143_spread_engines.json (copula engine), PR/v143/smilesection/rnd.json, PR/v143/spread/engines.json. Test tolerance derivations assume the old fixed gaps. Java deviation: testGridEndpoints pins the old grid.
- Constant CPI and YoY volatilities observe their quote (4f9239da7, #2747). Java ConstantYoYOptionletVolatility already registers (addObserver in the handle ctor); Java ConstantCPIVolatility does not. Python constant_cpi_volatility.py and constant_yoy_optionlet_volatility.py do not.
- ExtendedBlackVarianceSurface (13381bd90, 6a6e79188, #2793). Already right in both: Java setVariances (zero column per strike, correct stride and bound), Python :134-148. Update the Java comment and the Python docstring that describe a C++ bug; port testVariancesAtNodes. Probe cluster_w6b should be re-run, since v1.43 C++ read out of bounds.
- OptionletStripper, 1, 2 (#2705), optionletstripper.cpp:45-207, optionletstripper1.cpp:69-123, optionletstripper2.cpp:147. New paymentLag, overnight legs, engine by volatility type, new spread bracket, no off-by-one.
  - Java OptionletStripper.java, 1 and 2: no paymentLag. Stripper2 always uses BlackCapFloorEngine without displacement, even for Normal; `i <= leg.size()`; bracket [-0.1, 0.1].
  - Python optionlet_stripper.py, _1, _2: no payment lag, hand-built leg on index.tenor() that ignores optionlet_frequency for overnight indices, keeps the first caplet, scipy brentq; Stripper2 already bounds rows with `i < length`, honours vol type, but uses a proxy ATM strike.
  - References: PR/v143/ts/optionletstripper.json (guards overnight tenors, stripper2 row_widths, spreads_vol, possibly Ibor dates); Java test expectations only (no reference). 12 new tests, one removed.
  - Depends on overnight coupon and Black overnight pricer work. Java has no Black overnight pricer; Python has one.
- XabrSwaptionVolatilityCube (#2656, #2753, #2828), sabrswaptionvolatilitycube.hpp:206, :411, :976, :1071.
  - singlePassCalibration: new. Normal vols now interpolate spreads at equal strike spread even in two-pass mode. Non-discrete ATM surface with isAtmCalibrated now throws. recalibration calls calculate() first.
  - Java SabrSwaptionVolatilityCube.java: moneyness ratio always (spreadVolInterpolation); returns silently on a non-discrete surface (fillVolatilityCube); recalibration(double[]) :575 uses marketVolCube_ before calculate(), a null pointer if the cube was never read. ZabrSwaptionVolatilityCube.java:473, :580-585 is a separate copy with the same two behaviours and no recalibration. NoArbSabr subclass inherits.
  - Python xabr_swaption_volatility_cube.py: the ATM-calibrated dense branch, recalibration and error-tolerance guards were never ported (module docstring). The Normal change therefore does not apply yet; the dense branch, single pass and recalibration are missing features.
- CmsMarketCalibration (4b2555615, #2828), cmsmarketcalibration.cpp:217, :291, :515-570.
  - Java CmsMarketCalibration.java copies all the old index bugs: ObjectiveFunction3 reads nSwapLengths + nSwapTenors; ObjectiveFunction6 requires 3n, so the free-reversion parametric mode cannot start; computeParametric loops to nParams, which runs off the 3-row guess for two or more tenors (by reading). No Java test calls computeParametric.
  - Python cms_market_calibration.py only runs a caller-supplied residual function: none of the three C++ calibrations exists, and it cannot without cube recalibration.

## 11. New C++ test cases to port
distributions 12, copulas 3, optimizers 4, gsr 9, optionletstripper 12 (1 removed), swaptionvolatilitycube 2, riskneutraldensitycalculator 4, interpolatedsmilesection 3, extendedblackvariancesurface 1, zigguratgaussian 1, gaussianquadratures 2, functions 2, roughhestonmodel 24, plus shortratemodels 1, inflationvolatility 1, cms 2. hestonmodel adds a tanh-sinh check. array, blackvolsurfacedelta, markovfunctional and piecewiseblackvariancesurface: no numeric change.

## 12. Refactor-only ql files (54)
abcdmathfunction.hpp; alimikhailhaq-, farliegumbelmorgenstern-, gumbel-, plackettcopula.hpp; bivariatenormal-, bivariatestudentt-, chisquare-, gammadistribution.hpp; integrals Makefile.am, all.hpp, gausslaguerrecosinepolynomial.hpp, momentbasedgaussianpolynomial.hpp, tanhsinhintegral.hpp; flatextrapolation2d.hpp; loginterpolation.hpp; getcovariance.hpp; ode Makefile.am, all.hpp; optimization Makefile.am, all.hpp, bfgs.hpp, leastsquare.hpp, lmdif.cpp, simplex.hpp; haltonrsg, inversecumulativersg, randomizedlds, randomsequencegenerator, sobolrsg .hpp; discrepancystatistics.hpp, sequencestatistics.hpp; calibrationhelper.hpp; equity Makefile.am, all.hpp; expcorrelations.hpp, alphafinder.cpp, fwdtocotswapadapter.hpp, pseudorootfacade.hpp, vegabumpcluster.hpp; model.hpp; coxingersollross.hpp, hullwhite.hpp, vasicek.hpp; garmanklass.hpp; hestonprocess.cpp; volatility/abcd.hpp; blackvolsurfacedelta.cpp, .hpp; blackvoltermstructure.hpp; gaussian1dsmilesection.cpp; smilesectionutils.hpp; cmsmarket.cpp; swaptionvolcube.hpp.

## 13. Not checked
- Nothing was compiled or run in C++, Java or Python. Which references move is inferred from code, not measured.
- PR numbers are inferred from ancestry; those for the rough Heston follow-ups come from commit subjects.
- The full list of Java and Python references that could move by one ulp from the erf, Peizer-Pratt and Si changes was not enumerated.
- AnalyticRoughHestonEngine numerics were read, not re-derived.
- Gaussian1d swaption engines, overnight coupons and pricers, and MakeCapFloor/MakeCms belong to other slices and were not analysed.
