/*
 Copyright (C) 2009 Richard Gomes

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2003 Ferdinando Ametrano
 Copyright (C) 2004 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.math.interpolations;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.finitedifferences.TridiagonalOperator;

import java.util.Arrays;

/**
 * Cubic interpolation between discrete points.
 * <p>
 * Cubic interpolation is fully defined when the ${f_i}$ function values at points ${x_i}$ are supplemented with ${f_i}$
 * function derivative values.
 * <p>
 * Different type of first derivative approximations are implemented, both local and non-local. Local schemes
 * (Fourth-order, Parabolic, Modified Parabolic, Fritsch-Butland, Akima, Kruger) use only $f$ values near $x_i$ to
 * calculate $f_i$. Non-local schemes (Spline with different boundary conditions) use all ${f_i}$ values and obtain
 * ${f_i}$ by solving a linear system of equations. Local schemes produce $C^1$ interpolants, while the spline scheme
 * generates $C^2$ interpolants.
 * <p>
 * Hyman's monotonicity constraint filter is also implemented: it can be applied to all schemes to ensure that in the
 * regions of local monotoniticity of the input (three successive increasing or decreasing values) the interpolating
 * cubic remains monotonic. If the interpolating cubic is already monotonic, the Hyman filter leaves it unchanged
 * preserving all its original features.
 * <p>
 * In the case of $C^2$ interpolants the Hyman filter ensures local monotonicity at the expense of the second derivative
 * of the interpolant which will no longer be continuous in the points where the filter has been applied.
 * <p>
 * While some non-linear schemes (Modified Parabolic, Fritsch-Butland, Kruger) are guaranteed to be locally monotone in
 * their original approximation, all other schemes must be filtered according to the Hyman criteria at the expense of
 * their linearity.
 * <p>
 * See R. L. Dougherty, A. Edelman, and J. M. Hyman, "Nonnegativity-, Monotonicity-, or Convexity-Preserving CubicSpline
 * and Quintic Hermite Interpolation" Mathematics Of Computation, v. 52, n. 186, April 1989, pp. 471-494.
 * <p>
 *
 * @author Richard Gomes
 * The scheme FourthOrder and the boundary condition Periodic are refused, as in C++ v1.44.1
 * (cubicinterpolation.hpp:420-617).
 * @test to be adapted from old ones.
 */
@SuppressWarnings("deprecation")
public class CubicInterpolation extends AbstractInterpolation {

    //
    // public inner enums
    //

    /**
     * Constructor for a CubicSpline interpolation.
     * <p>
     * Interpolations are not instantiated directly by applications, but via a factory class.
     *
     * @see Cubic
     */
    public CubicInterpolation(final Array vx, final Array vy, final DerivativeApprox da, final boolean monotonic,
            final BoundaryCondition leftCondition, final double leftConditionValue,
            final BoundaryCondition rightCondition, final double rightConditionValue) {
        this(vx, vy, da, monotonic, leftCondition, leftConditionValue, rightCondition, rightConditionValue, true);
    }

    /** Without {@code update} the interpolation is not usable until {@link #update()} is called. */
    public CubicInterpolation(final Array vx, final Array vy, final DerivativeApprox da, final boolean monotonic,
            final BoundaryCondition leftCondition, final double leftConditionValue,
            final BoundaryCondition rightCondition, final double rightConditionValue, final boolean update) {
        super.impl = new CubicInterpolationImpl(vx, vy, da, monotonic, leftCondition, leftConditionValue,
                rightCondition, rightConditionValue);
        if ( update ) {
            super.impl.update();
        }
    }

    public Array primitiveConstants() /* @ReadOnly */ {
        return new Array(((CubicInterpolationImpl) (super.impl)).vp_);
    }

    /** Takes effect at the next {@link #update()}. */
    public void updateLeftConditionValue(final double value) {
        ((CubicInterpolationImpl) (super.impl)).leftValue = value;
    }

    /** Takes effect at the next {@link #update()}. */
    public void updateRightConditionValue(final double value) {
        ((CubicInterpolationImpl) (super.impl)).rightValue = value;
    }

    public Array aCoefficients() /* @ReadOnly */ {
        return new Array(((CubicInterpolationImpl) (super.impl)).va_);
    }

