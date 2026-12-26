/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.math.integrals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Tanh-sinh (double exponential) quadrature for holomorphic integrands, also with singularities at the end points.
 *
 * <p>C++ uses {@code boost::math::quadrature::tanh_sinh}; this class follows Boost's algorithm, with the same nodes and
 * the same stopping rule. The tolerance is compared with the error estimate relative to the L1 norm of the integral.
 * As in Boost an upper limit of {@link Constants#QL_MAX_REAL} or more counts as infinite, and so does a lower limit of
 * {@code -QL_MAX_REAL} or less.
 *
 * <p>References:
 * <ul>
 *   <li>H. Takahasi, M. Mori, "Double Exponential Formulas for Numerical
 *       Integration", Publ. RIMS, Kyoto Univ. 9 (1974), 721-741.</li>
 *   <li>D. H. Bailey, K. Jeyabalan, X. S. Li, "A Comparison of Three High-
 *       Precision Quadrature Schemes", Experimental Math. 14 (2005), 317.</li>
 * </ul>
 */
public class TanhSinhIntegral extends Integrator {

    /** C++: {@code std::sqrt(std::numeric_limits<Real>::epsilon())}. */
    public static final double DEFAULT_REL_TOLERANCE = Math.sqrt(Constants.QL_EPSILON);

    public static final int DEFAULT_MAX_REFINEMENTS = 15;

    /** C++: {@code std::numeric_limits<Real>::min() * 4}. */
    public static final double DEFAULT_MIN_COMPLEMENT = 4.0 * Double.MIN_NORMAL;

    private static final double HALF_PI = 0.5 * Math.PI;

    /** Last node on the t axis; Boost's value for double precision. */
    private static final int T_MAX = 6;
    /** Rows that Boost has as tables; only these lose their nodes below the smallest complement. */
    private static final int TABLE_ROWS = 8;
    /** From here on the rows hold {@code x - 1} instead of the abscissa {@code x}. */
    private static final double T_CROSSOVER = tFromAbscissaComplement(0.5);

    /** Rows of all integrators; they do not depend on the arguments of the constructor. */
    private static final List< Row > ROWS = new ArrayList<>();

    private final double relTolerance_;
    private final int maxRefinements_;
    private final Row[] table_ = new Row[TABLE_ROWS];

    /** Nodes and weights that a level adds to the levels before it. Negative abscissas are {@code x - 1}. */
    private record Row(double[] abscissas, double[] weights, int firstComplement) {
        int size() {
            return abscissas.length;
        }
    }

    /** An integrand on (-1, 1); the second argument is the signed distance to the nearer end point. */
    @FunctionalInterface
    private interface Integrand {
        double op(double x, double complement);
    }

    public TanhSinhIntegral() {
        this(DEFAULT_REL_TOLERANCE);
    }

    public TanhSinhIntegral(final double relTolerance) {
        this(relTolerance, DEFAULT_MAX_REFINEMENTS);
    }

    public TanhSinhIntegral(final double relTolerance, final int maxRefinements) {
        this(relTolerance, maxRefinements, DEFAULT_MIN_COMPLEMENT);
    }

    public TanhSinhIntegral(final double relTolerance, final int maxRefinements, final double minComplement) {
        super(Constants.QL_MAX_REAL, Integer.MAX_VALUE);
        this.relTolerance_ = relTolerance;
        this.maxRefinements_ = Math.max(TABLE_ROWS - 1, maxRefinements);
        for ( int i = 0; i < TABLE_ROWS; ++i ) {
            table_[i] = prune(row(i), minComplement);
        }
    }

    @Override
    protected double integrate(final Ops.DoubleOp f, final double a, final double b) {
        if ( Double.isNaN(a) || Double.isNaN(b) || a == Double.POSITIVE_INFINITY || b == Double.NEGATIVE_INFINITY ) {
            throw error("The domain of integration is not sensible; please check the bounds.");
        }
        final boolean infiniteBelow = a <= -Constants.QL_MAX_REAL;
        final boolean infiniteAbove = b >= Constants.QL_MAX_REAL;
        final double infiniteLimit = Math.sqrt(Double.MIN_NORMAL) * 4;
        if ( infiniteBelow && infiniteAbove ) {
            return integrate((t, tc) -> {
                final double inv;
                if ( t > 0.5 ) {
                    inv = 1 / ((2 - tc) * tc);
                } else if ( t < -0.5 ) {
                    inv = 1 / ((2 + tc) * -tc);
                } else {
                    inv = 1 / (1 - t * t);
                }
                return evaluate(f, t * inv) * (1 + t * t) * inv * inv;
            }, infiniteLimit, infiniteLimit, 1.0);
        }
        if ( infiniteAbove ) {
            return integrate((t, tc) -> {
                final double z = t > -0.5 ? 1 / (t + 1) : -1 / tc;
                return evaluate(f, t < 0.5 ? 2 * z + a - 1 : a + tc / (2 - tc)) * z * z;
            }, infiniteLimit, Double.MIN_NORMAL, 2.0);
        }
        if ( infiniteBelow ) {
            return integrate((t, tc) -> {
                final double z = t > -0.5 ? 1 / (t + 1) : -1 / tc;
                return evaluate(f, b - (t < 0.5 ? 2 * z - 1 : tc / (2 - tc))) * z * z;
            }, infiniteLimit, Double.MIN_NORMAL, 2.0);
        }

        final double middle = (a + b) * 0.5;
        final double half = (b - a) * 0.5;
        final double left = a / half;
        final double right = b / half;
        final double smallest = Math.max(Double.MIN_NORMAL, Math.nextUp(Double.MIN_NORMAL / half));
        // an argument next to a limit near zero must not lose its digits
        final boolean smallLeft = Math.abs(a) < 0.5;
        final boolean smallRight = Math.abs(b) < 0.5;
        return integrate((z, zc) -> {
            final double x;
            if ( z < -0.5 ) {
                if ( smallLeft ) {
                    return evaluate(f, half * (left - zc));
                }
                x = a - half * zc;
            } else if ( z > 0.5 ) {
                if ( smallRight ) {
                    return evaluate(f, half * (right - zc));
                }
                x = b - half * zc;
            } else {
                x = middle + half * z;
            }
            checkInside(x != a, "position != a");
            checkInside(x != b, "position != b");
            return evaluate(f, x);
        }, Math.max(Math.nextUp(left) - left, smallest), Math.max(right - Math.nextDown(right), smallest), half);
    }

    /** Integrates {@code f} over (-1, 1) and multiplies integral and error estimate by {@code factor}. */
    private double integrate(final Integrand f, final double leftMinComplement, final double rightMinComplement,
            final double factor) {
        final double[] x0 = table_[0].abscissas();
        final double[] w0 = table_[0].weights();
        double i0 = HALF_PI * f.op(0, 1);
        double l1i0 = Math.abs(i0);

        // leave out the nodes too near to the end points, then those with infinite or insignificant values
        int maxLeftPosition = table_[0].size() - 1;
        int maxRightPosition = maxLeftPosition;
        while ( maxLeftPosition > 1 && Math.abs(x0[maxLeftPosition]) < leftMinComplement ) {
            --maxLeftPosition;
        }
        while ( maxRightPosition > 1 && Math.abs(x0[maxRightPosition]) < rightMinComplement ) {
            --maxRightPosition;
        }
        double yp = left(f, x0[maxLeftPosition]);
        double ym = right(f, x0[maxRightPosition]);
        final double tailTolerance = Math.max(Constants.QL_EPSILON, relTolerance_ * relTolerance_);
        while ( maxLeftPosition > 0 && !Double.isFinite(yp) ) {
            yp = left(f, x0[--maxLeftPosition]);
        }
        while ( maxLeftPosition > 1 && !(Math.abs(yp * w0[maxLeftPosition]) > Math.abs(l1i0 * tailTolerance)) ) {
            yp = left(f, x0[--maxLeftPosition]);
        }
        while ( maxRightPosition > 0 && !Double.isFinite(ym) ) {
            ym = right(f, x0[--maxRightPosition]);
        }
        while ( maxRightPosition > 1 && !(Math.abs(ym * w0[maxRightPosition]) > Math.abs(l1i0 * tailTolerance)) ) {
            ym = right(f, x0[--maxRightPosition]);
        }
        if ( maxLeftPosition == 0 || maxRightPosition == 0 ) {
            throw notFiniteAnywhere();
        }

        i0 += yp * w0[maxLeftPosition] + ym * w0[maxRightPosition];
        l1i0 += Math.abs(yp * w0[maxLeftPosition]) + Math.abs(ym * w0[maxRightPosition]);
        for ( int i = 1; i < x0.length && (i < maxRightPosition || i < maxLeftPosition); ++i ) {
            final boolean complement = x0[i] < 0;
            final double x = complement ? 1 + x0[i] : x0[i];
            final double xc = complement ? x0[i] : x0[i] - 1;
            yp = i < maxRightPosition ? f.op(x, -xc) : 0;
            ym = i < maxLeftPosition ? f.op(-x, xc) : 0;
            i0 += (yp + ym) * w0[i];
            l1i0 += (Math.abs(yp) + Math.abs(ym)) * w0[i];
        }

        int k = 1;
        double i1 = i0;
        double l1i1 = l1i0;
        double h = 1.0;
        double err = 0;
        // how often the error went up instead of down
        int thrashCount = 0;
        while ( k < 4 || k < maxRefinements_ ) {
            i0 = i1;
            i1 = 0.5 * i0;
            l1i1 = 0.5 * l1i1;
            h *= 0.5;
            final Row row = k < TABLE_ROWS ? table_[k] : row(k);
            final double[] xs = row.abscissas();
            final double[] ws = row.weights();

            // a row holds the odd positions only
            int maxLeftIndex = maxLeftPosition - 1;
            maxLeftPosition *= 2;
            int maxRightIndex = maxRightPosition - 1;
            maxRightPosition *= 2;
            if ( xs.length > maxLeftIndex + 1 && Math.abs(xs[maxLeftIndex + 1]) > leftMinComplement ) {
                ++maxLeftPosition;
                ++maxLeftIndex;
            }
            if ( xs.length > maxRightIndex + 1 && Math.abs(xs[maxRightIndex + 1]) > rightMinComplement ) {
                ++maxRightPosition;
                ++maxRightIndex;
            }
            do {
                yp = left(f, xs[maxLeftIndex]);
                if ( Double.isFinite(yp) ) {
                    break;
                }
                if ( maxLeftPosition <= 2 ) {
                    throw notFiniteAnywhere();
                }
                maxLeftPosition -= 2;
                --maxLeftIndex;
            } while ( xs[maxLeftIndex] < 0 );
            final boolean truncateLeft = Math.abs(l1i1 * tailTolerance) > Math.abs(yp * ws[maxLeftIndex]);
            do {
                ym = right(f, xs[maxRightIndex]);
                if ( Double.isFinite(ym) ) {
                    break;
                }
                if ( maxRightPosition <= 2 ) {
                    throw notFiniteAnywhere();
                }
                maxRightPosition -= 2;
                --maxRightIndex;
            } while ( xs[maxRightIndex] < 0 );
            final boolean truncateRight = Math.abs(l1i1 * tailTolerance) > Math.abs(ym * ws[maxRightIndex]);

            double sum = yp * ws[maxLeftIndex] + ym * ws[maxRightIndex];
            double absSum = Math.abs(yp * ws[maxLeftIndex]) + Math.abs(ym * ws[maxRightIndex]);
            // what the two outermost nodes add is the estimate of the error of truncation
            final double endpointError = absSum;
            for ( int j = 0; j < xs.length && (j < maxLeftIndex || j < maxRightIndex); ++j ) {
                final boolean complement = j >= row.firstComplement();
                final double x = complement ? 1 + xs[j] : xs[j];
                final double xc = complement ? xs[j] : xs[j] - 1;
                yp = j >= maxRightIndex ? 0 : f.op(x, -xc);
                ym = j >= maxLeftIndex ? 0 : f.op(-x, xc);
                sum += (yp + ym) * ws[j];
                absSum += (Math.abs(yp) + Math.abs(ym)) * ws[j];
            }
            i1 += sum * h;
            l1i1 += absSum * h;

            ++k;
            final double lastErr = err;
            err = Math.abs(i0 - i1);
            if ( !Double.isFinite(i1) ) {
                throw error("The tanh_sinh quadrature evaluated your function at a singular point and got "
                        + text(i1) + ". Please narrow the bounds of integration or check your function for "
                        + "singularities.");
            }

            if ( err * 1.5 > lastErr && k > 4 ) {
                // probably just thrashing, a terrible error, a precision that isn't there, or a significant
                // area next to the end points that the nodes cannot reach
                if ( ++thrashCount > 1 && lastErr < 1e-3 || thrashCount > 2
                        || lastErr < Math.sqrt(Constants.QL_EPSILON) || Math.abs(endpointError / sum) > err ) {
                    i1 = i0;
                    err = lastErr + endpointError;
                    break;
                }
            }

            if ( err <= Math.abs(relTolerance_ * l1i1) && k >= 4 ) {
                // the integrand must not grow towards an end point where nodes were left out
                if ( leftOut(xs, maxLeftIndex, leftMinComplement) ) {
                    checkFalling(left(f, xs[maxLeftIndex]) * ws[maxLeftIndex],
                            left(f, xs[maxLeftIndex - 1]) * ws[maxLeftIndex - 1]);
                }
                if ( leftOut(xs, maxRightIndex, rightMinComplement) ) {
                    checkFalling(right(f, xs[maxRightIndex]) * ws[maxRightIndex],
                            right(f, xs[maxRightIndex - 1]) * ws[maxRightIndex - 1]);
                }
                err += endpointError;
                break;
            }

            if ( truncateLeft && maxLeftPosition > 1 ) {
                --maxLeftPosition;
            }
            if ( truncateRight && maxRightPosition > 1 ) {
                --maxRightPosition;
            }
        }
        setAbsoluteError(err * factor);
        return factor * i1;
    }

    private double evaluate(final Ops.DoubleOp f, final double x) {
        increaseNumberOfEvaluations(1);
        return f.op(x);
    }

    private static double left(final Integrand f, final double complement) {
        return f.op(-1 - complement, complement);
    }

    private static double right(final Integrand f, final double complement) {
        return f.op(1 + complement, -complement);
    }

    private static boolean leftOut(final double[] xs, final int maxIndex, final double minComplement) {
        return maxIndex > 0 && maxIndex < xs.length - 1 && Math.abs(xs[maxIndex + 1]) > minComplement;
    }

    private static void checkFalling(final double last, final double lastButOne) {
        if ( Math.abs(last) > Math.abs(lastButOne) ) {
            throw error("The tanh_sinh quadrature evaluated your function at a singular point and got " + text(last)
                    + ". Integration bounds were automatically narrowed, but the integral was found to be "
                    + "increasing at the new endpoint.  Please check your function, and consider providing a 2-argument functor.");
        }
    }

    private static void checkInside(final boolean inside, final String condition) {
        if ( !inside ) {
            throw new LibraryException("Boost assertion failed: " + condition);
        }
    }

    private static LibraryException notFiniteAnywhere() {
        return error("The tanh_sinh quadrature found your function to be non-finite everywhere! "
                + "Please check your function for singularities.");
    }

    private static LibraryException error(final String message) {
        return new LibraryException("Error in function tanh_sinh<double>::integrate: " + message);
    }

    private static String text(final double x) {
        return Double.isNaN(x) ? "nan" : Double.isInfinite(x) ? (x > 0 ? "inf" : "-inf") : String.valueOf(x);
    }

    /** Drops the nodes nearer to an end point than {@code minComplement}. */
    private static Row prune(final Row row, final double minComplement) {
        if ( !(minComplement > DEFAULT_MIN_COMPLEMENT) ) {
            return row;
        }
        // std::lower_bound; the first values of a row are no complements and not in its order
        int first = 0;
        int length = row.size();
        while ( length > 0 ) {
            final int half = length / 2;
            if ( Math.abs(row.abscissas()[first + half]) > minComplement ) {
                first += half + 1;
                length -= half + 1;
            } else {
                length = half;
            }
        }
        return new Row(Arrays.copyOf(row.abscissas(), first), Arrays.copyOf(row.weights(), first),
                row.firstComplement());
    }

    private static Row row(final int n) {
        synchronized ( ROWS ) {
            while ( ROWS.size() <= n ) {
                ROWS.add(newRow(ROWS.size()));
            }
            return ROWS.get(n);
        }
    }

    private static Row newRow(final int n) {
        final double h = Math.scalb(1.0, -n);
        // the first row has all multiples of its step, both ends included, the others the odd ones only
        final int size = n == 0 ? T_MAX + 1 : T_MAX << n - 1;
        final double[] abscissas = new double[size];
        final double[] weights = new double[size];
        int firstComplement = 0;
        for ( int i = 0; i < size; ++i ) {
            final double t = n == 0 ? i : (2 * i + 1) * h;
            final double u = HALF_PI * JQuantMath.sinh(t);
            final double cosh = JQuantMath.cosh(u);
            if ( t < T_CROSSOVER ) {
                ++firstComplement;
                abscissas[i] = JQuantMath.tanh(u);
            } else {
                abscissas[i] = -1 / (JQuantMath.exp(u) * cosh);
            }
            weights[i] = HALF_PI * JQuantMath.cosh(t) / (cosh * cosh);
        }
        return new Row(abscissas, weights, firstComplement);
    }

    private static double tFromAbscissaComplement(final double x) {
        final double l = JQuantMath.log(2 - x) - JQuantMath.log(x);
        return JQuantMath.log((Math.sqrt(l * l + Math.PI * Math.PI) + l) / Math.PI);
    }
}
