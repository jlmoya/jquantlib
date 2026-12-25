/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.lattices;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jquantlib.experimental.lattices.ExtendedAdditiveEQPBinomialTree;
import org.jquantlib.experimental.lattices.ExtendedBinomialTree;
import org.jquantlib.experimental.lattices.ExtendedCoxRossRubinstein;
import org.jquantlib.experimental.lattices.ExtendedJarrowRudd;
import org.jquantlib.experimental.lattices.ExtendedJoshi4;
import org.jquantlib.experimental.lattices.ExtendedLeisenReimer;
import org.jquantlib.experimental.lattices.ExtendedTian;
import org.jquantlib.experimental.lattices.ExtendedTrigeorgis;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.processes.EulerDiscretization;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Nodes and probabilities of the trees with time-dependent parameters, also where a probability leaves [0, 1].
 * Reference: {@code migration-harness/cpp/probes/methods/lattices/extended_trees_probe.cpp}.
 */
public class ExtendedTreesReferenceTest {

    private interface Maker {
        ExtendedBinomialTree make(StochasticProcess1D process, double end, int steps, double strike);
    }

    private static final Map<String, Maker> TREES = Map.of("jarrowRudd", ExtendedJarrowRudd::new, "coxRossRubinstein",
            ExtendedCoxRossRubinstein::new, "additiveEQP", ExtendedAdditiveEQPBinomialTree::new, "trigeorgis",
            ExtendedTrigeorgis::new, "tian", ExtendedTian::new, "leisenReimer", ExtendedLeisenReimer::new, "joshi4",
            ExtendedJoshi4::new);

    /** The logarithm of a price with an interest rate and a volatility that grow with time. */
    private static final class GrowingProcess extends StochasticProcess1D {
        private final double v;
        private final double r;

        GrowingProcess(final double v, final double r) {
            super(new EulerDiscretization());
            this.v = v;
            this.r = r;
        }

        @Override
        public double x0() {
            return 100.0;
        }

        @Override
        public double drift(final double t, final double x) {
            final double sigma = diffusion(t, x);
            return r + 0.01 * t - 0.5 * sigma * sigma;
        }

        @Override
        public double diffusion(final double t, final double x) {
            return v * (1.0 + 0.2 * t);
        }
    }

    private static List<Double> values(final ExtendedBinomialTree tree) {
        final List<Double> values = new ArrayList<>();
        values.add((double) tree.columns());
        for (int i = 0; i < tree.columns(); i++) {
            for (int j = 0; j < tree.size(i); j++) {
                values.add(tree.underlying(i, j));
            }
            values.add(tree.probability(i, 0, 0));
            values.add(tree.probability(i, 0, 1));
        }
        return values;
    }

    @Test
    public void nodesAndProbabilities() {
        final ReferenceReader reader = ReferenceReader.load("methods/lattices/extended_trees");
        final List<String> failures = new ArrayList<>();
        int compared = 0;
        for (final String name : reader.caseNames()) {
            final JSONObject in = reader.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reader.getCase(name).expectedRaw();
            final StochasticProcess1D process =
                    new GrowingProcess(in.getDouble("volatility"), in.getDouble("rate"));
            for (final String tree : expected.keySet()) {
                List<Double> actual = null;
                String error = null;
                try {
                    actual = values(TREES.get(tree).make(process, in.getDouble("end"), in.getInt("steps"),
                            in.getDouble("strike")));
                } catch (final LibraryException e) {
                    error = "error";
                }
                compared++;
                if (error != null || expected.get(tree) instanceof String) {
                    if (!expected.get(tree).equals(error)) {
                        failures.add(name + "/" + tree + ": " + (error == null ? "accepted" : error) + ", C++ "
                                + (error == null ? "error" : "accepted"));
                    }
                    continue;
                }
                final JSONArray values = expected.getJSONArray(tree);
                if (values.length() != actual.size()) {
                    failures.add(name + "/" + tree + ": " + actual.size() + " values, C++ " + values.length());
                    continue;
                }
                for (int i = 0; i < values.length(); i++) {
                    final double cpp = Double.parseDouble(values.get(i).toString());
                    final double java = actual.get(i);
                    compared++;
                    if (Double.compare(java, cpp) != 0 && !Tolerance.tight(java, cpp)) {
                        failures.add(name + "/" + tree + "/" + i + ": " + java + ", C++ " + cpp);
                    }
                }
            }
        }
        assertEquals(failures.size() + " of " + compared + " differ: " + failures, 0, failures.size());
    }
}
