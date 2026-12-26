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

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.transcendental.JQuantMath;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Exp-sinh quadrature for holomorphic integrands on a half-infinite interval.
 *
 * <p>C++ uses {@code boost::math::quadrature::exp_sinh}; this class follows Boost's algorithm, with the same nodes and
 * the same stopping rule. The tolerance is compared with the error estimate relative to the L1 norm of the integral.
 * As in Boost an upper limit of {@link Constants#QL_MAX_REAL} or more counts as infinite, and so does a lower limit of
 * {@code -QL_MAX_REAL} or less. Finite and doubly infinite intervals are rejected.
 */
public class ExpSinhIntegral extends Integrator {

    private static final double HALF_PI = 0.5 * Math.PI;
    private static final double TWO_DIV_PI = 2.0 / Math.PI;

    /** First node on the t axis; Boost's value for double precision. */
    private static final double T_MIN = -6.1640625;
    /** Rows that Boost has as tables. They reach further to the right than the rows computed on demand. */
    private static final int TABLE_ROWS = 8;
    private static final double T_MAX_TABLE = JQuantMath.log(
            2.0 * TWO_DIV_PI * JQuantMath.log(2.0 * TWO_DIV_PI * Math.sqrt(Constants.QL_MAX_REAL)));

    private final double relTolerance;
    private final double[][] abscissas;
    private final double[][] weights;

    public ExpSinhIntegral() {
        this(Math.sqrt(Constants.QL_EPSILON));
    }

    public ExpSinhIntegral(final double relTolerance) {
        this(relTolerance, 9);
    }

    public ExpSinhIntegral(final double relTolerance, final int maxRefinements) {
        super(Constants.QL_MAX_REAL, Integer.MAX_VALUE);
        this.relTolerance = relTolerance;
        final int rows = Math.max(TABLE_ROWS, maxRefinements + 1);
        this.abscissas = new double[rows][];
        this.weights = new double[rows][];
    }

    /** Integrates {@code f} from zero to infinity. */
    public double integrate(final Ops.DoubleOp f) {
        setNumberOfEvaluations(0);
        if (!(Math.abs(relTolerance) <= 1.0)) {
            throw new LibraryException("The tolerance provided (" + number(relTolerance) + ") is unusually large");
        }
        return integrateHalfLine(f);
    }

    @Override
    protected double integrate(final Ops.DoubleOp f, final double a, final double b) {
        QL.require(!Double.isNaN(a) && !Double.isNaN(b), "NaN supplied as one limit of integration");
        final boolean infiniteBelow = a <= -Constants.QL_MAX_REAL;
        final boolean infiniteAbove = b >= Constants.QL_MAX_REAL;
        QL.require(infiniteBelow != infiniteAbove, "exp_sinh is for half infinite integrals");

        if (infiniteBelow) {
            return integrateHalfLine(t -> f.op(b - t));
        }
        return integrateHalfLine(a == 0.0 ? f : t -> f.op(t + a));
    }

    private double integrateHalfLine(final Ops.DoubleOp f) {
        double minAbscissa = 0.0;
        double maxAbscissa = Constants.QL_MAX_REAL;

        // two first estimates of the integral
        ensureRow(0);
        double i0 = 0.0;
        double l1i0 = 0.0;
        for (int i = 0; i < abscissas[0].length; ++i) {
            final double y = evaluate(f, abscissas[0][i]);
            final double last = i0;
            i0 += y * weights[0][i];
            l1i0 += Math.abs(y) * weights[0][i];
            if (last == i0 && Math.abs(i0) != 0.0) {
                maxAbscissa = abscissas[0][i];
                break;
            }
        }

        ensureRow(1);
        final double[] row1 = abscissas[1];
        double i1 = i0;
        double l1i1 = l1i0;
        boolean haveFirst = false;
        int first = 0;
        for (int i = 0; i < row1.length && row1[i] < maxAbscissa; ++i) {
            final double y = evaluate(f, row1[i]);
            final double last = i1;
            i1 += y * weights[1][i];
            l1i1 += Math.abs(y) * weights[1][i];
            if (!haveFirst && last == i1) {
                // the sum did not change: skip the nodes on the left from now on
                if (i < row1.length - 1 && row1[i + 1] > maxAbscissa) {
                    haveFirst = true;
                } else {
                    minAbscissa = row1[i];
                    first = i;
                }
            } else {
                haveFirst = true;
            }
        }

        if (i0 == 0.0) {
            // nothing found yet, look everywhere once more
            minAbscissa = 0.0;
            maxAbscissa = Constants.QL_MAX_REAL;
        }

        i1 *= 0.5;
        l1i1 *= 0.5;
        double err = Math.abs(i0 - i1);

        for (int i = 2; i < abscissas.length; ++i) {
            i0 = i1;
            l1i0 = l1i1;
            i1 = 0.5 * i0;
            l1i1 = 0.5 * l1i0;

            ensureRow(i);
            final double[] x = abscissas[i];
            final double[] w = weights[i];
            first = first == 0 ? 0 : 2 * first - 1;
            int j = first;
            while (x[j] < minAbscissa) {
                ++j;
            }
            double sum = 0.0;
            double absSum = 0.0;
            for (; j < x.length && x[j] < maxAbscissa; ++j) {
                final double y = evaluate(f, x[j]);
                sum += y * w[j];
                absSum += Math.abs(y) * w[j];
            }

            final double h = step(i);
            i1 += sum * h;
            l1i1 += absSum * h;
            err = Math.abs(i0 - i1);
            if (!(Math.abs(l1i1) <= Constants.QL_MAX_REAL)) {
                throw new LibraryException(
                        "The exp_sinh quadrature evaluated your function at a singular point and returned "
                        + number(l1i1));
            }
            if (err <= relTolerance * l1i1) {
                break;
            }
        }

        setAbsoluteError(err);
        return i1;
    }

    private double evaluate(final Ops.DoubleOp f, final double x) {
        increaseNumberOfEvaluations(1);
        return f.op(x);
    }

    private static double step(final int row) {
        return 1.0 / (1L << row);
    }

    /** Nodes and weights that row {@code row} adds to the rows before it. */
    private void ensureRow(final int row) {
        if (abscissas[row] != null) {
            return;
        }
        final double h = step(row);
        final double tMax = row < TABLE_ROWS ? T_MAX_TABLE : T_MIN + 12.0;
        final int l = row == 0 ? 1 : 2;

        int n = 0;
        double t = T_MIN;
        while (t + l * h < tMax) {
            t = node(row, n++, h);
        }
        final double[] x = new double[n];
        final double[] w = new double[n];
        for (int j = 0; j < n; ++j) {
            t = node(row, j, h);
            x[j] = JQuantMath.exp(HALF_PI * JQuantMath.sinh(t));
            w[j] = JQuantMath.cosh(t) * HALF_PI * x[j];
        }
        abscissas[row] = x;
        weights[row] = w;
    }

    private static double node(final int row, final int j, final double h) {
        return T_MIN + (row == 0 ? j : 2 * j + 1) * h;
    }
}
