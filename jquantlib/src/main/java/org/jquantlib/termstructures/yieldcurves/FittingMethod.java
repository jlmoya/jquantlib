/*
 Copyright (C) 2026 JQuantLib migration contributors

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;

/**
 * Base fitting method used to construct a {@link FittedBondDiscountCurve}. C++
 * {@code FittedBondDiscountCurve::FittingMethod}.
 * <p>
 * Derived classes give the number of parameters and the discount factors for a set of them. Between the cut-off times
 * {@link #discount(Array, double)} returns these discount factors; outside it extrapolates at a flat forward rate.
 */
public abstract class FittingMethod implements Cloneable {

    /** Constrains discount function to unity at T=0, if true. */
    protected final boolean constrainAtZero_;
    /** Array of L2 penalties, one for each parameter. */
    private final Array l2_;
    /** Whether or not the weights should be calculated internally. */
    private final boolean calculateWeights_;
    /** Optimization method to be used. If null, Simplex is used. */
    private final OptimizationMethod optimizationMethod_;
    /** Flat-forward extrapolation cutoffs in time. */
    private final double minCutoffTime_;
    private final double maxCutoffTime_;
    /** Internal reference to the FittedBondDiscountCurve instance. */
    protected FittedBondDiscountCurve curve_;
    /** Solution array found from optimization, set in calculate(). */
    protected Array solution_;
    /** Optional guess solution to be passed into the constructor. */
    protected Array guessSolution_;
    /** Cost function used in the optimization routine. */
    protected CostFunction costFunction_;
    /** Array of normalized (duration) weights, one for each bond helper. */
    private Array weights_;
    /** Total iterations used in the optimization routine. */
    private int numberOfIterations_;
    /** Final value for the minimized cost function. */
    private double costValue_;
    /** Error code returned by OptimizationMethod::minimize(). */
    private EndCriteria.Type errorCode_ = EndCriteria.Type.None;
    /** Optimization constraint. */
    private final Constraint constraint_;

    //
    // constructors
    //

    protected FittingMethod(final boolean constrainAtZero, final Array weights,
            final OptimizationMethod optimizationMethod, final Array l2, final double minCutoffTime,
            final double maxCutoffTime, final Constraint constraint) {
        this.constrainAtZero_ = constrainAtZero;
        this.weights_ = weights.clone();
        this.l2_ = l2.clone();
        this.calculateWeights_ = (this.weights_.size() == 0);
        this.optimizationMethod_ = optimizationMethod;
        this.constraint_ = (constraint == null || constraint.empty()) ? new NoConstraint() : constraint;
        this.minCutoffTime_ = minCutoffTime;
        this.maxCutoffTime_ = maxCutoffTime;
    }

    protected FittingMethod(final boolean constrainAtZero, final Array weights,
            final OptimizationMethod optimizationMethod, final Array l2) {
        this(constrainAtZero, weights, optimizationMethod, l2, 0.0, Double.MAX_VALUE, new NoConstraint());
    }

    //
    // public abstract API
    //

    /** Total number of coefficients to fit/solve for. */
    public abstract int size();

    /** Final number of iterations used in the optimization problem. */
    public final int numberOfIterations() {
        return numberOfIterations_;
    }

    /** Final value of the cost function after optimization. */
    public final double minimumCostValue() {
        return costValue_;
    }

    /** Error code of the optimization. */
    public final EndCriteria.Type errorCode() {
        return errorCode_;
    }

    /** Output array of results of the optimization problem. */
    public final Array solution() {
        return solution_.clone();
    }

    /** Whether there is a constraint at zero. */
    public final boolean constrainAtZero() {
        return constrainAtZero_;
    }

    /** Weights being used. */
    public final Array weights() {
        return weights_.clone();
    }

    /** L2 penalties being used. */
    public final Array l2() {
        return l2_.clone();
    }

    /** Optimization method being used (may be null → curve will use Simplex default). */
    public final OptimizationMethod optimizationMethod() {
        return optimizationMethod_;
    }

    /** Optimization constraint. */
    public final Constraint constraint() {
        return constraint_;
    }

    /** Copy with the settings and the results; each curve keeps its own one. */
    @Override
    public FittingMethod clone() {
        try {
            // the arrays are never changed in place
            return (FittingMethod) super.clone();
        } catch ( final CloneNotSupportedException e ) {
            throw new AssertionError(e);
        }
    }

    /**
     * Discount factor at time t. Mirrors C++ inline discount() with flat-forward extrapolation outside [minCutoffTime,
     * maxCutoffTime].
     */
    public final double discount(final Array x, final double t) {
        if ( t < minCutoffTime_ ) {
            return JQuantMath.exp(JQuantMath.log(discountFunction(x, minCutoffTime_)) / minCutoffTime_ * t);
        } else if ( t > maxCutoffTime_ ) {
            return discountFunction(x, maxCutoffTime_) * JQuantMath.exp(
                    (JQuantMath.log(discountFunction(x, maxCutoffTime_ + 1e-4)) - JQuantMath.log(
                            discountFunction(x, maxCutoffTime_))) * 1e4 * (t - maxCutoffTime_));
        } else {
            return discountFunction(x, t);
        }
    }