    //
    // public constructors
    //

    public Array bCoefficients() /* @ReadOnly */ {
        return new Array(((CubicInterpolationImpl) (super.impl)).vb_);
    }

    //
    // public methods
    //

    public Array cCoefficients() /* @ReadOnly */ {
        return new Array(((CubicInterpolationImpl) (super.impl)).vc_);
    }

    public boolean[] monotonicityAdjustments() /* @ReadOnly */ {
        return ((CubicInterpolationImpl) (super.impl)).ma_.clone();
    }

    public enum DerivativeApprox {
        /**
         * Spline approximation (non-local, non-monotone, linear[?]). Different boundary conditions can be used on the
         * left and right boundaries: see BoundaryCondition.
         */
        Spline,

        /**
         * Overshooting minimization 1st derivative spline (non-local, global).
         * <p>
         * Mirrors C++ {@code CubicInterpolation::SplineOM1} in {@code cubicinterpolation.hpp} (v1.42.1, line 119).
         */
        SplineOM1,

        /**
         * Overshooting minimization 2nd derivative spline (non-local, global).
         * <p>
         * Mirrors C++ {@code CubicInterpolation::SplineOM2} in {@code cubicinterpolation.hpp} (v1.42.1, line 122).
         */
        SplineOM2,

        /**
         * Fourth-order approximation (local, non-monotone, linear)
         */
        FourthOrder,

        /**
         * Parabolic approximation (local, non-monotone, linear)
         */
        Parabolic,

        /**
         * Fritsch-Butland approximation (local, monotone, non-linear)
         */
        FritschButland,

        /**
         * Akima approximation (local, non-monotone, non-linear)
         */
        Akima,

        /**
         * Kruger approximation (local, monotone, non-linear)
         */
        Kruger,

        /**
         * Weighted harmonic mean approximation (local, monotonic, non-linear).
         * <p>
         * Mirrors C++ {@code CubicInterpolation::Harmonic} in {@code cubicinterpolation.hpp} (v1.42.1, line 140).
         */
        Harmonic
    }

    public enum BoundaryCondition {
        /**
         * Make second(-last) point an inactive knot
         */
        NotAKnot,

        /**
         * Match value of end-slope
         */
        FirstDerivative,

        /**
         * Match value of second derivative at end
         */
        SecondDerivative,

        /**
         * Match first and second derivative at either end
         */
        Periodic,

        /**
         * Match end-slope to the slope of the cubic that matches the first four data at the respective end
         */
        Lagrange
    }

    //
    // private inner classes
    //

    private class CubicInterpolationImpl extends AbstractInterpolation.Impl {

        //
        // private final fields
        //

        private final DerivativeApprox da;
        private final boolean monotonic;
        private final BoundaryCondition leftType;
        private final BoundaryCondition rightType;
        private double leftValue;
        private double rightValue;

        private final double[] vx_;
        private final double[] vy_;
        private final double[] vp_;
        private final double[] va_;
        private final double[] vb_;
        private final double[] vc_;
        private final boolean[] ma_; // monotonic adjustments
        private final int n;

        //
        // protected constructors
        //

        protected CubicInterpolationImpl(final Array x, final Array y, final DerivativeApprox da,
                final boolean monotonic, final CubicInterpolation.BoundaryCondition leftCondition,
                final double leftConditionValue, final CubicInterpolation.BoundaryCondition rightCondition,
                final double rightConditionValue) {
            super(x, y);

            this.vx_ = x.$;
            this.vy_ = y.$;

            // an array can be the first part of a longer buffer
            this.n = x.size();

            // The Akima scheme indexes S[2] and S[n-4] while estimating the end derivatives; with three points S has
            // size two and both are out of range. Fail with the reason rather than an index error five frames deep.
            // Mirrors C++ {@code CubicInterpolation::Impl} ({@code ql/math/interpolations/cubicinterpolation.hpp:404}).
            if ( da == DerivativeApprox.Akima ) {
                QL.require(n >= 4, "Akima approximation requires at least 4 points (" + n + " are given)");
            }

            this.vp_ = new double[n - 1];
            this.va_ = new double[n - 1];
            this.vb_ = new double[n - 1];
            this.vc_ = new double[n - 1];
            this.ma_ = new boolean[n];

            this.da = da;
            this.monotonic = monotonic;
            this.leftType = leftCondition;
            this.rightType = rightCondition;
            this.leftValue = leftConditionValue;
            this.rightValue = rightConditionValue;
        }

