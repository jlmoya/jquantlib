/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.math.distributions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.BoostNonCentralChiSquared;
import org.jquantlib.math.distributions.InverseNonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class NonCentralCumulativeChiSquareDistributionTest {

    @Test
    public void cdfMatchesCpp() {

        runFingerprint("cdf");
    }

    @Test
    public void inverseCdfRoundTripsAtCdfX() {
        runFingerprint("inv_cdf_at_cdf_x");
    }

    @Test
    public void boostRejectsNonPositiveDegreesOfFreedom() {
        assertBoostDegreesError(0.0, 1.0, "0");
        assertBoostDegreesError(-0.0, 1.0, "-0");
        assertBoostDegreesError(-0.1, 1.0, "-0.10000000000000001");
    }

    @Test
    public void boostRejectsNonFiniteDegreesOfFreedom() {
        assertBoostDegreesError(Double.POSITIVE_INFINITY, 1.0, "inf");
        assertBoostDegreesError(Double.NEGATIVE_INFINITY, 1.0, "-inf");
        assertBoostDegreesError(Double.NaN, 1.0, "nan");
    }

    @Test
    public void boostChecksDegreesOfFreedomBeforeNonCentrality() {
        assertBoostDegreesError(0.0, -1.0, "0");
        assertBoostDegreesError(Double.POSITIVE_INFINITY, 1.0e20, "inf");
    }

    private static void assertBoostDegreesError(final double df, final double ncp, final String value) {
        final LibraryException error = assertThrows(LibraryException.class,
                () -> new BoostNonCentralChiSquared(df, ncp));
        assertEquals("Error in function boost::math::non_central_chi_squared_distribution<double>"
                + "::non_central_chi_squared_distribution(double,double): Degrees of freedom argument is "
                + value + ", but must be > 0 !", error.getMessage());
    }

    @Test
    public void boostRejectsNegativeNonCentrality() {
        assertBoostNonCentralityError(-1.0, "-1");
        assertBoostNonCentralityError(-0.1, "-0.10000000000000001");
    }

    @Test
    public void boostRejectsNonFiniteNonCentrality() {
        assertBoostNonCentralityError(Double.POSITIVE_INFINITY, "inf");
        assertBoostNonCentralityError(Double.NEGATIVE_INFINITY, "-inf");
        assertBoostNonCentralityError(Double.NaN, "nan");
    }

    @Test
    public void boostAcceptsZeroNonCentrality() {
        new BoostNonCentralChiSquared(1.0, 0.0);
        new BoostNonCentralChiSquared(1.0, -0.0);
    }

    @Test
    public void boostRejectsLargeFiniteNonCentrality() {
        assertBoostNonCentralityError(1.0e20, "1e+20");
    }

    @Test
    public void boostNonCentralityLimitIsInclusive() {
        final double limit = 0x1.0p63;
        new BoostNonCentralChiSquared(1.0, Math.nextDown(limit));
        new BoostNonCentralChiSquared(1.0, limit);
        assertBoostNonCentralityError(Math.nextUp(limit), "9.2233720368547779e+18");
    }

    private static void assertBoostNonCentralityError(final double ncp, final String value) {
        final LibraryException error = assertThrows(LibraryException.class,
                () -> new BoostNonCentralChiSquared(1.0, ncp));
        assertEquals("Error in function boost::math::non_central_chi_squared_distribution<double>"
                + "::non_central_chi_squared_distribution(double,double): Non centrality parameter is "
                + value + ", but must be > 0, and a countable value such that x+1 != x", error.getMessage());
    }

    @Test
    public void pdfMatchesBoost() {
        final ReferenceReader reader =
                ReferenceReader.load("math/distributions/noncentral_chi_squared_pdf");
        final Case c = reader.getCase("noncentral_chi_squared_pdf_grid");
        final JSONObject exp = (JSONObject) c.expectedRaw();
        final JSONArray samples = exp.getJSONArray("samples");
        for (int i = 0; i < samples.length(); i++) {
            final JSONObject s = samples.getJSONObject(i);
            final double degrees = s.getDouble("degrees");
            final double ncp = s.getDouble("ncp");
            final double x = s.getDouble("x");
            final double expected = s.getDouble("pdf");
            final double got = new BoostNonCentralChiSquared(degrees, ncp).pdf(x);
            if (!Tolerance.tight(got, expected)) {
                fail("pdf[" + i + "] (degrees=" + degrees + ", ncp=" + ncp + ", x=" + x
                        + "): expected=" + expected + " got=" + got
                        + " diff=" + Math.abs(got - expected)
                        + " relDiff=" + Math.abs((got - expected) / expected));
            }
        }
    }

    private static void runFingerprint(final String key) {
        final ReferenceReader reader = ReferenceReader.load("math/distributions/noncentral_chi_squared");
        final Case c = reader.getCase("noncentral_chi_squared_grid");
        final JSONObject exp = (JSONObject) c.expectedRaw();
        final JSONArray samples = exp.getJSONArray("samples");
        for (int i = 0; i < samples.length(); i++) {
            final JSONObject s = samples.getJSONObject(i);
            final double degrees = s.getDouble("degrees");
            final double ncp = s.getDouble("ncp");
            final double x = s.getDouble("x");
            final double expected = s.getDouble(key);
            final double got;
            switch (key) {
                case "cdf":
                    got = new NonCentralCumulativeChiSquareDistribution(degrees, ncp).op(x);
                    break;
                case "inv_cdf_at_cdf_x":
                    final double cdfX = new NonCentralCumulativeChiSquareDistribution(degrees, ncp).op(x);
                    // Match C++ probe: maxEvaluations=100, accuracy=1e-13.
                    // The probe uses a Brent accuracy tighter than the
                    // v1.42.1 default 1e-8 so the Java/C++ solvers
                    // converge to bit-near values and the round-trip
                    // passes at tight tier rather than the looser
                    // Brent-floor of ~1e-9.
                    got = new InverseNonCentralCumulativeChiSquareDistribution(degrees, ncp, 100, 1.0e-13).op(cdfX);
                    break;
                default:
                    throw new IllegalArgumentException(key);
            }
            if (!Tolerance.tight(got, expected)) {
                fail(key + "[" + i + "] (degrees=" + degrees + ", ncp=" + ncp + ", x=" + x
                        + "): expected=" + expected + " got=" + got
                        + " diff=" + Math.abs(got - expected)
                        + " ulps=" + Math.abs(Double.doubleToRawLongBits(got) - Double.doubleToRawLongBits(expected)));
            }
        }
    }
}
