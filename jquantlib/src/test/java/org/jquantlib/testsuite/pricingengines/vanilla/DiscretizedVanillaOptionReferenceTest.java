/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.lattices.BlackScholesLattice;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.pricingengines.vanilla.DiscretizedVanillaOption;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Exercise times and lattice values of a discretized vanilla option against C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/vanilla/discretized_vanilla_option_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class DiscretizedVanillaOptionReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/discretized_vanilla_option");
    private static final Date TODAY = new Date(15, Month.June, 2026);
    private static final int STEPS = 5;

    private final String name;

    public DiscretizedVanillaOptionReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private Exercise exercise(final JSONArray days) {
        final Date[] dates = new Date[days.length()];
        for (int i = 0; i < dates.length; i++)
            dates[i] = TODAY.add(days.getInt(i));
        if (name.startsWith("european"))
            return new EuropeanExercise(dates[0]);
        if (name.startsWith("american"))
            return new AmericanExercise(dates[0], dates[1]);
        return new BermudanExercise(dates);
    }

    private static void check(final String what, final double cpp, final double java) {
        assertTrue(what + ' ' + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, new Actual365Fixed())),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.06, new Actual365Fixed())),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), 0.25,
                        new Actual365Fixed())));
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final VanillaOption.ArgumentsImpl args = new VanillaOption.ArgumentsImpl();
        args.payoff = new PlainVanillaPayoff(Option.Type.Put, 105.0);
        args.exercise = exercise(in.getJSONArray("days"));

        final TimeGrid grid = new TimeGrid(1.0, STEPS);
        final DiscretizedVanillaOption option = in.getBoolean("grid")
                ? new DiscretizedVanillaOption(args, process, grid)
                : new DiscretizedVanillaOption(args, process);
        final JSONArray times = cpp.getJSONArray("times");
        assertEquals("number of exercise times", times.length(), option.mandatoryTimes().size());
        for (int i = 0; i < times.length(); i++)
            check("exercise time " + i, times.getDouble(i), option.mandatoryTimes().get(i));

        if (in.getBoolean("grid")) {
            final CoxRossRubinstein tree = new CoxRossRubinstein(process, 1.0, STEPS, 105.0);
            option.initialize(new BlackScholesLattice<CoxRossRubinstein>(tree, 0.06, 1.0, STEPS), 1.0);
            final JSONArray values = cpp.getJSONArray("values");
            int k = 0;
            for (int i = STEPS; i >= 0; i--) {
                option.rollback(grid.get(i));
                final Array v = option.values();
                for (int j = 0; j < v.size(); j++)
                    check("value " + i + ',' + j, values.getDouble(k++), v.get(j));
            }
            assertEquals(values.length(), k);
        }
    }
}
