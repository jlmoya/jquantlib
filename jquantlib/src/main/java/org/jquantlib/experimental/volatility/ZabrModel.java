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
*/

/*
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.experimental.volatility;

import org.jquantlib.QL;
import org.jquantlib.experimental.finitedifferences.FdmDupire1dOp;
import org.jquantlib.experimental.finitedifferences.FdmZabrOp;
import org.jquantlib.experimental.finitedifferences.Glued1dMesher;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.interpolations.BicubicSplineInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.ode.AdaptiveRungeKutta;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpLayout;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmBackwardSolver;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.termstructures.volatilities.Sabr;

import java.util.Arrays;
import java.util.Collections;

import static org.jquantlib.util.DataFormatters.number;

/**
 * ZABR model: Andreasen and Huge, ZABR - Expansions for the Masses, 2011.
 * <p>
 * The methods with several strikes need them in ascending order. Their results can differ a little from those for one
 * strike at a time: one integration goes on from the strike before, and one grid has room for all of them.
 */
public class ZabrModel {

    private final double expiryTime_;
    private final double forward_;
    private final double alpha_;
    private final double beta_;
    /** {@code nu_} stored after the C++ transformation {@code nu * alpha^(1-gamma)}. */
    private final double nu_;
    private final double rho_;
    private final double gamma_;

    /**
     * Constructor (zabr.cpp lines 42-56). Validates SABR parameters and the extra ZABR-specific {@code gamma >= 0}
     * bound.
     *
     * <p>Note: the stored {@code nu_} is the C++ transformed value
     * {@code nu * alpha^(1 - gamma)} (matches C++ field semantics so that downstream formulas can use {@code nu_}
     * directly).
     */
    public ZabrModel(final double expiryTime, final double forward, final double alpha, final double beta,
            final double nu, final double rho, final double gamma) {
        new Sabr().validateSabrParameters(alpha, beta, nu, rho);
        if ( !(gamma >= 0.0) ) {
            throw new LibraryException("gamma must be non negative: " + number(gamma) + " not allowed");
        }
        if ( !(forward >= 0.0) ) {
            throw new LibraryException("forward must be non negative: " + number(forward) + " not allowed");
        }
        if ( !(expiryTime > 0.0) ) {
            throw new LibraryException("expiry time must be positive: " + number(expiryTime) + " not allowed");
        }

        this.expiryTime_ = expiryTime;
        this.forward_ = forward;
        this.alpha_ = alpha;
        this.beta_ = beta;
        this.nu_ = nu * Math.pow(alpha, 1.0 - gamma); // C++ transformation
        this.rho_ = rho;
        this.gamma_ = gamma;
    }

    public double forward() {
        return forward_;
    }

    public double expiryTime() {
        return expiryTime_;
    }

    public double alpha() {
        return alpha_;
    }

    public double beta() {
        return beta_;
    }

    public double nu() {
        return nu_;
    }

    public double rho() {
        return rho_;
    }

    public double gamma() {
        return gamma_;
    }

    /** The volatility of the Black formula. */
    public double lognormalVolatility(final double strike) {
        return lognormalVolatility(new double[] { strike })[0];
    }

    public double[] lognormalVolatility(final double[] strikes) {
        final double[] result = x(strikes);
        for ( int i = 0; i < strikes.length; ++i ) {
            result[i] = lognormalVolatilityHelper(strikes[i], result[i]);
        }
        return result;
    }

    /** The volatility of the Bachelier formula. */
    public double normalVolatility(final double strike) {
        return normalVolatility(new double[] { strike })[0];
    }

    public double[] normalVolatility(final double[] strikes) {
        final double[] result = x(strikes);
        for ( int i = 0; i < strikes.length; ++i ) {
            result[i] = normalVolatilityHelper(strikes[i], result[i]);
        }
        return result;
    }

    public double localVolatility(final double f) {
        return localVolatility(new double[] { f })[0];
    }

    public double[] localVolatility(final double[] f) {
        final double[] result = x(f);
        for ( int i = 0; i < f.length; ++i ) {
            result[i] = localVolatilityHelper(f[i], result[i]);
        }
        return result;
    }

    /** The price of a call by finite differences with the local volatility. */
    public double fdPrice(final double strike) {
        return fdPrice(new double[] { strike })[0];
    }

