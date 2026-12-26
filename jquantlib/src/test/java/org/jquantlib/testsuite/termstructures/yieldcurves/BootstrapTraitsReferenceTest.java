/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.termstructures.GlobalGuess;
import org.jquantlib.termstructures.inflation.InflationTraits;
import org.jquantlib.termstructures.inflation.YoYInflationTraits;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.SimpleZeroYield;
import org.jquantlib.termstructures.yieldcurves.SpreadBootstrapTraits;
import org.jquantlib.termstructures.yieldcurves.Traits;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * What the global bootstrap asks of the traits, against C++: a guess for the whole curve, whether it still has to be
 * transformed, and the transforms. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/bootstrap_traits_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BootstrapTraitsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/yield/bootstrap_traits");

    private final String name;

    public BootstrapTraitsReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static double[] values(final JSONArray array) {
        final double[] values = new double[array.length()];
        for (int i = 0; i < values.length; ++i) {
            values[i] = array.getDouble(i);
        }
        return values;
    }

    private static Traits yieldTraits(final String name) {
        return switch (name) {
            case "discount" -> new Discount();
            case "spread_discount" -> new SpreadBootstrapTraits();
            case "zero_yield" -> new ZeroYield();
            case "forward_rate" -> new ForwardRate();
            case "simple_zero_yield" -> new SimpleZeroYield();
            default -> null;
        };
    }

    private static void check(final String message, final double expected, final double actual) {
        assertEquals(message, expected, actual, Math.max(1.0e-14, 1.0e-12 * Math.abs(expected)));
    }

    private static void check(final String message, final JSONObject expected, final String key,
            final GlobalGuess actual) {
        final double[] values = values(expected.getJSONArray(key));
        final Array guess = actual.values();
        assertEquals(message + " size", values.length, guess.size());
        for (int i = 0; i < values.length; ++i) {
            check(message + "[" + i + "]", values[i], guess.get(i));
        }
        assertEquals(message + " needs a transform", expected.getBoolean(key + "_needs_transform"),
                actual.needsTransform());
    }

    @Test
    public void answersAsInCpp() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        final JSONObject in = reference.inputs();
        final JSONObject expected = (JSONObject) reference.expectedRaw();
        final double[] times = values(in.getJSONArray("times"));
        final double[] data = values(in.getJSONArray("data"));

        final Traits traits = yieldTraits(name);
        for (final boolean valid : new boolean[] { true, false }) {
            final GlobalGuess guess = switch (name) {
                case "zero_inflation" -> new InflationTraits().globalGuess(data, times, valid);
                case "yoy_inflation" -> new YoYInflationTraits().globalGuess(data, times, valid);
                default -> traits.globalGuess(data, times, valid);
            };
            check("guess", expected, valid ? "valid" : "invalid", guess);
        }
        if (traits == null) {
            return;
        }

        final boolean transforms = expected.getBoolean("has_transforms");
        final double[] x = values(in.getJSONArray("x"));
        final double[] y = values(in.getJSONArray("y"));
        for (int i = 1; i < times.length; ++i) {
            for (int j = 0; j < x.length; ++j) {
                final double direct = traits.transformDirect(x[j], i, times);
                if (transforms) {
                    check("direct " + i + " " + j, expected.getJSONArray("direct").getJSONArray(i - 1).getDouble(j),
                            direct);
                } else {
                    assertEquals("direct", x[j], direct, 0.0);
                    assertEquals("inverse", x[j], traits.transformInverse(x[j], i, times), 0.0);
                }
            }
            for (int j = 0; j < y.length; ++j) {
                check("inverse " + i + " " + j, expected.getJSONArray("inverse").getJSONArray(i - 1).getDouble(j),
                        traits.transformInverse(y[j], i, times));
            }
        }
    }
}
