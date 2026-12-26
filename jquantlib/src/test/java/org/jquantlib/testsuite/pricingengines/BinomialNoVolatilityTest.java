/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.methods.lattices.Tree;
import org.jquantlib.pricingengines.barrier.BinomialBarrierEngine;
import org.jquantlib.pricingengines.barrier.DiscretizedBarrierOption;
import org.jquantlib.pricingengines.barrier.DiscretizedDermanKaniBarrierOption;
import org.jquantlib.pricingengines.vanilla.BinomialVanillaEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.CppEvaluationDate;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;

/**
 * Binomial engines without volatility, where nodes of a tree can coincide. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/binomial_no_volatility_probe.cpp}.
 */
public class BinomialNoVolatilityTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final String[] RESULTS = { "NPV", "delta", "gamma", "theta" };

    @Rule
    public final CppEvaluationDate evaluationDate = new CppEvaluationDate();

    private static Handle<YieldTermStructure> curve(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), rate, new Actual365Fixed()));
    }

    private static OneAssetOption option(final String kind, final JSONObject in) throws ClassNotFoundException {
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)), curve(in.getDouble("q")), curve(in.getDouble("r")),
                new Handle<BlackVolTermStructure>(
                        new BlackConstantVol(TODAY.clone(), new NullCalendar(), 0.0, new Actual365Fixed())));
        final Class<? extends Tree> tree = Class.forName("org.jquantlib.methods.lattices." + in.getString("tree"))
                .asSubclass(Tree.class);
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, in.getDouble("strike"));
        final Exercise exercise = new AmericanExercise(TODAY.clone(), TODAY.add(365));
        if (kind.equals("vanilla")) {
            final VanillaOption vanilla = new VanillaOption(payoff, exercise);
            vanilla.setPricingEngine(new BinomialVanillaEngine<>(tree, process, 11));
            return vanilla;
        }
        final BarrierOption barrier = new BarrierOption(BarrierType.DownOut, 80.0, 1.0, payoff, exercise);
        barrier.setPricingEngine(new BinomialBarrierEngine<>(tree, kind.equals("barrier")
                ? DiscretizedBarrierOption.class : DiscretizedDermanKaniBarrierOption.class, process, 11));
        return barrier;
    }

    /** A number, "not a number", or the text of the error. */
    private static Object result(final DoubleSupplier supplier) {
        try {
            final double value = supplier.getAsDouble();
            return Double.isFinite(value) ? (Object) value : JSONObject.NULL;
        } catch (final LibraryException e) {
            return e.getMessage();
        }
    }

    private static boolean same(final Object cpp, final Object java) {
        return cpp instanceof Number && java instanceof Double
                ? Tolerance.tight((Double) java, ((Number) cpp).doubleValue())
                : cpp.equals(java);
    }

    @Test
    public void matchesCpp() throws ClassNotFoundException {
        new Settings().setEvaluationDate(TODAY.clone());
        final ReferenceReader reference = ReferenceReader.load("pricingengines/binomial_no_volatility");
        final List<String> wrong = new ArrayList<>();
        for (final String name : reference.caseNames()) {
            final OneAssetOption option =
                    option(name.substring(0, name.indexOf(',')), reference.getCase(name).inputs());
            final Object expected = reference.getCase(name).expectedRaw();
            // where C++ refuses the tree, the text belongs to the value
            final JSONArray cpp = expected instanceof JSONArray ? (JSONArray) expected
                    : new JSONArray().put(expected);
            final DoubleSupplier[] java = { option::NPV, option::delta, option::gamma, option::theta };
            for (int i = 0; i < cpp.length(); i++) {
                final Object actual = result(java[i]);
                if (!same(cpp.get(i), actual))
                    wrong.add(name + ", " + RESULTS[i] + ": " + actual + ", C++ " + cpp.get(i));
            }
        }
        assertEquals(wrong.size() + " differ: " + wrong, 0, wrong.size());
    }
}