    public double[] fdPrice(final double[] strikes) {
        QL.require(strikes.length > 0, "no strikes given");
        final double start = CppMath.min(0.00001, strikes[0] * 0.5);
        final double end = CppMath.max(0.10, strikes[strikes.length - 1] * 1.5);
        final int size = 500;
        final double density = 0.1;
        final int steps = (int) Math.ceil(expiryTime_ * 24);
        final int dampingSteps = 5;

        // Mesher (concentrating around forward)
        final Fdm1dMesher m1 = new Concentrating1dMesher(start, end, size, forward_, density, true);
        final FdmMesherComposite mesher = new FdmMesherComposite(Collections.singletonList(m1));

        // Boundary conditions — empty (matches C++)
        final FdmBoundaryConditionSet boundaries = new FdmBoundaryConditionSet();

        // Layout / size
        final FdmLinearOpLayout layout = mesher.layout();
        final int n = layout.size();

        // Initial values: max(forward - k, 0)
        final Array rhs = new Array(n);
        for ( final FdmLinearOpIterator it : layout ) {
            final double k = mesher.location(it, 0);
            rhs.set(it.index(), Math.max(forward_ - k, 0.0));
        }

        // Local vols at each node
        final Array kArr = mesher.locations(0);
        final double[] nodes = new double[n];
        for ( int i = 0; i < n; ++i ) {
            nodes[i] = kArr.get(i);
        }
        final Array locVol = new Array(localVolatility(nodes));

        // Backward solver — Douglas scheme (matches C++)
        final FdmDupire1dOp op = new FdmDupire1dOp(mesher, locVol);
        final FdmBackwardSolver solver = new FdmBackwardSolver(op, boundaries, null, FdmSchemeDesc.Douglas());
        solver.rollback(rhs, expiryTime_, 0.0, steps, dampingSteps);

        final CubicInterpolation solution = new CubicInterpolation(kArr, rhs,
                CubicInterpolation.DerivativeApprox.Spline, true,
                CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0,
                CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0);
        final double[] result = new double[strikes.length];
        for ( int i = 0; i < strikes.length; ++i ) {
            result[i] = solution.op(strikes[i]);
        }
        return result;
    }

