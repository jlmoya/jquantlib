/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Every Black and Bachelier formula over a grid that holds valid, limiting and refused arguments, and the elasticities
 * of {@link BlackCalculator}. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/blackformula/arguments_probe.cpp}.
 */
public class BlackFormulaArgumentsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/blackformula/arguments");
    private static final Option.Type[] TYPES = {Option.Type.Call, Option.Type.Put};

    private final List<String> failures = new ArrayList<>();
    private int values;

    private static double[] input(final JSONObject inputs, final String name) {
        return inputs.getJSONArray(name).toList().stream().mapToDouble(x -> ((Number) x).doubleValue()).toArray();
    }

    private static Object get(final DoubleSupplier f) {
        try {
            final double x = f.getAsDouble();
            return Double.isNaN(x) ? "nan" : Double.isInfinite(x) ? (x > 0.0 ? "inf" : "-inf") : (Object) x;
        } catch (final LibraryException e) {
            return "error";
        } catch (final RuntimeException e) {
            return e.toString();
        }
    }

    private void check(final String name, final Object expected, final DoubleSupplier f) {
        values++;
        final Object actual = get(f);
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void assertNoFailures(final int count) {
        assertTrue(failures.size() + " of " + values + " differ: " + failures.subList(0, Math.min(12, failures.size())),
                failures.isEmpty());
        assertEquals(count, values);
    }

    @Test
    public void formulas() {
        final ReferenceReader.Case c = REFERENCE.getCase("formulas");
        final JSONObject expected = (JSONObject) c.expectedRaw();
        final double[] forwards = input(c.inputs(), "forwards");
        final double[] stdDevs = input(c.inputs(), "stdDevs");
        final double[] discounts = input(c.inputs(), "discounts");
        final double[] displacements = input(c.inputs(), "displacements");
        int i = 0;
        for (final Option.Type t : TYPES) {
            for (final double k : input(c.inputs(), "strikes")) {
                for (final double f : forwards) {
                    for (final double s : stdDevs) {
                        for (final double df : discounts) {
                            for (final double d : displacements) {
                                final Map<String, DoubleSupplier> formulas = new LinkedHashMap<>();
                                formulas.put("blackFormula", () -> BlackFormula.blackFormula(t, k, f, s, df, d));
                                formulas.put("forwardDerivative",
                                        () -> BlackFormula.blackFormulaForwardDerivative(t, k, f, s, df, d));
                                formulas.put("cashItmProbability",
                                        () -> BlackFormula.blackFormulaCashItmProbability(t, k, f, s, d));
                                formulas.put("assetItmProbability",
                                        () -> BlackFormula.blackFormulaAssetItmProbability(t, k, f, s, d));
                                formulas.put("stdDevDerivative",
                                        () -> BlackFormula.blackFormulaStdDevDerivative(k, f, s, df, d));
                                formulas.put("volDerivative",
                                        () -> BlackFormula.blackFormulaVolDerivative(k, f, s, 2.0, df, d));
                                formulas.put("stdDevSecondDerivative",
                                        () -> BlackFormula.blackFormulaStdDevSecondDerivative(k, f, s, df, d));
                                formulas.put("bachelier", () -> BlackFormula.bachelierBlackFormula(t, k, f, s, df));
                                formulas.put("bachelierForwardDerivative",
                                        () -> BlackFormula.bachelierBlackFormulaForwardDerivative(t, k, f, s, df));
                                formulas.put("bachelierStdDevDerivative",
                                        () -> BlackFormula.bachelierBlackFormulaStdDevDerivative(k, f, s, df));
                                formulas.put("bachelierAssetItmProbability",
                                        () -> BlackFormula.bachelierBlackFormulaAssetItmProbability(t, k, f, s));
                                final String at = "(" + t + ", " + k + ", " + f + ", " + s + ", " + df + ", " + d + ")";
                                for (final Map.Entry<String, DoubleSupplier> e : formulas.entrySet()) {
                                    check(e.getKey() + at, expected.getJSONArray(e.getKey()).get(i), e.getValue());
                                }
                                i++;
                            }
                        }
                    }
                }
            }
        }
        assertNoFailures(11 * 900);
    }

    @Test
    public void payoffs() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("payoffs").expectedRaw();
        final PlainVanillaPayoff p = new PlainVanillaPayoff(Option.Type.Put, 0.04);
        check("cashItmProbability", expected.get("cashItmProbability"),
                () -> BlackFormula.blackFormulaCashItmProbability(p, 0.05, 0.2, 0.01));
        check("assetItmProbability", expected.get("assetItmProbability"),
                () -> BlackFormula.blackFormulaAssetItmProbability(p, 0.05, 0.2, 0.01));
        check("stdDevDerivative", expected.get("stdDevDerivative"),
                () -> BlackFormula.blackFormulaStdDevDerivative(p, 0.05, 0.2));
        check("stdDevDerivativeDiscounted", expected.get("stdDevDerivativeDiscounted"),
                () -> BlackFormula.blackFormulaStdDevDerivative(p, 0.05, 0.2, 0.95));
        check("stdDevSecondDerivative", expected.get("stdDevSecondDerivative"),
                () -> BlackFormula.blackFormulaStdDevSecondDerivative(p, 0.05, 0.2, 0.95, 0.01));
        check("forwardDerivative", expected.get("forwardDerivative"),
                () -> BlackFormula.blackFormulaForwardDerivative(p, 0.05, 0.2, 0.95, 0.01));
        assertNoFailures(6);
    }

    @Test
    public void impliedStandardDeviations() {
        final ReferenceReader.Case c = REFERENCE.getCase("implied");
        final JSONObject expected = (JSONObject) c.expectedRaw();
        final double[] forwards = input(c.inputs(), "forwards");
        final double[] prices = input(c.inputs(), "prices");
        final double[] discounts = input(c.inputs(), "discounts");
        final double[] displacements = input(c.inputs(), "displacements");
        int i = 0;
        for (final Option.Type t : TYPES) {
            for (final double k : input(c.inputs(), "strikes")) {
                for (final double f : forwards) {
                    for (final double p : prices) {
                        for (final double df : discounts) {
                            for (final double d : displacements) {
                                final String at = "(" + t + ", " + k + ", " + f + ", " + p + ", " + df + ", " + d + ")";
                                check("approximation" + at, expected.getJSONArray("approximation").get(i),
                                        () -> BlackFormula.blackFormulaImpliedStdDevApproximation(t, k, f, p, df, d));
                                check("chambers" + at, expected.getJSONArray("chambers").get(i),
                                        () -> BlackFormula.blackFormulaImpliedStdDevChambers(t, k, f, p, 0.002, df, d));
                                check("approximationRS" + at, expected.getJSONArray("approximationRS").get(i),
                                        () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(t, k, f, p, df, d));
                                check("solved" + at, expected.getJSONArray("solved").get(i),
                                        () -> BlackFormula.blackFormulaImpliedStdDev(t, k, f, p, df, d, 0.3, 1.0e-10,
                                                100));
                                i++;
                            }
                        }
                    }
                }
            }
        }
        assertNoFailures(4 * 1200);
    }

    @Test
    public void elasticities() {
        final JSONArray expected = REFERENCE.getCase("elasticities").expectedArray();
        for (int i = 0; i < expected.length(); i++) {
            final JSONObject e = expected.getJSONObject(i);
            final double forward = e.getDouble("forward");
            final BlackCalculator c = new BlackCalculator(
                    "call".equals(e.getString("type")) ? Option.Type.Call : Option.Type.Put, e.getDouble("strike"),
                    forward, e.getDouble("stdDev"), 0.9);
            check(e + " elasticity", e.get("elasticity"), () -> c.elasticity(1.1 * forward));
            check(e + " elasticityForward", e.get("elasticityForward"), c::elasticityForward);
        }
        assertNoFailures(96);
    }
}
