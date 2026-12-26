/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.lattices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.lattices.ExtendedAdditiveEQPBinomialTree;
import org.jquantlib.experimental.lattices.ExtendedCoxRossRubinstein;
import org.jquantlib.experimental.lattices.ExtendedJarrowRudd;
import org.jquantlib.experimental.lattices.ExtendedJoshi4;
import org.jquantlib.experimental.lattices.ExtendedLeisenReimer;
import org.jquantlib.experimental.lattices.ExtendedTian;
import org.jquantlib.experimental.lattices.ExtendedTrigeorgis;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.methods.lattices.AdditiveEQPBinomialTree;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.methods.lattices.JarrowRudd;
import org.jquantlib.methods.lattices.Joshi4;
import org.jquantlib.methods.lattices.LeisenReimer;
import org.jquantlib.methods.lattices.Tian;
import org.jquantlib.methods.lattices.Tree;
import org.jquantlib.methods.lattices.Trigeorgis;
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
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Nodes and probabilities of the binomial trees and of the extended ones against C++. Reference:
 * {@code migration-harness/cpp/probes/methods/lattices/binomial_trees_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BinomialTreesReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("methods/lattices/binomial_trees");
    private static final Date TODAY = new Date(15, Month.June, 2026);

    private final String name;

    public BinomialTreesReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Tree tree(final JSONObject in) {
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("q"), new Actual365Fixed())),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, in.getDouble("r"), new Actual365Fixed())),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), in.getDouble("vol"),
                        new Actual365Fixed())));
        final double end = in.getDouble("end");
        final int steps = in.getInt("steps");
        final double strike = in.getDouble("strike");
        switch (in.getString("tree")) {
        case "JarrowRudd":
            return new JarrowRudd(process, end, steps, strike);
        case "CoxRossRubinstein":
            return new CoxRossRubinstein(process, end, steps, strike);
        case "AdditiveEQPBinomialTree":
            return new AdditiveEQPBinomialTree(process, end, steps, strike);
        case "Trigeorgis":
            return new Trigeorgis(process, end, steps, strike);
        case "Tian":
            return new Tian(process, end, steps, strike);
        case "LeisenReimer":
            return new LeisenReimer(process, end, steps, strike);
        case "Joshi4":
            return new Joshi4(process, end, steps, strike);
        case "ExtendedJarrowRudd":
            return new ExtendedJarrowRudd(process, end, steps, strike);
        case "ExtendedCoxRossRubinstein":
            return new ExtendedCoxRossRubinstein(process, end, steps, strike);
        case "ExtendedAdditiveEQPBinomialTree":
            return new ExtendedAdditiveEQPBinomialTree(process, end, steps, strike);
        case "ExtendedTrigeorgis":
            return new ExtendedTrigeorgis(process, end, steps, strike);
        case "ExtendedTian":
            return new ExtendedTian(process, end, steps, strike);
        case "ExtendedLeisenReimer":
            return new ExtendedLeisenReimer(process, end, steps, strike);
        case "ExtendedJoshi4":
            return new ExtendedJoshi4(process, end, steps, strike);
        default:
            throw new AssertionError("unknown tree");
        }
    }

    private static void check(final String what, final Object cpp, final double java) {
        if (cpp instanceof Number)
            assertTrue(what + ' ' + java + ", C++ " + cpp, Tolerance.tight(java, ((Number) cpp).doubleValue()));
        else
            assertEquals(what, cpp, Double.toString(java));
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (cpp.has("throws")) {
            assertEquals(cpp.getString("throws"),
                    assertThrows(LibraryException.class, () -> tree(in)).getMessage());
            return;
        }
        final Tree tree = tree(in);
        check("down probability", cpp.get("down"), tree.probability(0, 0, 0));
        check("up probability", cpp.get("up"), tree.probability(0, 0, 1));
        final JSONArray nodes = cpp.getJSONArray("nodes");
        int k = 0;
        for (int i = 0; i <= in.getInt("steps"); i++)
            for (int j = 0; j < tree.size(i); j++)
                check("node " + i + ',' + j, nodes.get(k++), tree.underlying(i, j));
        assertEquals(nodes.length(), k);
    }
}