    /**
     * Full FD price under the ZABR 2-factor PDE — mirrors C++ {@code ZabrModel::fullFdPrice(strike)} (zabr.cpp lines
     * 200-310).
     * <p>
     * Builds a 2-D grid: forward direction uses two {@link Concentrating1dMesher} pieces (concentrating around
     * {@code min(forward,strike)} and {@code max(forward,strike)}) glued by {@link Glued1dMesher}; alpha direction uses
     * a single {@link Concentrating1dMesher} concentrating around the initial alpha. Backward integration uses
     * Hundsdorfer scheme via {@link FdmZabrOp}. Solution at {@code (forward, alpha)} is read back through a
     * {@link BicubicSplineInterpolation}.
     */
    public double fullFdPrice(final double strike) {
        // Grid parameter constants — mirror C++ zabr.cpp lines 203-225.
        final double eps = 0.01;
        final double scaleFactor = 1.5;
        final double normInvEps = new InverseCumulativeNormal().op(1.0 - eps);
        // alphaI used for forward-grid scaling — see zabr.cpp line 206.
        final double alphaI = alpha_ * Math.pow(forward_, beta_ - 1.0);
        // nu_ has already been transformed in the constructor (== nu * alpha^(1-gamma)).
        final double sqrtT = Math.sqrt(expiryTime_);
        double v0 = alpha_ * Math.exp(-scaleFactor * normInvEps * sqrtT * nu_);
        double v1 = alpha_ * Math.exp(scaleFactor * normInvEps * sqrtT * nu_);
        double f0 = forward_ * Math.exp(-scaleFactor * normInvEps * sqrtT * alphaI);
        double f1 = forward_ * Math.exp(scaleFactor * normInvEps * sqrtT * alphaI);
        v1 = Math.min(v1, 2.0);
        f0 = Math.min(strike / 2.0, f0);
        f1 = Math.max(strike * 1.5, Math.min(f1, Math.max(2.0, strike * 1.5)));

        final int sizef = 100;
        final int sizev = 100;
        final int steps = (int) (24 * expiryTime_ + 1);
        final int dampingSteps = 5;
        final double densityf = 0.1;
        final double densityv = 0.1;

        if ( !(strike >= f0 && strike <= f1) ) {
            throw new LibraryException("strike (" + number(strike) + ") must be inside pde grid [" + number(f0) + ";"
                    + number(f1) + "]");
        }

        // Forward mesher — two concentrating pieces glued at midpoint
        // x0 = min(forward, strike), x1 = max(forward, strike).
        // Mirror zabr.cpp lines 240-252.
        final double x0 = Math.min(forward_, strike);
        final double x1 = Math.max(forward_, strike);
        final int sizefa = Math.max(4, (int) Math.ceil(((x0 + x1) / 2.0 - f0) / (f1 - f0) * (double) sizef));
        // common point so we can spend one more on the right half (matches C++)
        final int sizefb = sizef - sizefa + 1;

        final Fdm1dMesher mfa = new Concentrating1dMesher(f0, (x0 + x1) / 2.0, sizefa, x0, densityf, true);
        final Fdm1dMesher mfb = new Concentrating1dMesher((x0 + x1) / 2.0, f1, sizefb, x1, densityf, true);
        final Fdm1dMesher mf = new Glued1dMesher(mfa, mfb);

        // Alpha (volatility) mesher concentrating around alpha_.
        final Fdm1dMesher mv = new Concentrating1dMesher(v0, v1, sizev, alpha_, densityv, true);

        final FdmMesherComposite mesher = new FdmMesherComposite(Arrays.asList(mf, mv));
        final FdmLinearOpLayout layout = mesher.layout();
        final int n = layout.size();

        // Initial values (call payoff): max(f - strike, 0). Also collect
        // unique f and v locations (the mesh is a tensor product, so f-locs
        // come from rows where coord[1]==0 and v-locs from coord[0]==0).
        final Array rhs = new Array(n);
        final double[] f_ = new double[mf.size()];
        final double[] v_ = new double[mv.size()];
        for ( final FdmLinearOpIterator iter : layout ) {
            final double f = mesher.location(iter, 0);
            rhs.set(iter.index(), Math.max(f - strike, 0.0));
            if ( iter.coordinates()[1] == 0 ) {
                f_[iter.coordinates()[0]] = mesher.location(iter, 0);
            }
            if ( iter.coordinates()[0] == 0 ) {
                v_[iter.coordinates()[1]] = mesher.location(iter, 1);
            }
        }

        // Boundary conditions — empty (matches C++).
        final FdmBoundaryConditionSet boundaries = new FdmBoundaryConditionSet();

        // Backward solver — Hundsdorfer scheme (matches C++).
        final FdmZabrOp op = new FdmZabrOp(mesher, beta_, nu_, rho_, gamma_);
        final FdmBackwardSolver solver = new FdmBackwardSolver(op, boundaries, null, FdmSchemeDesc.Hundsdorfer());
        solver.rollback(rhs, expiryTime_, 0.0, steps, dampingSteps);

        // Reshape rhs into a Matrix(f_size, v_size) for bicubic interpolation.
        // C++ stores: result(j,i) = rhs[j*sizef+i] for i in f, j in v
        // i.e. row j is the i-th f-value at the j-th v-value.
        // BicubicSplineInterpolation expects vx (length M), vy (length N), Matrix(N,M)
        // with mz(j,i) = z(vx[i], vy[j]). So columns indexed by x (=f), rows by y (=v).
        final int sizeF = f_.length;
        final int sizeV = v_.length;
        final Matrix mz = new Matrix(sizeV, sizeF);
        for ( int j = 0; j < sizeV; ++j ) {
            for ( int i = 0; i < sizeF; ++i ) {
                // rhs flat index: layout uses spacing [1, sizeF],
                // so flat = i*1 + j*sizeF.
                mz.set(j, i, rhs.get(j * sizeF + i));
            }
        }
        final BicubicSplineInterpolation interp = new BicubicSplineInterpolation(new Array(f_), new Array(v_), mz);
        // C++: interpolation->disableExtrapolation(); — read at (forward_, alpha_).
        if ( !(forward_ >= f_[0] && forward_ <= f_[sizeF - 1]) ) {
            throw new LibraryException("forward " + number(forward_) + " outside f-grid [" + number(f_[0]) + ","
                    + number(f_[sizeF - 1]) + "]");
        }
        if ( !(alpha_ >= v_[0] && alpha_ <= v_[sizeV - 1]) ) {
            throw new LibraryException("alpha " + number(alpha_) + " outside v-grid [" + number(v_[0]) + ","
                    + number(v_[sizeV - 1]) + "]");
        }
        return interp.op(forward_, alpha_);
    }

    // ------------------------------------------------------------------
    // Private helpers (mirror C++ ZabrModel:: helpers)
    // ------------------------------------------------------------------

    /**
     * Mirrors C++ {@code lognormalVolatilityHelper} (zabr.cpp lines 58-64).
     */
    private double lognormalVolatilityHelper(final double strike, final double x) {
        if ( Closeness.isClose(strike, forward_) ) {
            return Math.pow(forward_, beta_ - 1.0) * alpha_;
        }
        return Math.log(forward_ / strike) / x;
    }

