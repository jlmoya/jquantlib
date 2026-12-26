/*
Copyright (C)
2008 Praneet Tiwari
2009 Ueli Hofstetter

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

import org.jquantlib.QL;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.methods.lattices.TrinomialTree;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.Parameter;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.time.TimeGrid;

/**
 * Cox-Ingersoll-Ross model class.
 * <p>
 * This class implements the Cox-Ingersoll-Ross model defined by
 * <p>{@latex[ dr_t = k(\theta - r_t)dt + \sqrt{r_t}\sigma dW_t}
 *
 * @author Praneet Tiwari
 * @bug this class was not tested enough to guarantee its functionality.
 * @category shortrate
 */
public class CoxIngersollRoss extends OneFactorAffineModel {
    // private double /*@Real*/ y0_, theta_, k_, sigma_;
    // check this value, arbitrary for now

    private static final String strike_must_be_positive = "strike must be positive";
    private static final String unsupported_option_type = "unsupported option type";

    public CoxIngersollRoss() {
        this(0.05, 0.1, 0.1, 0.1);
    }

    public CoxIngersollRoss(final double /* @Rate */r0, final double /* @Real */theta, final double /* @Real */k,
            final double /* @Real */sigma) {
        this(r0, theta, k, sigma, true);
    }

    /**
     * @param withFellerConstraint whether {@code sigma} must satisfy {@code sigma^2 < 2 k theta}, with the {@code k}
     *                             and {@code theta} given here, also during a calibration
     */
    public CoxIngersollRoss(final double /* @Rate */r0, final double /* @Real */theta, final double /* @Real */k,
            final double /* @Real */sigma, final boolean withFellerConstraint) {
        super(4);
        arguments_.set(0, new ConstantParameter(theta, new PositiveConstraint()));
        arguments_.set(1, new ConstantParameter(k, new PositiveConstraint()));
        arguments_.set(2, new ConstantParameter(sigma,
                withFellerConstraint ? new VolatilityConstraint(k, theta) : new PositiveConstraint()));
        arguments_.set(3, new ConstantParameter(r0, new PositiveConstraint()));
    }

    public CoxIngersollRoss(final double /* @Rate */r0) {
        this(r0, 0.1, 0.1, 0.1, true);
    }

    public CoxIngersollRoss(final double /* @Rate */r0, final double /* @Real */theta) {
        this(r0, theta, 0.1, 0.1, true);
    }

    public CoxIngersollRoss(final double /* @Rate */r0, final double /* @Real */theta, final double /* @Real */k) {
        this(r0, theta, k, 0.1, true);
    }

    // Internal Parameter accessors (Phase 2b WI-3 indirection — replaces
    // the C++ Parameter& reference binding `theta_(arguments_[0]), ...`
    // in coxingersollross.cpp).
    protected Parameter thetaParam() {
        return arguments_.get(0);
    }

    protected Parameter kParam() {
        return arguments_.get(1);
    }

    protected Parameter sigmaParam() {
        return arguments_.get(2);
    }

    protected Parameter r0Param() {
        return arguments_.get(3);
    }

    protected double /* @Real */theta() {
        return thetaParam().get(0.0);
    }

    protected double /* @Real */k() {
        return kParam().get(0.0);
    }

    protected double /* @Real */sigma() {
        return sigmaParam().get(0.0);
    }

    protected double /* @Real */x0() {
        return r0Param().get(0.0);
    }

    //
    // overrides OneFactorModel
    //

    @Override
    public ShortRateDynamics dynamics() {
        return new Dynamics(theta(), k(), sigma(), x0());
    }