    //
    // protected hooks for derived classes
    //

    /** Discount function called by FittedBondDiscountCurve. */
    protected abstract double discountFunction(final Array x, final double t);

    /** Rerun every time instruments/referenceDate changes. */
    protected void init() {
        if ( curve_.maxEvaluations() == 0 ) {
            return; // we can skip the rest
        }

        final BondHelper[] helpers = curve_.bondHelpers();
        final int n = helpers.length;
        costFunction_ = new FittingCost(this);

        for ( final BondHelper helper : helpers ) {
            helper.setTermStructure(curve_);
        }

        if ( calculateWeights_ ) {
            final DayCounter dc = curve_.dayCounter();
            final Array weights = new Array(n);
            double squaredSum = 0.0;
            for ( int i = 0; i < n; ++i ) {
                final Bond bond = helpers[i].bond();
                final Bond.Price price = new Bond.Price(helpers[i].quote().currentLink().value(), helpers[i].priceType());
                final Date settlement = bond.settlementDate();
                final double ytm = BondFunctions.yield(bond, price, dc, Compounding.Compounded, Frequency.Annual,
                        settlement);
                final double weight = 1.0 / BondFunctions.duration(bond, ytm, dc, Compounding.Compounded,
                        Frequency.Annual, Duration.Modified, settlement);
                weights.set(i, weight);
                squaredSum += weight * weight;
            }
            weights_ = weights.divAssign(Math.sqrt(squaredSum));
        }

        QL.require(weights_.size() == n, "Given weights do not cover all boostrapping helpers");

        if ( l2_.size() > 0 ) {
            QL.require(l2_.size() == size(), "Given penalty factors do not cover all parameters");
            QL.require(curve_.guessSolution().size() > 0, "L2 penalty requires a guess");
        }
    }

    /** Runs the optimization, or without evaluations takes the parameters of the curve as they are. */
    final void calculate() {
        if ( curve_.maxEvaluations() == 0 ) {
            QL.require(curve_.guessSolution().size() == size(), "wrong number of parameters");
            solution_ = curve_.guessSolution();
            numberOfIterations_ = 0;
            costValue_ = Constants.NULL_REAL;
            errorCode_ = EndCriteria.Type.None;
            return;
        }

        // start with the guess solution, if it exists
        Array x = new Array(size());
        if ( curve_.guessSolution().size() > 0 ) {
            QL.require(curve_.guessSolution().size() == size(), "wrong size for guess");
            x = curve_.guessSolution();
        }

        OptimizationMethod optimization = optimizationMethod_;
        if ( optimization == null ) {
            optimization = new Simplex(curve_.simplexLambda());
        }
        final Problem problem = new Problem(costFunction_, constraint_, x);

        final double rootEpsilon = curve_.accuracy();
        final double functionEpsilon = curve_.accuracy();
        final double gradientNormEpsilon = curve_.accuracy();
        final EndCriteria endCriteria = new EndCriteria(curve_.maxEvaluations(),
                curve_.maxStationaryStateIterations(), rootEpsilon, functionEpsilon, gradientNormEpsilon);

        errorCode_ = optimization.minimize(problem, endCriteria);
        solution_ = problem.currentValue().clone();
        numberOfIterations_ = problem.functionEvaluation();
        costValue_ = problem.functionValue();

        // save the results as the guess solution, in case of recalculation
        curve_.setGuessSolution(solution_);
    }

    /**
     * The squared weighted errors {@code (weight_i * quoteError_i)^2} of the bonds and, if there are penalties, the
     * terms {@code l2_i * (x_i - guess_i)^2} of the parameters.
     */
    private static final class FittingCost extends CostFunction {
        private final FittingMethod method_;

        FittingCost(final FittingMethod method) {
            this.method_ = method;
        }

        @Override
        public double value(final Array x) {
            final Array vals = values(x);
            double squaredError = 0.0;
            for ( int i = 0; i < vals.size(); ++i ) {
                squaredError += vals.get(i);
            }
            return squaredError;
        }

        @Override
        public Array values(final Array x) {
            final BondHelper[] helpers = method_.curve_.bondHelpers();
            final int n = helpers.length;
            final int N = method_.l2_.size();

            // set solution so that the curve represents the current trial; the final solution is set in calculate()
            method_.solution_ = x.clone();

            final Array out = new Array(n + N);
            for ( int i = 0; i < n; ++i ) {
                final double weightedError = method_.weights_.get(i) * helpers[i].quoteError();
                out.set(i, weightedError * weightedError);
            }
            if ( N != 0 ) {
                final Array guess = method_.curve_.guessSolution();
                for ( int i = 0; i < N; ++i ) {
                    final double err = x.get(i) - guess.get(i);
                    out.set(n + i, method_.l2_.get(i) * err * err);
                }
            }
            return out;
        }
    }
}