        //
        // overrides AbstractInterpolation.Impl
        //

        @Override
        public void update() {

            // temporary variables
            final double[] dx = new double[n - 1];
            final double[] S = new double[n - 1];
            double[] tmp = new double[n];

            for ( int i = 0; i < n - 1; ++i ) {
                dx[i] = vx_[i + 1] - vx_[i];
                S[i] = (vy_[i + 1] - vy_[i]) / dx[i];
            }

            // first derivative approximation
            if ( da == CubicInterpolation.DerivativeApprox.Spline ) {
                final TridiagonalOperator L = new TridiagonalOperator(n);
                for ( int i = 1; i < n - 1; ++i ) {
                    L.setMidRow(i, dx[i], 2.0 * (dx[i] + dx[i - 1]), dx[i - 1]);
                    tmp[i] = 3.0 * (dx[i] * S[i - 1] + dx[i - 1] * S[i]);
                }

                // left boundary condition
                switch ( leftType ) {
                case NotAKnot:
                    // ignoring end condition value
                    L.setFirstRow(dx[1] * (dx[1] + dx[0]), (dx[0] + dx[1]) * (dx[0] + dx[1]));
                    tmp[0] = S[0] * dx[1] * (2.0 * dx[1] + 3.0 * dx[0]) + S[1] * dx[0] * dx[0];
                    break;
                case FirstDerivative:
                    L.setFirstRow(1.0, 0.0);
                    tmp[0] = leftValue;
                    break;
                case SecondDerivative:
                    L.setFirstRow(2.0, 1.0);
                    tmp[0] = 3.0 * S[0] - leftValue * dx[0] / 2.0;
                    break;
                case Periodic:
                    // ignoring end condition value
                    throw new LibraryException("this end condition is not implemented yet");
                case Lagrange:
                    // Lagrange boundary condition: first derivative estimated from
                    // a 4-point cubic Lagrange interpolating polynomial.
                    // Mirrors C++ CubicInterpolation::Lagrange case (cubicinterpolation.hpp).
                    // Requires at least 4 points.
                    QL.require(n >= 4, "Lagrange boundary condition requires at least 4 points (" + n + " are given)");
                    L.setFirstRow(1.0, 0.0);
                    tmp[0] = cubicInterpolatingPolynomialDerivative(vx_[0], vx_[1], vx_[2], vx_[3], vy_[0], vy_[1],
                            vy_[2], vy_[3], vx_[0]);
                    break;
                default:
                    throw new LibraryException("unknown end condition");
                }

                // right boundary condition
                switch ( rightType ) {
                case NotAKnot:
                    // ignoring end condition value
                    L.setLastRow(-(dx[n - 2] + dx[n - 3]) * (dx[n - 2] + dx[n - 3]),
                            -dx[n - 3] * (dx[n - 3] + dx[n - 2]));
                    tmp[n - 1] =
                            -S[n - 3] * dx[n - 2] * dx[n - 2] - S[n - 2] * dx[n - 3] * (3.0 * dx[n - 2] + 2.0 * dx[n
                                    - 3]);
                    break;
                case FirstDerivative:
                    L.setLastRow(0.0, 1.0);
                    tmp[n - 1] = rightValue;
                    break;
                case SecondDerivative:
                    L.setLastRow(1.0, 2.0);
                    tmp[n - 1] = 3.0 * S[n - 2] + rightValue * dx[n - 2] / 2.0;
                    break;
                case Periodic:
                    // ignoring end condition value
                    throw new LibraryException("this end condition is not implemented yet");
                case Lagrange:
                    // Lagrange boundary condition: first derivative estimated from
                    // the last 4 points via a 4-point cubic Lagrange polynomial.
                    // Mirrors C++ CubicInterpolation::Lagrange case (cubicinterpolation.hpp).
                    QL.require(n >= 4, "Lagrange boundary condition requires at least 4 points (" + n + " are given)");
                    L.setLastRow(0.0, 1.0);
                    tmp[n - 1] = cubicInterpolatingPolynomialDerivative(vx_[n - 4], vx_[n - 3], vx_[n - 2], vx_[n - 1],
                            vy_[n - 4], vy_[n - 3], vy_[n - 2], vy_[n - 1], vx_[n - 1]);
                    break;
                default:
                    throw new LibraryException("unknown end condition");
                }

                // solve the system
                tmp = L.solveFor(tmp);
            } else if ( da == CubicInterpolation.DerivativeApprox.SplineOM1 ) {
                // Overshooting Minimization (1st derivative variant).
                // Mirrors C++ CubicInterpolation::SplineOM1 case
                // (cubicinterpolation.hpp lines 482-525, v1.42.1).
                final Matrix T = new Matrix(n - 2, n);
                for ( int i = 0; i < n - 2; ++i ) {
                    T.set(i, i, dx[i] / 6.0);
                    T.set(i, i + 1, (dx[i + 1] + dx[i]) / 3.0);
                    T.set(i, i + 2, dx[i + 1] / 6.0);
                }
                final Matrix Smat = new Matrix(n - 2, n);
                for ( int i = 0; i < n - 2; ++i ) {
                    Smat.set(i, i, 1.0 / dx[i]);
                    Smat.set(i, i + 1, -(1.0 / dx[i + 1] + 1.0 / dx[i]));
                    Smat.set(i, i + 2, 1.0 / dx[i + 1]);
                }
                final Matrix Up = new Matrix(n, 2);
                Up.set(0, 0, 1.0);
                Up.set(n - 1, 1, 1.0);
                final Matrix Us = new Matrix(n, n - 2);
                for ( int i = 0; i < n - 2; ++i ) {
                    Us.set(i + 1, i, 1.0);
                }
                final Matrix Z = Us.mul(T.mul(Us).inverse());
                final Matrix I = new Matrix(n, n);
                for ( int i = 0; i < n; ++i ) {
                    I.set(i, i, 1.0);
                }
                final Matrix V = I.sub(Z.mul(T)).mul(Up);
                final Matrix W = Z.mul(Smat);
                final Matrix Q = new Matrix(n, n);
                Q.set(0, 0, 1.0 / (n - 1) * dx[0] * dx[0] * dx[0]);
                Q.set(0, 1, 7.0 / 8.0 * 1.0 / (n - 1) * dx[0] * dx[0] * dx[0]);
                for ( int i = 1; i < n - 1; ++i ) {
                    Q.set(i, i - 1, 7.0 / 8.0 * 1.0 / (n - 1) * dx[i - 1] * dx[i - 1] * dx[i - 1]);
                    Q.set(i, i,
                            1.0 / (n - 1) * dx[i] * dx[i] * dx[i] + 1.0 / (n - 1) * dx[i - 1] * dx[i - 1] * dx[i - 1]);
                    Q.set(i, i + 1, 7.0 / 8.0 * 1.0 / (n - 1) * dx[i] * dx[i] * dx[i]);
                }
                Q.set(n - 1, n - 2, 7.0 / 8.0 * 1.0 / (n - 1) * dx[n - 2] * dx[n - 2] * dx[n - 2]);
                Q.set(n - 1, n - 1, 1.0 / (n - 1) * dx[n - 2] * dx[n - 2] * dx[n - 2]);
                final Matrix J = I.sub(V.mul(V.transpose().mul(Q).mul(V).inverse()).mul(V.transpose()).mul(Q)).mul(W);
                final Array Y = new Array(vy_, n);
                final Array D = J.mul(Y);
                for ( int i = 0; i < n - 1; ++i ) {
                    tmp[i] = (vy_[i + 1] - vy_[i]) / dx[i] - (2.0 * D.get(i) + D.get(i + 1)) * dx[i] / 6.0;
                }
                tmp[n - 1] = tmp[n - 2] + D.get(n - 2) * dx[n - 2] + (D.get(n - 1) - D.get(n - 2)) * dx[n - 2] / 2.0;
            } else if ( da == CubicInterpolation.DerivativeApprox.SplineOM2 ) {
                // Overshooting Minimization (2nd derivative variant).
                // Mirrors C++ CubicInterpolation::SplineOM2 case
                // (cubicinterpolation.hpp lines 526-568, v1.42.1).
                final Matrix T = new Matrix(n - 2, n);
                for ( int i = 0; i < n - 2; ++i ) {
                    T.set(i, i, dx[i] / 6.0);
                    T.set(i, i + 1, (dx[i] + dx[i + 1]) / 3.0);
                    T.set(i, i + 2, dx[i + 1] / 6.0);
                }
                final Matrix Smat = new Matrix(n - 2, n);
                for ( int i = 0; i < n - 2; ++i ) {
                    Smat.set(i, i, 1.0 / dx[i]);
                    Smat.set(i, i + 1, -(1.0 / dx[i + 1] + 1.0 / dx[i]));
                    Smat.set(i, i + 2, 1.0 / dx[i + 1]);
                }
                final Matrix Up = new Matrix(n, 2);
                Up.set(0, 0, 1.0);
                Up.set(n - 1, 1, 1.0);
                final Matrix Us = new Matrix(n, n - 2);
                for ( int i = 0; i < n - 2; ++i ) {
                    Us.set(i + 1, i, 1.0);
                }
                final Matrix Z = Us.mul(T.mul(Us).inverse());
                final Matrix I = new Matrix(n, n);
                for ( int i = 0; i < n; ++i ) {
                    I.set(i, i, 1.0);
                }
                final Matrix V = I.sub(Z.mul(T)).mul(Up);
                final Matrix W = Z.mul(Smat);
                final Matrix Q = new Matrix(n, n);
                Q.set(0, 0, 1.0 / (n - 1) * dx[0]);
                Q.set(0, 1, 1.0 / 2.0 * 1.0 / (n - 1) * dx[0]);
                for ( int i = 1; i < n - 1; ++i ) {
                    Q.set(i, i - 1, 1.0 / 2.0 * 1.0 / (n - 1) * dx[i - 1]);
                    Q.set(i, i, 1.0 / (n - 1) * dx[i] + 1.0 / (n - 1) * dx[i - 1]);
                    Q.set(i, i + 1, 1.0 / 2.0 * 1.0 / (n - 1) * dx[i]);
                }
                Q.set(n - 1, n - 2, 1.0 / 2.0 * 1.0 / (n - 1) * dx[n - 2]);
                Q.set(n - 1, n - 1, 1.0 / (n - 1) * dx[n - 2]);
                final Matrix J = I.sub(V.mul(V.transpose().mul(Q).mul(V).inverse()).mul(V.transpose()).mul(Q)).mul(W);
                final Array Y = new Array(vy_, n);
                final Array D = J.mul(Y);
                for ( int i = 0; i < n - 1; ++i ) {
                    tmp[i] = (vy_[i + 1] - vy_[i]) / dx[i] - (2.0 * D.get(i) + D.get(i + 1)) * dx[i] / 6.0;
                }
                tmp[n - 1] = tmp[n - 2] + D.get(n - 2) * dx[n - 2] + (D.get(n - 1) - D.get(n - 2)) * dx[n - 2] / 2.0;
            } else { // local schemes
                if ( n == 2 ) {
                    tmp[0] = tmp[1] = S[0];
                } else {
                    switch ( da ) {
                    case FourthOrder:
                        throw new LibraryException("FourthOrder not implemented yet");
                    case Parabolic:
                        // Mirrors C++ CubicInterpolation::Parabolic case
                        // (cubicinterpolation.hpp lines 577-584, v1.42.1).
                        // intermediate points
                        for ( int i = 1; i < n - 1; ++i )
                            tmp[i] = (dx[i - 1] * S[i] + dx[i] * S[i - 1]) / (dx[i] + dx[i - 1]);
                        // end points (require n >= 3)
                        tmp[0] = ((2.0 * dx[0] + dx[1]) * S[0] - dx[0] * S[1]) / (dx[0] + dx[1]);
                        tmp[n - 1] =
                                ((2.0 * dx[n - 2] + dx[n - 3]) * S[n - 2] - dx[n - 2] * S[n - 3]) / (dx[n - 2] + dx[n
                                        - 3]);
                        break;
                    case FritschButland:
                        // Fritsch-Butland approximation (local, monotonic, non-linear).
                        // Mirrors C++ CubicInterpolation::FritschButland case
                        // (cubicinterpolation.hpp lines 585-604, v1.42.1).
                        // intermediate points
                        for ( int i = 1; i < n - 1; ++i ) {
                            final double Smin = Math.min(S[i - 1], S[i]);
                            final double Smax = Math.max(S[i - 1], S[i]);
                            if ( Smax + 2.0 * Smin == 0.0 ) {
                                if ( Smin * Smax < 0.0 ) {
                                    tmp[i] = Constants.QL_MIN_REAL;
                                } else if ( Smin * Smax == 0.0 ) {
                                    tmp[i] = 0.0;
                                } else {
                                    tmp[i] = Constants.QL_MAX_REAL;
                                }
                            } else {
                                tmp[i] = 3.0 * Smin * Smax / (Smax + 2.0 * Smin);
                            }
                        }
                        // end points (require n >= 3)
                        tmp[0] = ((2.0 * dx[0] + dx[1]) * S[0] - dx[0] * S[1]) / (dx[0] + dx[1]);
                        tmp[n - 1] =
                                ((2.0 * dx[n - 2] + dx[n - 3]) * S[n - 2] - dx[n - 2] * S[n - 3]) / (dx[n - 2] + dx[n
                                        - 3]);
                        break;
                    case Akima:
                        // Akima approximation (local, non-monotone, non-linear).
                        // Mirrors C++ CubicInterpolation::Akima case
                        // (cubicinterpolation.hpp lines 605-622, v1.42.1).
                        tmp[0] = (Math.abs(S[1] - S[0]) * 2 * S[0] * S[1]
                                + Math.abs(2 * S[0] * S[1] - 4 * S[0] * S[0] * S[1]) * S[0])
                                / (Math.abs(S[1] - S[0]) + Math.abs(2 * S[0] * S[1] - 4 * S[0] * S[0] * S[1]));
                        tmp[1] = (Math.abs(S[2] - S[1]) * S[0] + Math.abs(S[0] - 2 * S[0] * S[1]) * S[1])
                                / (Math.abs(S[2] - S[1]) + Math.abs(S[0] - 2 * S[0] * S[1]));
                        for ( int i = 2; i < n - 2; ++i ) {
                            if ( (S[i - 2] == S[i - 1]) && (S[i] != S[i + 1]) ) {
                                tmp[i] = S[i - 1];
                            } else if ( (S[i - 2] != S[i - 1]) && (S[i] == S[i + 1]) ) {
                                tmp[i] = S[i];
                            } else if ( S[i] == S[i - 1] ) {
                                tmp[i] = S[i];
                            } else if ( (S[i - 2] == S[i - 1]) && (S[i - 1] != S[i]) && (S[i] == S[i + 1]) ) {
                                tmp[i] = (S[i - 1] + S[i]) / 2.0;
                            } else {
                                tmp[i] = (Math.abs(S[i + 1] - S[i]) * S[i - 1]
                                        + Math.abs(S[i - 1] - S[i - 2]) * S[i])
                                        / (Math.abs(S[i + 1] - S[i]) + Math.abs(S[i - 1] - S[i - 2]));
                            }
                        }
                        tmp[n - 2] = (Math.abs(2 * S[n - 2] * S[n - 3] - S[n - 2]) * S[n - 3]
                                + Math.abs(S[n - 3] - S[n - 4]) * S[n - 2])
                                / (Math.abs(2 * S[n - 2] * S[n - 3] - S[n - 2]) + Math.abs(S[n - 3] - S[n - 4]));
                        tmp[n - 1] = (Math.abs(4 * S[n - 2] * S[n - 2] * S[n - 3] - 2 * S[n - 2] * S[n - 3]) * S[n - 2]
                                + Math.abs(S[n - 2] - S[n - 3]) * 2 * S[n - 2] * S[n - 3])
                                / (Math.abs(4 * S[n - 2] * S[n - 2] * S[n - 3] - 2 * S[n - 2] * S[n - 3])
                                        + Math.abs(S[n - 2] - S[n - 3]));
                        break;
                    case Kruger:
                        // intermediate points
                        for ( int i = 1; i < n - 1; ++i ) {
                            if ( S[i - 1] * S[i] < 0.0 ) {
                                tmp[i] = 0.0;
                            } else {
                                tmp[i] = 2.0 / (1.0 / S[i - 1] + 1.0 / S[i]);
                            }
                        }
                        // end points
                        tmp[0] = (3.0 * S[0] - tmp[1]) / 2.0;
                        tmp[n - 1] = (3.0 * S[n - 2] - tmp[n - 2]) / 2.0;
                        break;
                    case Harmonic:
                        // Weighted harmonic mean approximation (local, monotonic, non-linear).
                        // Mirrors C++ CubicInterpolation::Harmonic case
                        // (cubicinterpolation.hpp lines 639-672, v1.42.1).
                        // intermediate points
                        for ( int i = 1; i < n - 1; ++i ) {
                            final double w1 = 2.0 * dx[i] + dx[i - 1];
                            final double w2 = dx[i] + 2.0 * dx[i - 1];
                            if ( S[i - 1] * S[i] <= 0.0 ) {
                                // slope changes sign at point
                                tmp[i] = 0.0;
                            } else {
                                // weighted harmonic mean of S[i] and S[i-1] if they
                                // have the same sign; otherwise 0
                                tmp[i] = (w1 + w2) / (w1 / S[i - 1] + w2 / S[i]);
                            }
                        }
                        // end point [0]
                        tmp[0] = ((2.0 * dx[0] + dx[1]) * S[0] - dx[0] * S[1]) / (dx[1] + dx[0]);
                        if ( tmp[0] * S[0] < 0.0 ) {
                            tmp[0] = 0.0;
                        } else if ( S[0] * S[1] < 0.0 ) {
                            if ( Math.abs(tmp[0]) > Math.abs(3.0 * S[0]) ) {
                                tmp[0] = 3.0 * S[0];
                            }
                        }
                        // end point [n-1]
                        tmp[n - 1] =
                                ((2.0 * dx[n - 2] + dx[n - 3]) * S[n - 2] - dx[n - 2] * S[n - 3]) / (dx[n - 3] + dx[n
                                        - 2]);
                        if ( tmp[n - 1] * S[n - 2] < 0.0 ) {
                            tmp[n - 1] = 0.0;
                        } else if ( S[n - 2] * S[n - 3] < 0.0 ) {
                            if ( Math.abs(tmp[n - 1]) > Math.abs(3.0 * S[n - 2]) ) {
                                tmp[n - 1] = 3.0 * S[n - 2];
                            }
                        }
                        break;
                    default:
                        throw new LibraryException("unknown scheme");
                    }
                }
            }

            Arrays.fill(ma_, false);
            // Hyman monotonicity constrained filter
            if ( monotonic ) {
                double correction;
                double pm, pu, pd, M;
                for ( int i = 0; i < n; ++i ) {
                    if ( i == 0 ) {
                        if ( tmp[i] * S[0] > 0.0 ) {
                            correction = tmp[i] / Math.abs(tmp[i]) * Math.min(Math.abs(tmp[i]), Math.abs(3.0 * S[0]));
                        } else {
                            correction = 0.0;
                        }
                        if ( !Closeness.isClose(correction, tmp[i]) ) {
                            tmp[i] = correction;
                            ma_[i] = true;
                        }
                    } else if ( i == n - 1 ) {
                        if ( tmp[i] * S[n - 2] > 0.0 ) {
                            correction =
                                    tmp[i] / Math.abs(tmp[i]) * Math.min(Math.abs(tmp[i]), Math.abs(3.0 * S[n - 2]));
                        } else {
                            correction = 0.0;
                        }
                        if ( !Closeness.isClose(correction, tmp[i]) ) {
                            tmp[i] = correction;
                            ma_[i] = true;
                        }
                    } else {
                        pm = (S[i - 1] * dx[i] + S[i] * dx[i - 1]) / (dx[i - 1] + dx[i]);
                        M = 3.0 * Math.min(Math.min(Math.abs(S[i - 1]), Math.abs(S[i])), Math.abs(pm));
                        if ( i > 1 ) {
                            if ( (S[i - 1] - S[i - 2]) * (S[i] - S[i - 1]) > 0.0 ) {
                                pd = (S[i - 1] * (2.0 * dx[i - 1] + dx[i - 2]) - S[i - 2] * dx[i - 1]) / (dx[i - 2]
                                        + dx[i - 1]);
                                if ( pm * pd > 0.0 && pm * (S[i - 1] - S[i - 2]) > 0.0 ) {
                                    M = Math.max(M, 1.5 * Math.min(Math.abs(pm), Math.abs(pd)));
                                }
                            }
                        }
                        if ( i < n - 2 ) {
                            if ( (S[i] - S[i - 1]) * (S[i + 1] - S[i]) > 0.0 ) {
                                pu = (S[i] * (2.0 * dx[i] + dx[i + 1]) - S[i + 1] * dx[i]) / (dx[i] + dx[i + 1]);
                                if ( pm * pu > 0.0 && -pm * (S[i] - S[i - 1]) > 0.0 ) {
                                    M = Math.max(M, 1.5 * Math.min(Math.abs(pm), Math.abs(pu)));
                                }
                            }
                        }
                        if ( tmp[i] * pm > 0.0 ) {
                            correction = tmp[i] / Math.abs(tmp[i]) * Math.min(Math.abs(tmp[i]), M);
                        } else {
                            correction = 0.0;
                        }
                        if ( !Closeness.isClose(correction, tmp[i]) ) {
                            tmp[i] = correction;
                            ma_[i] = true;
                        }
                    }
                }
            }

            // cubic coefficients
            for ( int i = 0; i < n - 1; ++i ) {
                va_[i] = tmp[i];
                vb_[i] = (3.0 * S[i] - tmp[i + 1] - 2.0 * tmp[i]) / dx[i];
                vc_[i] = (tmp[i + 1] + tmp[i] - 2.0 * S[i]) / (dx[i] * dx[i]);
            }

            vp_[0] = 0.0;
            for ( int i = 1; i < n - 1; ++i ) {
                vp_[i] = vp_[i - 1] + dx[i - 1] * (vy_[i - 1] + dx[i - 1] * (va_[i - 1] / 2.0 + dx[i - 1] * (
                        vb_[i - 1] / 3.0 + dx[i - 1] * vc_[i - 1] / 4.0)));
            }
        }

