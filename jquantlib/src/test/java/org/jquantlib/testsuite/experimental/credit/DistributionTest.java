/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.credit;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.DoubleSupplier;
import java.util.function.IntToDoubleFunction;
import java.util.stream.IntStream;

import org.jquantlib.experimental.credit.Distribution;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Tests for {@link Distribution}: some with values that follow from equal buckets, and those named "OfCpp" with the values of
 * {@code cpp/probes/experimental/credit/loss_distribution_probe.cpp}.
 */
public class DistributionTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/credit/loss_distribution");

    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void emptyConstructor() {
        final Distribution d = new Distribution();
        assertEquals(0, d.size());
    }

    @Test
    public void bucketLayout() {
        final Distribution d = new Distribution(10, 0.0, 1.0);
        assertEquals(10, d.size());
        assertEquals(0.0, d.x(0), 0.0);
        // dx is uniform 0.1 (last cell may be tweaked to match domain exactly).
        assertEquals(0.1, d.dx(0), 1.0e-15);
        // Last cell is right-closed at xmax.
        assertTight(0.9, d.x(9), 1.0e-12);
        // Last dx is computed to match the domain exactly (xmax - x[size-1]).
        assertTight(0.1, d.dx(9), 1.0e-12);
    }

    @Test
    public void locateBoundaries() {
        final Distribution d = new Distribution(10, 0.0, 1.0);
        assertEquals(0, d.locate(0.0));
        // x = 0.5 → cells x[0]=0..x[5]=0.5; first cell with x>0.5 is index 6, so locate returns 5.
        assertEquals(5, d.locate(0.5));
        // x at upper bound returns last index.
        assertEquals(9, d.locate(1.0));
    }

    @Test
    public void addBucketCounts() {
        final Distribution d = new Distribution(10, 0.0, 1.0);
        // Add 100 samples spread across all cells.
        for (int i = 0; i < 100; i++) {
            d.add((i + 0.5) / 100.0);
        }
        // After normalization, density should integrate to ~1.0.
        double total = 0;
        for (int i = 0; i < d.size(); i++) {
            total += d.density(i) * d.dx(i);
        }
        assertEquals(1.0, total, 1.0e-12);
    }

    @Test
    public void densitySumsToUnitWithDirectAddDensity() {
        final Distribution d = new Distribution(5, 0.0, 1.0);
        // Equal density 2.0 in each cell — integrates to 2 * 0.2 * 5 = 2.0. Pre-normalize.
        for (int i = 0; i < 5; i++) {
            d.addDensity(i, 2.0);
        }
        // density.get(i) is 2.0 (no sample-count normalization since count_ == 0).
        assertEquals(2.0, d.density(0), 1.0e-12);
        // cumulative = 2 * 0.2 + 2 * 0.2 + ... — cumulative(4) = 2.0.
        assertEquals(2.0, d.cumulative(4), 1.0e-12);
    }

    @Test
    public void addDensityOutOfRangeRejected() {
        final Distribution d = new Distribution(5, 0.0, 1.0);
        try {
            d.addDensity(5, 1.0);
            fail("Expected exception for out-of-range bucket");
        } catch (final Exception ex) {
            assertTrue(ex.getMessage().toLowerCase().contains("out of range"));
        }
        try {
            d.addDensity(-1, 1.0);
            fail("Expected exception for negative bucket");
        } catch (final Exception ex) {
            assertTrue(ex.getMessage().toLowerCase().contains("out of range"));
        }
    }

    @Test
    public void confidenceLevelMonotone() {
        final Distribution d = new Distribution(10, 0.0, 1.0);
        // Uniform density: cumulative(i) = (i+1)/10.
        for (int i = 0; i < 10; i++) {
            d.addDensity(i, 1.0); // density = 1.0 per cell, cumulative grows by 0.1
        }
        // confidenceLevel(0.5) returns first x[i]+dx[i] with cumulative > 0.5.
        // After cumulative(5) = 0.6 > 0.5, return x(5)+dx(5) = 0.5 + 0.1 = 0.6.
        assertTight(0.6, d.confidenceLevel(0.5), 1.0e-12);
    }

    @Test
    public void expectedValueUniform() {
        final Distribution d = new Distribution(10, 0.0, 1.0);
        for (int i = 0; i < 10; i++) {
            d.addDensity(i, 1.0);
        }
        // E[X] for uniform on [0,1] ≈ 0.5 (midpoint approx).
        assertTight(0.5, d.expectedValue(), 1.0e-12);
    }

    @Test
    public void normalizeIdempotent() {
        final Distribution d = new Distribution(5, 0.0, 1.0);
        for (int i = 0; i < 5; i++) {
            d.addDensity(i, 1.0);
        }
        d.normalize();
        final double e1 = d.expectedValue();
        d.normalize();
        final double e2 = d.expectedValue();
        assertEquals(e1, e2, 0.0);
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private void array(final String what, final JSONArray cpp, final int size, final IntToDoubleFunction element) {
        check.values(what, cpp, () -> IntStream.range(0, size).mapToDouble(element).toArray());
    }

    /** A number, or the text of an exception. */
    private void value(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof String) {
            check.error(what, cpp, calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    private void buckets(final String what, final JSONObject cpp, final Distribution d) {
        check.same(what + ", size", cpp.get("size"), d::size);
        array(what + ", x", cpp.getJSONArray("x"), d.xList().size(), d::x);
        array(what + ", dx", cpp.getJSONArray("dx"), d.dxList().size(), d::dx);
    }

    private void contents(final String what, final JSONObject cpp, final Distribution d) {
        buckets(what, cpp, d);
        array(what + ", density", cpp.getJSONArray("density"), d.size(), d::density);
        array(what + ", cumulative", cpp.getJSONArray("cumulative"), d.size(), d::cumulative);
        array(what + ", excess", cpp.getJSONArray("excess"), d.size(), d::excess);
    }

    private void everything(final String name, final Distribution d) {
        final JSONObject cpp = expected(name);
        contents(name, cpp, d);
        array(name + ", cumulative excess", cpp.getJSONArray("cumulative excess"), d.size(), d::cumulativeExcess);
        array(name + ", average", cpp.getJSONArray("average"), d.size(), d::average);
        check.value(name + ", expected value", cpp.get("expected value"), d::expectedValue);
        check.value(name + ", expected square", cpp.get("expected square"), () -> d.expectedValue(x -> x * x));
        final double[] quantiles = {0.0, 0.3, 0.5, 0.95, 1.0};
        final double[] points = {0.7, 1.1, 1.5, 2.0, 2.5};
        for (int i = 0; i < 5; ++i) {
            final double q = quantiles[i];
            final double x = points[i];
            value(name + ", confidence level " + q, cpp.getJSONArray("confidence level").get(i),
                    () -> d.confidenceLevel(q));
            value(name + ", shortfall " + q, cpp.getJSONArray("shortfall").get(i), () -> d.expectedShortfall(q));
            value(name + ", cumulative density " + x, cpp.getJSONArray("cumulative density").get(i),
                    () -> d.cumulativeDensity(x));
            value(name + ", tranche value " + x, cpp.getJSONArray("tranche value").get(i),
                    () -> d.trancheExpectedValue(0.4, x));
            value(name + ", excess between " + x, cpp.getJSONArray("excess between").get(i),
                    () -> d.cumulativeExcessProbability(0.4, x));
        }
    }

    /** The limits are sums of the widths, and the last bucket ends exactly at the end of the domain. */
    @Test
    public void bucketsOfCpp() {
        for (final Object domain : (JSONArray) REFERENCE.getCase("buckets").expectedRaw()) {
            final JSONObject cpp = (JSONObject) domain;
            final int n = cpp.getInt("n");
            final double from = cpp.getDouble("from");
            final double to = cpp.getDouble("to");
            final String what = n + " buckets from " + from + " to " + to;
            final Distribution d = new Distribution(n, from, to);
            buckets(what, cpp, d);
            check.same(what + ", located", cpp.getJSONArray("located").toList(),
                    () -> IntStream.rangeClosed(0, n).mapToObj(i -> d.locate(from + i * (to - from) / n)).toList());
        }
        check.assertNoDifference();
    }

    private static Distribution densities() {
        final Distribution d = new Distribution(10, 0.0, 2.0);
        final double[] values = {0.9, 0.7, 0.5, 0.6, 0.0, 0.8, 0.3, 0.2, 0.6, 0.4};
        for (int i = 0; i < 10; ++i) {
            d.addDensity(i, values[i]);
        }
        d.addAverage(4, 3.0);
        d.addAverage(5, 0.25);
        return d;
    }

    @Test
    public void statisticsOfCpp() {
        everything("densities", densities());
        final Distribution samples = new Distribution(10, 0.0, 2.0);
        for (int i = 0; i < 40; ++i) {
            samples.add(-0.1 + i * i * 0.0015);
        }
        samples.add(0.6);
        samples.add(1.2);
        samples.add(2.0);
        samples.add(3.0);
        everything("samples", samples);
        check.assertNoDifference();
    }

    @Test
    public void tranchesOfCpp() {
        for (final Object tranche : (JSONArray) REFERENCE.getCase("tranches").expectedRaw()) {
            final JSONObject cpp = (JSONObject) tranche;
            final double from = cpp.getDouble("from");
            final double to = cpp.getDouble("to");
            final String what = "tranche from " + from + " to " + to;
            final Distribution d = densities();
            d.tranche(from, to);
            contents(what, cpp, d);
            check.value(what + ", expected value", cpp.get("expected value"), d::expectedValue);
        }
        check.assertNoDifference();
    }

    /** A width of 1/8 is exact in floating point; most others give a last bucket of another width. */
    @Test
    public void convolutionOfCpp() {
        final Distribution a = new Distribution(8, 0.0, 1.0);
        final Distribution b = new Distribution(4, 0.0, 0.5);
        for (int i = 0; i < 8; ++i) {
            a.addDensity(i, 0.3 + 0.1 * i);
        }
        for (int i = 0; i < 4; ++i) {
            b.addDensity(i, 2.0 - 0.3 * i);
        }
        contents("convolution", expected("convolution"), Distribution.convolve(a, b));
        check.assertNoDifference();
    }

    @Test
    public void messagesOfCpp() {
        final JSONObject cpp = expected("messages");
        final Distribution five = new Distribution(5, 0.0, 1.0);
        final Distribution eight = new Distribution(8, 0.0, 1.0);
        final Distribution d = new Distribution(8, 0.5, 1.5);
        for (final String what : cpp.keySet()) {
            check.error(what, cpp.get(what), switch (what) {
            case "convolution, sizes differ" -> () -> Distribution.convolve(eight, new Distribution(4, 0.0, 1.0));
            case "convolution, first varies" -> () -> Distribution.convolve(five, five);
            case "convolution, second varies" -> () -> Distribution.convolve(new Distribution(1, 0.0, 0.2), five);
            case "convolution, offset" -> () -> Distribution.convolve(d, eight);
            case "below" -> () -> d.locate(0.4);
            case "above" -> () -> d.dx(1.75);
            case "density of a bucket" -> () -> d.addDensity(8, 1.0);
            case "average of a bucket" -> () -> d.addAverage(-1, 1.0);
            case "cumulative density of 0" -> () -> d.cumulativeDensity(0.0);
            case "cumulative density above" -> () -> d.cumulativeDensity(1.75);
            case "excess, end" -> () -> d.cumulativeExcessProbability(0.6, 1.75);
            case "excess, start" -> () -> d.cumulativeExcessProbability(0.4, 1.0);
            case "percentile" -> () -> d.expectedShortfall(1.5);
            case "tranche, order" -> () -> d.tranche(1.0, 1.0);
            default -> () -> d.tranche(0.6, 1.75);
            });
        }
        check.assertNoDifference();
    }

    @Test
    public void cumulativeExcessProbabilityForEmptyDistribution() {
        final Distribution d = new Distribution(10, 0.0, 1.0);
        // With no samples, normalize() initializes excessProbability[0]=1.0, then
        // recursively cumulativeExcessProbability[i] = excessProbability[i-1]*dx[i-1] + ...
        // Since count=0, density=0, so excess[i]=1.0 for all i, and cumExcess[i] = i*dx.
        // cumulativeExcessProbability(0.1,0.5) = cumExcess[5] - cumExcess[1] = 5*0.1 - 1*0.1 = 0.4.
        assertTight(0.4, d.cumulativeExcessProbability(0.1, 0.5), 1.0e-12);
    }
}