    @Override
    public double /* @Real */discountBondOption(final Option.Type type, final double /* @Real */strike,
            final double /* @Time */t, final double /* @Time */s) {
        QL.require(strike > 0.0, strike_must_be_positive);
        final double /* @DiscountFactor */discountT = discountBond(0.0, t, x0());
        final double /* @DiscountFactor */discountS = discountBond(0.0, s, x0());

        if ( t < Constants.QL_EPSILON ) {
            switch ( type ) {
            case Call:
                return Math.max(discountS - strike, 0.0);
            case Put:
                return Math.max(strike - discountS, 0.0);
            default:
                throw new LibraryException(unsupported_option_type); // QA:[RG]::verified
            }
        }

        final double /* @Real */sigma2 = sigma() * sigma();
        final double /* @Real */h = Math.sqrt(k() * k() + 2.0 * sigma2);
        final double /* @Real */b = B(t, s);

        final double /* @Real */rho = 2.0 * h / (sigma2 * (JQuantMath.exp(h * t) - 1.0));
        final double /* @Real */psi = (k() + h) / sigma2;

        final double /* @Real */df = 4.0 * k() * theta() / sigma2;
        final double /* @Real */ncps = 2.0 * rho * rho * x0() * JQuantMath.exp(h * t) / (rho + psi + b);
        final double /* @Real */ncpt = 2.0 * rho * rho * x0() * JQuantMath.exp(h * t) / (rho + psi);

        final NonCentralCumulativeChiSquareDistribution chis = new NonCentralCumulativeChiSquareDistribution(df, ncps);
        final NonCentralCumulativeChiSquareDistribution chit = new NonCentralCumulativeChiSquareDistribution(df, ncpt);

        final double /* @Real */z = JQuantMath.log(A(t, s) / strike) / b;
        final double /*@Real*/ call =
                discountS * chis.op(2.0 * z * (rho + psi + b)) - strike * discountT * chit.op(2.0 * z * (rho + psi));

        // Mirrors v1.42.1 coxingersollross.cpp:119-122 — put-call parity
        // gives the Put leg directly from the Call leg.
        if ( type == Option.Type.Call ) {
            return call;
        } else {
            return call - discountS + strike * discountT;
        }
    }

    @Override
    public Lattice tree(final TimeGrid grid) {
        final TrinomialTree trinomial = new TrinomialTree(dynamics().process(), grid, true);
        return new OneFactorModel.ShortRateTree(trinomial, dynamics(), grid);
    }

    @Override
    protected double /* @Real */A(final double /* @Time */t, final double /* @Time */T) {
        final double /* @Real */sigma2 = sigma() * sigma();
        final double /* @Real */h = Math.sqrt(k() * k() + 2.0 * sigma2);
        final double /* @Real */numerator = 2.0 * h * JQuantMath.exp(0.5 * (k() + h) * (T - t));
        final double /* @Real */denominator = 2.0 * h + (k() + h) * (JQuantMath.exp((T - t) * h) - 1.0);
        final double /* @Real */value = JQuantMath.log(numerator / denominator) * 2.0 * k() * theta() / sigma2;
        return JQuantMath.exp(value);
    }

    @Override
    protected double /* @Real */B(final double /* @Time */t, final double /* @Time */T) {
        final double /* @Real */h = Math.sqrt(k() * k() + 2.0 * sigma() * sigma());
        final double /* @Real */temp = JQuantMath.exp((T - t) * h) - 1.0;
        final double /* @Real */numerator = 2.0 * temp;
        final double /* @Real */denominator = 2.0 * h + (k() + h) * temp;
        final double /* @Real */value = numerator / denominator;
        return value;
    }

    //
    // protected inner classes
    //

    /**
     * Dynamics of the short-rate under the Cox-Ingersoll-Ross model
     * <p>
     * The state variable is the short-rate itself, simulated with the Quadratic Exponential discretization scheme of
     * Leif Andersen, "Efficient Simulation of the Heston Stochastic Volatility Model".
     */
    protected class Dynamics extends ShortRateDynamics {

        public Dynamics(final double /* @Real */theta, final double /* @Real */k, final double /* @Real */sigma,
                final double /* @Real */x0) {
            super(new CoxIngersollRossProcess(k, sigma, x0, theta));
        }

        @Override
        public double /* @Real */variable(final double /* @Time */t, final double /* @Real */r) {
            return r;
        }

        @Override
        public double /* @Real */shortRate(final double /* @Time */t, final double /* @Real */y) {
            return y;
        }
    }

    //
    // private inner classes
    //

    private static class VolatilityConstraint extends Constraint {

        public VolatilityConstraint(final double k, final double theta) {
            super.impl = new Impl() {
                @Override
                public boolean test(final Array params) /* @ReadOnly */ {
                    final double sigma = params.first();
                    return sigma > 0.0 && sigma * sigma < 2.0 * k * theta;
                }
            };
        }
    }

}
