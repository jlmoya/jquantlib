/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.basket;

import static org.jquantlib.testsuite.util.CppComparison.numbers;
import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.exoticoptions.AnalyticHolderExtensibleOptionEngine;
import org.jquantlib.experimental.exoticoptions.HimalayaOption;
import org.jquantlib.experimental.exoticoptions.MakeMCHimalayaEngine;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.HolderExtensibleOption;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.PseudoSqrt;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.montecarlo.LsmBasisSystem;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.basket.DengLiZhouBasketEngine;
import org.jquantlib.pricingengines.basket.MCAmericanBasketEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.processes.StochasticProcessArray;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateParser;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class EquityOptionProbeTest {

    private final SavedSettings saved = new SavedSettings();

    @After
    public void restore() {
        saved.close();
    }

    private static GeneralizedBlackScholesProcess process(final Date date, final DayCounter dc,
            final double spot, final double q, final double r, final double vol) {
        return new GeneralizedBlackScholesProcess(new Handle<Quote>(new SimpleQuote(spot)),
                new Handle<YieldTermStructure>(new FlatForward(date, q, dc)),
                new Handle<YieldTermStructure>(new FlatForward(date, r, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(date, new NullCalendar(), vol, dc)));
    }

    @Test
    public void holderExtensible() {
        final ReferenceReader ref = ReferenceReader.load("experimental/holder-extensible/holder_extensible_option");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = new Date(15, Month.January, 2026);
            new Settings().setEvaluationDate(today);
            final Option.Type type = Option.Type.valueOf(in.getString("option_type"));
            final HolderExtensibleOption option = new HolderExtensibleOption(type, in.getDouble("premium"),
                    today.add(in.getInt("days2")), in.getDouble("strike2"),
                    new PlainVanillaPayoff(type, in.getDouble("strike1")),
                    new EuropeanExercise(today.add(in.getInt("days1"))));
            option.setPricingEngine(new AnalyticHolderExtensibleOptionEngine(process(today, new Actual360(),
                    in.getDouble("S"), in.getDouble("q"), in.getDouble("r"), in.getDouble("vol"))));
            check.value(name, cpp.get("npv"), option::NPV);
        }
        check.assertNoDifference();
    }

    @Test
    public void dengLiZhou() {
        final ReferenceReader ref = ReferenceReader.load("pricingengines/basket/deng_li_zhou_basket_engine");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = DateParser.parseISO(in.getString("today"));
            new Settings().setEvaluationDate(today);
            final Date maturity = today.add(new Period(in.getInt("maturity_period_months"), TimeUnit.Months));
            final List<GeneralizedBlackScholesProcess> assets = new ArrayList<>();
            final double[] weights = numbers(in.getJSONArray("weights"));
            for (int i = 0; i < weights.length; ++i) {
                assets.add(process(today, new Actual365Fixed(), in.getJSONArray("underlyings").getDouble(i),
                        in.getJSONArray("q").getDouble(i), in.getDouble("r"),
                        in.getJSONArray("volatilities").getDouble(i)));
            }
            final Matrix rho;
            if (name.equals("vsPDE")) {
                rho = new Matrix(4, 4);
                for (int i = 0; i < 4; ++i) {
                    for (int j = 0; j < 4; ++j) {
                        rho.set(i, j, i == j ? 1.0 : JQuantMath.exp(-0.5 * Math.abs(i - j) - 0.02 * (i + j)));
                    }
                }
            } else {
                rho = new Matrix(new double[][] {
                        {1.0, 0.8, -0.2, 0.0}, {0.8, 1.0, 0.3, 0.3},
                        {-0.2, 0.3, 1.0, 0.0}, {0.0, 0.3, 0.0, 1.0}});
            }
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.valueOf(in.getString("option_type")),
                    in.getDouble("strike"));
            final BasketOption option = new BasketOption(new AverageBasketPayoff(payoff, weights),
                    new EuropeanExercise(maturity));
            option.setPricingEngine(new DengLiZhouBasketEngine(assets, rho));
            check.value(name, cpp.get("npv"), option::NPV);
        }
        check.assertNoDifference();
    }

    @Test
    public void americanMaxCalls() {
        final ReferenceReader ref = ReferenceReader.load("pricingengines/basket/mc_american_basket_engine");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = new Date(15, Month.May, 1998);
            new Settings().setEvaluationDate(today);
            final int n = in.getInt("numAssets");
            final Date start = n == 2 ? today.add(2) : today;
            final Date maturity = n == 2 ? new Date(16, Month.May, 2001) : today.add(in.getInt("T_years") * 360);
            final DayCounter dc = n == 2 ? new Actual365Fixed() : new Actual360();
            final List<StochasticProcess1D> assets = new ArrayList<>();
            final Matrix rho = new Matrix(n, n);
            for (int i = 0; i < n; ++i) {
                final double spot = in.getDouble(n == 2 ? "S0" : "S" + (i + 1));
                assets.add(process(start, dc, spot, in.getDouble("q"), in.getDouble("r"), in.getDouble("vol")));
                rho.set(i, i, 1.0);
                for (int j = 0; j < i; ++j) {
                    final double r = n == 2 ? 0.0 : in.getDouble("rho_" + (j + 1) + (i + 1));
                    rho.set(i, j, r);
                    rho.set(j, i, r);
                }
            }
            final BasketOption option = new BasketOption(
                    new MaxBasketPayoff(new PlainVanillaPayoff(Option.Type.Call, in.getDouble("K"))),
                    new AmericanExercise(start, maturity));
            option.setPricingEngine(new MCAmericanBasketEngine(new StochasticProcessArray(assets, rho),
                    in.getInt("timeSteps"), McSimulation.NULL_SAMPLES, false, in.getBoolean("antithetic"),
                    in.getInt("samples"), McSimulation.NULL_TOLERANCE, McSimulation.NULL_SAMPLES, in.getLong("seed"),
                    in.getInt("calibrationSamples"), in.getInt("polynomialOrder"),
                    LsmBasisSystem.PolynomialType.valueOf(in.getString("polynomialType"))));
            check.value(name, cpp.get("npv"), option::NPV);
            check.value(name + " error", cpp.get("errorEstimate"), option::errorEstimate);
        }
        check.assertNoDifference();
    }

    @Test
    public void himalayaPaths() {
        final ReferenceReader ref = ReferenceReader.load("methods/montecarlo/multipath_himalaya");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = DateParser.parseISO(in.getString("evaluation_date"));
            new Settings().setEvaluationDate(today);
            final DayCounter dc = new Actual360();
            final List<Date> dates = new ArrayList<>();
            final List<Double> times = new ArrayList<>();
            for (final double t : numbers(in.getJSONArray("fixing_times"))) {
                dates.add(today.add((int) (360 * t)));
                times.add(t);
            }
            final List<StochasticProcess1D> assets = List.of(
                    process(today, dc, 100, 0.01, 0.05, 0.30), process(today, dc, 110, 0.05, 0.05, 0.35),
                    process(today, dc, 90, 0.04, 0.05, 0.25), process(today, dc, 105, 0.03, 0.05, 0.20));
            final Matrix rho = new Matrix(new double[][] {
                    {1.0, 0.5, 0.3, 0.1}, {0.5, 1.0, 0.2, 0.4},
                    {0.3, 0.2, 1.0, 0.6}, {0.1, 0.4, 0.6, 1.0}});
            final StochasticProcessArray processes = new StochasticProcessArray(assets, rho);
            final long seed = in.getLong("seed");
            final var generator = PseudoRandom.makeSequenceGenerator(in.getInt("dimensions"), seed);
            final MultiPath path = new MultiPathGenerator<>(processes, new TimeGrid(times), generator, false)
                    .next().value();
            // The path owns its stream. Advance the independent diagnostic stream to the same first draw.
            generator.nextSequence();
            final double[] normals = generator.lastSequence().value();
            check.values("normals", cpp.get("path0_normals_consumed"), () -> normals);
            checkDraws(check, cpp, seed);
            checkShocks(check, cpp, rho, normals);
            final JSONArray paths = cpp.getJSONArray("path0_asset_values");
            assertEquals(paths.length(), path.assetNumber());
            for (int i = 0; i < path.assetNumber(); ++i) {
                final int asset = i;
                check.values("path " + i, paths.get(i), () -> path.get(asset).values());
            }
            check.values("final assets", cpp.get("path0_final_assets"),
                    () -> IntStream.range(0, path.assetNumber()).mapToDouble(i -> path.get(i).back()).toArray());
            final HimalayaOption option = new HimalayaOption(dates, in.getDouble("strike"));
            option.setPricingEngine(new MakeMCHimalayaEngine(processes)
                    .withSamples(in.getInt("fixed_samples")).withSeed(seed).value());
            check.value(name, cpp.get("npv_seed_86421_samples_1023"), option::NPV);
        }
        check.assertNoDifference();
    }

    private static void checkDraws(final ReferenceCheck check, final JSONObject cpp, final long seed) {
        final MersenneTwisterUniformRng integers = new MersenneTwisterUniformRng(seed);
        final MersenneTwisterUniformRng uniforms = new MersenneTwisterUniformRng(seed);
        final InverseCumulativeNormal inverse = new InverseCumulativeNormal();
        final JSONArray words = cpp.getJSONArray("mt_uint32_first20");
        final JSONArray draws = cpp.getJSONArray("mt_uniform_first20");
        final JSONArray normals = cpp.getJSONArray("mt_normal_first20");
        assertEquals(words.length(), draws.length());
        assertEquals(draws.length(), normals.length());
        for (int i = 0; i < words.length(); ++i) {
            assertEquals(words.getLong(i), integers.nextInt32());
            final double u = uniforms.nextReal();
            assertEquals(draws.getDouble(i), u, 0.0);
            check.value("normal " + i, normals.get(i), () -> inverse.op(u));
        }
    }

    private static void checkShocks(final ReferenceCheck check, final JSONObject cpp, final Matrix correlation,
            final double[] normals) {
        final Matrix root = PseudoSqrt.pseudoSqrt(correlation, PseudoSqrt.SalvagingAlgorithm.Spectral);
        final JSONArray rows = cpp.getJSONArray("sqrt_correlation_4x4");
        assertEquals(rows.length(), root.rows());
        for (int i = 0; i < rows.length(); ++i) {
            final int row = i;
            check.values("root " + i, rows.get(i),
                    () -> IntStream.range(0, root.columns()).mapToDouble(j -> root.get(row, j)).toArray());
        }
        final Array draws = new Array(normals);
        final JSONArray shocks = cpp.getJSONArray("path0_dz_per_step");
        assertEquals(shocks.length() * root.columns(), draws.size());
        for (int i = 0; i < shocks.length(); ++i) {
            final Array dz = root.mul(draws.range(i * root.columns(), (i + 1) * root.columns()));
            check.values("shock " + i, shocks.get(i),
                    () -> IntStream.range(0, dz.size()).mapToDouble(dz::get).toArray());
        }
    }
}