        @Override
        public double op(final double val) {
            final int j = locate(val);
            final double dx = val - vx_[j];
            return vy_[j] + dx * (va_[j] + dx * (vb_[j] + dx * vc_[j]));
        }

        @Override
        public double primitive(final double val) {
            final int j = locate(val);
            final double dx = val - vx_[j];
            return vp_[j] + dx * (vy_[j] + dx * (va_[j] / 2.0 + dx * (vb_[j] / 3.0 + dx * vc_[j] / 4.0)));
        }

        @Override
        public double derivative(final double x) {
            final int j = locate(x);
            final double dx = x - vx_[j];
            return va_[j] + (2.0 * vb_[j] + 3.0 * vc_[j] * dx) * dx;
        }

        @Override
        public double secondDerivative(final double val) {
            final int j = locate(val);
            final double dx = val - vx_[j];
            return 2.0 * vb_[j] + 6.0 * vc_[j] * dx;
        }

        /**
         * First derivative of the unique cubic polynomial through (a, u), (b, v), (c, w), (d, z) evaluated at
         * {@code x}.
         * <p>
         * Mirrors C++ {@code cubicInterpolatingPolynomialDerivative} in {@code cubicinterpolation.hpp} lines 807–815.
         * Used by the {@code Lagrange} boundary condition.
         */
        private double cubicInterpolatingPolynomialDerivative(final double a, final double b, final double c,
                final double d, final double u, final double v, final double w, final double z, final double x) {
            return -(((((a - c) * (b - c) * (c - x) * z - (a - d) * (b - d) * (d - x) * w) * (a - x + b - x)
                    + ((a - c) * (b - c) * z - (a - d) * (b - d) * w) * (a - x) * (b - x)) * (a - b)
                    + ((a - c) * (a - d) * v - (b - c) * (b - d) * u) * (c - d) * (c - x) * (d - x)
                    + ((a - c) * (a - d) * (a - x) * v - (b - c) * (b - d) * (b - x) * u) * (c - x + d - x) * (c - d)))
                    / ((a - b) * (a - c) * (a - d) * (b - c) * (b - d) * (c - d));
        }

    }

}
