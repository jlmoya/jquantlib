/*
Copyright (C) 2009 Praneet Tiwari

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
package org.jquantlib.model.shortrate.onefactormodels;

import org.jquantlib.instruments.Option;
import org.jquantlib.math.Constants;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.Parameter;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;

import static org.jquantlib.pricingengines.BlackFormula.blackFormula;

/**
 * Vasicek model class
 * <p>
 * This class implements the Vasicek model defined by \f[ dr_t = a(b - r_t)dt + \sigma dW_t , \f] where \f$ a \f$, \f$ b
 * \f$ and \f$ \sigma \f$ are constants; a risk premium \f$ \lambda \f$ can also be specified.
 *
 * @author Praneet Tiwari
 * @category shortrate
 */
public class Vasicek extends OneFactorAffineModel {

    //
    // protected fields
    //

    protected double r0_;

    //
    // public methods
    //

    public Vasicek(/* @Rate */ final double r0, final double a, final double b, final double sigma,
            final double lambda) {
        super(4);
        this.r0_ = r0;
        // Phase 2b WI-3: write Parameters directly into arguments_ so the
        // calibratable vector and the read accessors share one source of
        // truth (replaces C++'s Parameter& reference-binding pattern).
        // See docs/migration/phase2b-design.md §3.3.
        arguments_.set(0, new ConstantParameter(a, new PositiveConstraint()));
        arguments_.set(1, new ConstantParameter(b, new NoConstraint()));
        arguments_.set(2, new ConstantParameter(sigma, new PositiveConstraint()));
        arguments_.set(3, new ConstantParameter(lambda, new NoConstraint()));
    }

    public Vasicek() {
        this(0.05, 0.1, 0.05, 0.01, 0.0);
    }

    public Vasicek(/* @Rate */ final double r0) {
        this(r0, 0.1, 0.05, 0.01, 0.0);
    }

    public Vasicek(/* @Rate */ final double r0, final double a) {
        this(r0, a, 0.05, 0.01, 0.0);
    }

    public Vasicek(/* @Rate */ final double r0, final double a, final double b) {
        this(r0, a, b, 0.01, 0.0);
    }

    public Vasicek(/* @Rate */ final double r0, final double a, final double b, final double sigma) {
        this(r0, a, b, sigma, 0.0);
    }

    //
    // protected methods
    //

    // Internal Parameter accessors (Phase 2b WI-3 indirection — replaces
    // the C++ Parameter& reference binding in the init list). Visibility
    // is protected so subclasses (HullWhite et al., Tasks 3.2-3.4) can
    // read through them without re-deriving the slot indices.
    protected Parameter aParam() {
        return arguments_.get(0);
    }

    protected Parameter bParam() {
        return arguments_.get(1);
    }

    protected Parameter sigmaParam() {
        return arguments_.get(2);
    }

    protected Parameter lambdaParam() {
        return arguments_.get(3);
    }

    // Aligned to v1.42.1 vasicek.hpp lines 54-57: a(), b(), sigma() are
    // declared {@code public} in C++. Elevated from {@code protected} to
    // {@code public} in Phase 2h WI-1 so the modern Fdm framework operators
    // (FdmHullWhiteOp) can read HW model parameters from a different package.
    public double a() /* @ReadOnly */ {
        return aParam().get(0.0);
    }

    public double b() /* @ReadOnly */ {
        return bParam().get(0.0);
    }

    protected double lambda() /* @ReadOnly */ {
        return lambdaParam().get(0.0);
    }

    public double sigma() /* @ReadOnly */ {
        return sigmaParam().get(0.0);
    }

    /**
     * Initial short rate. Mirrors C++ v1.42.1 vasicek.hpp:58 {@code Real r0() const { return r0_; }}.
     * Added Phase 2 L3-D for {@link org.jquantlib.pricingengines.vanilla.AnalyticBlackVasicekEngine}.
     */
    public /* @Rate */ double r0() /* @ReadOnly */ {
        return r0_;
    }

    //
    // implements AffineModel
    //

    @Override
    public double discountBondOption(final Option.Type type, final double strike,
            /* @Time */ final double maturity,
            /* @Time */ final double bondMaturity) /* @ReadOnly */ {
        double v;
        final double _a = a();
        if ( Math.abs(maturity) < Constants.QL_EPSILON )
            v = 0.0;
        else if ( _a < Math.sqrt(Constants.QL_EPSILON) )
            v = sigma() * B(maturity, bondMaturity) * Math.sqrt(maturity);
        else
            v = sigma() * B(maturity, bondMaturity)
                    * Math.sqrt(0.5 * (1.0 - JQuantMath.exp(-2.0 * _a * maturity)) / _a);

        final double /* @Real */f = discountBond(0.0, bondMaturity, r0_);
        final double /* @Real */k = discountBond(0.0, maturity, r0_) * strike;

        return blackFormula(type, k, f, v);
    }

    //
    // implements OneFactorAffineModel
    //

    @Override
    public ShortRateDynamics dynamics() /* @ReadOnly */ {
        return new Dynamics(a(), b(), sigma(), r0_);
    }

    @Override
    protected double A(/* @Time */ final double t, /* @Time */ final double T) /* @ReadOnly */ {
        final double /* @Real */_a = a();
        if ( _a < Math.sqrt(Constants.QL_EPSILON) ) {
            // Limit of the general expression as a -> 0. The Java port returned 0.0 here, which prices every zero
            // bond at zero once the mean reversion is small enough — a silent, badly wrong answer rather than a
            // loud one. Mirrors C++ {@code Vasicek::A}
            // ({@code ql/models/shortrate/onefactormodels/vasicek.cpp}).
            final double /* @Real */sigma2 = sigma() * sigma();
            final double /* @Time */tau = T - t;
            return JQuantMath.exp(-0.5 * lambda() * sigma() * tau * tau + sigma2 * tau * tau * tau / 6.0);
        } else {
            final double /* @Real */sigma2 = sigma() * sigma();
            final double /* @Real */bt = B(t, T);
            return JQuantMath.exp((b() + lambda() * sigma() / _a - 0.5 * sigma2 / (_a * _a)) * (bt - (T - t))
                    - 0.25 * sigma2 * bt * bt / _a);
        }
    }

    @Override
    protected double B(/* @Time */ final double t, /* @Time */ final double T) /* @ReadOnly */ {
        final double /* @Real */_a = a();
        if ( _a < Math.sqrt(Constants.QL_EPSILON) )
            return (T - t);
        else
            // Phase 2i WI-2 B-1: JQuantMath.exp on FdHullWhite hot path.
            return (1.0 - JQuantMath.exp(-_a * (T - t))) / _a;
    }

    //
    // private inner classes
    //

    /**
     * Short-rate dynamics in the %Vasicek model
     * <p>
     * The short-rate follows an Ornstein-Uhlenbeck process with mean \f$ b \f$.
     */
    private final class Dynamics extends ShortRateDynamics {

        //
        // private fields
        //

        private final double a_;
        private final double b_;
        private final double r0_;

        //
        // public methods
        //

        public Dynamics(final double a, final double b, final double sigma, final double r0) {
            super(new OrnsteinUhlenbeckProcess(a, sigma, r0 - b, 0.0));
            this.a_ = a;
            this.b_ = b;
            this.r0_ = r0;
        }

        @Override
        public double variable(/* @Time */ final double t, /* @Rate */ final double r) /* @ReadOnly */ {
            return r - b_;
        }

        @Override
        public double shortRate(/* @Time */ final double t, final double x) /* @ReadOnly */ {
            return x + b_;
        }

    }

}
