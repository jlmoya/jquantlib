package org.jquantlib.math.transcendental;

/**
 * Error function to about half a unit in the last place, as {@code std::erf} gives it.
 *
 * <p>{@link org.jquantlib.math.ErrorFunction} is the port of the QuantLib class of that name, which loses up to two
 * units and does not reach one. C++ code that calls {@code std::erf} needs this one.
 *
 * <p>The value at the nearest multiple of 1/32 comes from a table in double-double precision, the rest from the Taylor
 * series around that point, whose coefficients are Hermite polynomials.
 */
final class ErfKernel {

    private static final int STEPS = 32;
    /** From here on the nearest double is one. */
    private static final int MAX = 6;
    private static final int TERMS = 12;
    /** 2/sqrt(pi) */
    private static final double[] SCALE = { 0x1.20dd750429b6dp+0, 0x1.1ae3a914fed80p-56 };

    private static final int SIZE = MAX * STEPS + 1;
    private static final double[] VALUE_HI = new double[SIZE];
    private static final double[] VALUE_LO = new double[SIZE];
    private static final double[] SLOPE_HI = new double[SIZE];
    private static final double[] SLOPE_LO = new double[SIZE];
    /** Taylor coefficients after the first one, relative to the slope. */
    private static final double[] SERIES = new double[SIZE * TERMS];

    static {
        for ( int k = 0; k < SIZE; k++ ) {
            final double x = (double) k / STEPS;
            final double[] slope = divide(SCALE, exp(x * x));
            // erf(x) = slope * (x + x (2x^2)/3 + x (2x^2)^2/(3 5) + ...): no cancellation
            double[] term = { x, 0.0 };
            double[] sum = { x, 0.0 };
            for ( int n = 3; term[0] > sum[0] * 0x1p-110; n += 2 ) {
                term = divide(multiply(term, new double[] { 2.0 * x * x, 0.0 }), new double[] { n, 0.0 });
                sum = add(sum, term);
            }
            final double[] value = multiply(slope, sum);
            VALUE_HI[k] = value[0];
            VALUE_LO[k] = value[1];
            SLOPE_HI[k] = slope[0];
            SLOPE_LO[k] = slope[1];
            double hermite = 2.0 * x;
            double previous = 1.0;
            double factorial = 1.0;
            for ( int n = 1; n <= TERMS; n++ ) {
                factorial *= -(n + 1);
                SERIES[k * TERMS + n - 1] = hermite / factorial;
                final double next = 2.0 * x * hermite - 2.0 * n * previous;
                previous = hermite;
                hermite = next;
            }
        }
    }

    private ErfKernel() {
    }

    static double erf(final double x) {
        final double ax = Math.abs(x);
        if ( Double.isNaN(x) ) {
            return x;
        }
        if ( ax >= MAX ) {
            return Math.copySign(1.0, x);
        }
        final int k = (int) Math.rint(ax * STEPS);
        final double h = ax - (double) k / STEPS;
        double series = 0.0;
        for ( int n = TERMS - 1; n >= 0; n-- ) {
            series = h * (series + SERIES[k * TERMS + n]);
        }
        final double step = SLOPE_HI[k] * h;
        final double rest = Math.fma(SLOPE_HI[k], h, -step) + SLOPE_LO[k] * h + step * series;
        final double[] sum = twoSum(VALUE_HI[k], step);
        return Math.copySign(sum[0] + (sum[1] + VALUE_LO[k] + rest), x);
    }

    /** e^x for x >= 0 */
    private static double[] exp(final double x) {
        double[] term = { 1.0, 0.0 };
        double[] sum = { 1.0, 0.0 };
        for ( int n = 1; term[0] > sum[0] * 0x1p-110; n++ ) {
            term = divide(multiply(term, new double[] { x, 0.0 }), new double[] { n, 0.0 });
            sum = add(sum, term);
        }
        return sum;
    }

    //
    // double-double arithmetic: {high, low}
    //

    private static double[] twoSum(final double a, final double b) {
        final double s = a + b;
        final double t = s - a;
        return new double[] { s, (a - (s - t)) + (b - t) };
    }

    private static double[] add(final double[] a, final double[] b) {
        final double[] s = twoSum(a[0], b[0]);
        return twoSum(s[0], s[1] + a[1] + b[1]);
    }

    private static double[] multiply(final double[] a, final double[] b) {
        final double p = a[0] * b[0];
        return twoSum(p, Math.fma(a[0], b[0], -p) + a[0] * b[1] + a[1] * b[0]);
    }

    private static double[] divide(final double[] a, final double[] b) {
        final double q = a[0] / b[0];
        final double[] p = multiply(b, new double[] { q, 0.0 });
        return twoSum(q, (a[0] - p[0] - p[1] + a[1]) / b[0]);
    }
}
