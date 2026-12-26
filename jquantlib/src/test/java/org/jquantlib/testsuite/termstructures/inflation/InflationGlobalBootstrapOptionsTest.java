/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.inflation;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.PiecewiseYoYInflationCurve;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.yieldcurves.AdditionalBootstrapVariables;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SimpleQuoteVariables;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Inflation curves solved for as a whole with everything that a {@link GlobalBootstrap} can be given. Reference:
 * {@code migration-harness/cpp/probes/termstructures/inflation/inflation_global_bootstrap_options_probe.cpp}.
 */
public class InflationGlobalBootstrapOptionsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/inflation/inflation_global_bootstrap_options");

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date BASE = new Date(1, Month.July, 2015);
    private static final double ACCURACY = 1.0e-11;
    private static final int[] YEARS = {1, 2, 5, 10};
    private static final double[] RATES = {0.012, 0.016, 0.021, 0.024};
    private static final double NONE = Constants.NULL_REAL;

    private final ReferenceCheck check = new ReferenceCheck();
    private final List<SimpleQuote> quotes = new ArrayList<>();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static Date years(final int n) {
        return TODAY.add(new Period(n, TimeUnit.Years));
    }

    /** Levenberg-Marquardt that keeps the point each minimization starts from. */
    private static final class Recorder extends OptimizationMethod {
        private final LevenbergMarquardt lm = new LevenbergMarquardt(ACCURACY, ACCURACY, ACCURACY);
        private final List<Array> guesses = new ArrayList<>();

        @Override
        public EndCriteria.Type minimize(final Problem p, final EndCriteria endCriteria) {
            guesses.add(p.currentValue().clone());
            return lm.minimize(p, endCriteria);
        }
    }

    /** Quotes the mean of the rate at its pillar and one year earlier, plus a spread. */
    private static final class MeanRateHelper<TS extends InflationTermStructure> extends BootstrapHelper<TS> {

        private final Quote spread;

        MeanRateHelper(final Handle<Quote> quote, final Date pillar, final Quote spread) {
            super(quote);
            this.spread = spread;
            earliestDate = TODAY.clone();
            latestDate = maturityDate = pillarDate = pillar;
            latestRelevantDate = pillar.add(40);
        }

        private double rate(final Date d) {
            return termStructure instanceof final ZeroInflationTermStructure zero ? zero.zeroRate(d, true)
                    : ((YoYInflationTermStructure) (Object) termStructure).yoyRate(d, true);
        }

        @Override
        public double impliedQuote() {
            return 0.5 * (rate(pillarDate) + rate(pillarDate.sub(new Period(1, TimeUnit.Years))))
                    + (spread == null ? 0.0 : spread.value());
        }
    }

    /** What the test reads from a curve. */
    private record Curve(Supplier<double[]> data, Supplier<Date[]> dates, Supplier<double[]> times,
            Supplier<Date> maxDate) {
    }

    private Curve zero(final List<BootstrapHelper<?>> helpers, final GlobalBootstrap<PiecewiseYieldCurve> bootstrap) {
        final List<BootstrapHelper<ZeroInflationTermStructure>> h = new ArrayList<>();
        helpers.forEach(x -> h.add(cast(x)));
        final PiecewiseZeroInflationCurve<Linear> c = new PiecewiseZeroInflationCurve<>(Linear.class, TODAY, BASE,
                Frequency.Monthly, new Actual365Fixed(), h, ACCURACY, bootstrap);
        return new Curve(c::data, c::dates, c::times, c::maxDate);
    }

    private Curve yoy(final List<BootstrapHelper<?>> helpers, final GlobalBootstrap<PiecewiseYieldCurve> bootstrap) {
        final List<BootstrapHelper<YoYInflationTermStructure>> h = new ArrayList<>();
        helpers.forEach(x -> h.add(cast(x)));
        final PiecewiseYoYInflationCurve<Linear> c = new PiecewiseYoYInflationCurve<>(Linear.class, TODAY, BASE, 0.011,
                Frequency.Monthly, new Actual365Fixed(), h, null, ACCURACY, null, bootstrap);
        return new Curve(c::data, c::dates, c::times, c::maxDate);
    }

    @SuppressWarnings("unchecked")
    private static <TS extends InflationTermStructure> BootstrapHelper<TS> cast(final BootstrapHelper<?> helper) {
        return (BootstrapHelper<TS>) helper;
    }

    private BootstrapHelper<?> helper(final double rate, final Date pillar, final Quote spread) {
        quotes.add(new SimpleQuote(rate));
        return new MeanRateHelper<>(new Handle<Quote>(quotes.get(quotes.size() - 1)), pillar, spread);
    }

    private BootstrapHelper<?> helper(final double rate, final Date pillar) {
        return helper(rate, pillar, null);
    }

    private List<BootstrapHelper<?>> helpers() {
        quotes.clear();
        final List<BootstrapHelper<?>> h = new ArrayList<>();
        for (int i = 0; i < YEARS.length; ++i) {
            h.add(helper(RATES[i], years(YEARS[i])));
        }
        return h;
    }

    /** Two helpers on one pillar, and one that has expired. */
    private List<BootstrapHelper<?>> crowded() {
        final List<BootstrapHelper<?>> h = helpers();
        h.add(helper(0.018, years(2)));
        h.add(helper(0.018, BASE.sub(10)));
        return h;
    }

    private static Array slopes(final double[] t, final double[] x) {
        final Array p = new Array(x.length - 2);
        for (int i = 0; i < p.size(); ++i) {
            p.set(i, 0.1 * ((x[i + 2] - x[i + 1]) / (t[i + 2] - t[i + 1]) - (x[i + 1] - x[i]) / (t[i + 1] - t[i])));
        }
        return p;
    }

    private static List<Date> dates() {
        return List.of(years(7), BASE.sub(100), years(3), years(2), BASE, years(12));
    }

    private static Array level(final double[] t, final double[] x) {
        final Array g = new Array(t.length - 1);
        for (int i = 0; i < g.size(); ++i) {
            g.set(i, x.length == 0 ? 0.01 + 0.001 * t[i + 1] : x[i + 1] + 0.0005);
        }
        return g;
    }

    /** The arguments of a bootstrap that the cases use, all optional. */
    private static final class Options {
        private double accuracy = NONE;
        private EndCriteria endCriteria;
        private double[] weights;
        private List<BootstrapHelper<?>> helpers;
        private GlobalBootstrap.AdditionalDatesProvider dates;
        private GlobalBootstrap.AdditionalPenalties penalties;
        private AdditionalBootstrapVariables variables;
        private GlobalBootstrap.InitialGuess guess;

        private GlobalBootstrap<PiecewiseYieldCurve> bootstrap(final OptimizationMethod optimizer) {
            return new GlobalBootstrap<>(PiecewiseZeroInflationCurve.class, accuracy, optimizer, endCriteria, weights,
                    helpers, dates, penalties, variables, guess);
        }
    }

    private void run(final String name, final boolean recorded, final List<BootstrapHelper<?>> helpers,
            final Options options, final Quote solved) {
        final JSONArray steps = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        final Recorder recorder = new Recorder();
        final Function<GlobalBootstrap<PiecewiseYieldCurve>, Curve> make =
                b -> name.startsWith("zero") ? zero(helpers, b) : yoy(helpers, b);
        if (steps.get(0) instanceof final String cpp) {
            check.error(name, cpp.substring("error: ".length()),
                    () -> make.apply(options.bootstrap(recorder)).data().get());
            return;
        }
        final Curve curve = make.apply(options.bootstrap(recorded ? recorder : null));
        final double[] shifts = {0.0, 0.003, -0.004};
        assertEquals(name, shifts.length, steps.length());
        for (int i = 0; i < shifts.length; ++i) {
            final String step = name + ", step " + i;
            final JSONObject cpp = steps.getJSONObject(i);
            for (final SimpleQuote q : quotes) {
                q.setValue(q.value() + shifts[i]);
            }
            check.values(step + ", data", cpp.get("data"), curve.data());
            check.dates(step + ", dates", cpp.get("dates"), () -> Arrays.asList(curve.dates().get()));
            check.values(step + ", times", cpp.get("times"), curve.times());
            check.date(step + ", last date", cpp.get("max_date"), curve.maxDate());
            check.same(step + ", bootstraps", cpp.get("bootstraps"), recorder.guesses::size);
            if (recorded) {
                check.values(step + ", guess", cpp.get("guess"), () -> {
                    final Array g = recorder.guesses.get(recorder.guesses.size() - 1);
                    final double[] values = new double[g.size()];
                    Arrays.setAll(values, g::get);
                    return values;
                });
            }
            if (solved != null) {
                check.value(step + ", variable", cpp.get("solved"), solved::value);
            }
        }
    }

    private void run(final String name, final List<BootstrapHelper<?>> helpers, final Options options) {
        run(name, true, helpers, options, null);
    }

    private void all(final String curve) {
        run(curve + "/defaults", false, helpers(), new Options(), null);
        run(curve + "/recorded", helpers(), new Options());

        final Options loose = new Options();
        loose.accuracy = 1.0e-3;
        run(curve + "/accuracy", false, crowded(), loose, null);
        run(curve + "/shared pillar", crowded(), new Options());

        final Options weights = new Options();
        weights.weights = new double[] {1.0, 3.0, 0.5, 2.0, 1.0, 7.0};
        run(curve + "/weights", crowded(), weights);

        final Options guess = new Options();
        guess.guess = InflationGlobalBootstrapOptionsTest::level;
        run(curve + "/first guess", helpers(), guess);

        final Options penalties = new Options();
        penalties.dates = InflationGlobalBootstrapOptionsTest::dates;
        penalties.penalties = InflationGlobalBootstrapOptionsTest::slopes;
        run(curve + "/additional dates and penalties", helpers(), penalties);

        additionalHelpers(curve);
        additionalVariable(curve);
        refusals(curve);
    }

    private void additionalHelpers(final String curve) {
        final List<BootstrapHelper<?>> h = helpers();
        final List<BootstrapHelper<?>> more = List.of(helper(0.0235, years(8)), helper(0.025, years(11)),
                helper(0.02, BASE.sub(5)));
        final Options options = new Options();
        options.helpers = more;
        options.dates = InflationGlobalBootstrapOptionsTest::dates;
        options.weights = new double[] {1.0, 2.0, 3.0, 4.0};
        options.guess = InflationGlobalBootstrapOptionsTest::level;
        options.penalties = (t, x) -> {
            final Array s = slopes(t, x);
            final Array p = new Array(s.size() + 2);
            for (int i = 0; i < s.size(); ++i) {
                p.set(i, s.get(i));
            }
            p.set(s.size(), more.get(0).quoteError());
            p.set(s.size() + 1, 2.0 * more.get(1).quoteError());
            return p;
        };
        run(curve + "/additional helpers", h, options);
    }

    private void additionalVariable(final String curve) {
        final SimpleQuote spread = new SimpleQuote(0.0);
        final List<BootstrapHelper<?>> h = helpers();
        h.add(helper(0.0215, years(5), spread));
        final Options options = new Options();
        options.variables = new SimpleQuoteVariables(List.of(spread), List.of(0.001), List.of(-0.01));
        run(curve + "/additional variable", true, h, options, spread);
    }

    private void refusals(final String curve) {
        final Options two = new Options();
        two.weights = new double[] {1.0, 2.0};
        run(curve + "/number of weights", helpers(), two);

        final Options few = new Options();
        few.endCriteria = new EndCriteria(3, 2, 1e-12, 1e-12, 1e-12);
        run(curve + "/few evaluations", crowded(), few);

        final List<BootstrapHelper<?>> h = helpers();
        h.set(1, new MeanRateHelper<>(new Handle<Quote>(new SimpleQuote()), years(2), null));
        run(curve + "/invalid quote", h, new Options());

        final Options more = new Options();
        more.helpers = List.of(new MeanRateHelper<>(new Handle<Quote>(new SimpleQuote()), years(8), null));
        more.dates = InflationGlobalBootstrapOptionsTest::dates;
        more.penalties = InflationGlobalBootstrapOptionsTest::slopes;
        run(curve + "/invalid additional quote", helpers(), more);

        quotes.clear();
        run(curve + "/expired", List.of(helper(0.02, BASE.sub(5))), new Options());
    }

    @Test
    public void zeroInflation() {
        all("zero");
        check.assertNoDifference();
    }

    @Test
    public void yearOnYearInflation() {
        all("yoy");
        check.assertNoDifference();
    }
}