    /**
     * Mirrors C++ {@code normalVolatilityHelper} (zabr.cpp lines 78-83).
     */
    private double normalVolatilityHelper(final double strike, final double x) {
        if ( Closeness.isClose(strike, forward_) ) {
            return Math.pow(forward_, beta_) * alpha_;
        }
        return (forward_ - strike) / x;
    }

    /**
     * Mirrors C++ {@code localVolatilityHelper} (zabr.cpp lines 97-102).
     */
    private double localVolatilityHelper(final double f, final double x) {
        return alpha_ * Math.pow(Math.abs(f), beta_) / F(y(f), Math.pow(alpha_, gamma_ - 1.0) * x);
    }

    private double[] x(final double[] strikes) {
        final int n = strikes.length;
        QL.require(n > 0, "no strikes given");
        if ( !(strikes[0] > 0.0 || beta_ < 1.0) ) {
            throw new LibraryException("strikes must be positive (" + number(strikes[0]) + ") if beta = 1");
        }
        for ( int i = 1; i < n; ++i ) {
            if ( !(strikes[i] > strikes[i - 1]) ) {
                throw new LibraryException("strikes must be strictly ascending (" + number(strikes[i - 1]) + ","
                        + number(strikes[i]) + ")");
            }
        }
        final double[] result = new double[n];
        if ( Closeness.isClose(gamma_, 1.0) ) {
            for ( int i = 0; i < n; ++i ) {
                final double yy = y(strikes[i]);
                final double J = Math.sqrt(1.0 + nu_ * nu_ * yy * yy - 2.0 * rho_ * nu_ * yy);
                result[i] = Math.log((J + nu_ * yy - rho_) / (1.0 - rho_)) / nu_;
            }
            return result;
        }
        // y falls when the strike rises; from y = 0, at the forward, once up and once down
        int first = n;
        while ( first > 0 && !(y(strikes[first - 1]) > 0.0) ) {
            --first;
        }
        // first is now the number of strikes with y > 0; the first node on the way up is the one before it
        int up = first - 1;
        if ( first < n && Closeness.isClose(y(strikes[first]), 0.0) ) {
            up = first;
        }
        if ( up < 0 ) {
            up = 0;
        }
        final AdaptiveRungeKutta rk = new AdaptiveRungeKutta(1.0e-8, 1.0e-5, 0.0);
        integrate(rk, strikes, result, up, -1);
        integrate(rk, strikes, result, up + 1, 1);
        return result;
    }

    private void integrate(final AdaptiveRungeKutta rk, final double[] strikes, final double[] result,
            final int first, final int step) {
        double y0 = 0.0;
        double u0 = 0.0;
        for ( int i = first; i >= 0 && i < strikes.length; i += step ) {
            final double y1 = y(strikes[i]);
            u0 = rk.solve((final double y, final double u) -> F(y, u), u0, y0, y1);
            y0 = y1;
            result[i] = u0 * Math.pow(alpha_, 1.0 - gamma_);
        }
    }

    /**
     * Mirrors C++ {@code ZabrModel::y(strike)} (zabr.cpp lines 363-375).
     */
    private double y(final double strike) {
        if ( Closeness.isClose(beta_, 1.0) ) {
            return Math.log(forward_ / strike) * Math.pow(alpha_, gamma_ - 2.0);
        }
        final double term = (strike < 0.0)
                ? Math.pow(forward_, 1.0 - beta_) + Math.pow(-strike, 1.0 - beta_)
                : Math.pow(forward_, 1.0 - beta_) - Math.pow(strike, 1.0 - beta_);
        return term * Math.pow(alpha_, gamma_ - 2.0) / (1.0 - beta_);
    }

    /**
     * Mirrors C++ {@code ZabrModel::F(y, u)} (zabr.cpp lines 377-385). RHS of the ODE driving {@code u(y)} for the
     * gamma != 1 case.
     */
    private double F(final double y, final double u) {
        final double A =
                1.0 + (gamma_ - 2.0) * (gamma_ - 2.0) * nu_ * nu_ * y * y + 2.0 * rho_ * (gamma_ - 2.0) * nu_ * y;
        final double B = 2.0 * rho_ * (1.0 - gamma_) * nu_ + 2.0 * (1.0 - gamma_) * (gamma_ - 2.0) * nu_ * nu_ * y;
        final double C = (1.0 - gamma_) * (1.0 - gamma_) * nu_ * nu_;
        return (-B * u + Math.sqrt(B * B * u * u - 4.0 * A * (C * u * u - 1.0))) / (2.0 * A);
    }
}
