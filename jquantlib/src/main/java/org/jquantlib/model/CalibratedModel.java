/*
Copyright (C) 2009 Ueli Hofstetter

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

package org.jquantlib.model;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.*;
import org.jquantlib.util.DefaultObservable;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Calibrated model class
 *
 * @author Ueli Hofstetter
 */
@QualityAssurance( quality = Quality.Q3_DOCUMENTATION, version = Version.V097, reviewers = "Richard Gomes" )
@SuppressWarnings("deprecation")
public abstract class CalibratedModel implements Observer, Observable {

    //
    // protected fields
    //
    // Phase 2x A.4: WeakReferenceObservable to break cumulative
    // observer-list bleed across tests.
    private final DefaultObservable delegatedObservable = new org.jquantlib.util.WeakReferenceObservable(this);
    protected List< Parameter > arguments_;
    protected Constraint constraint_;

    //
    // public methods
    //
    protected EndCriteria.Type shortRateEndCriteria_;
    protected Array problemValues_ = new Array(0);
    protected int functionEvaluation_;

    public CalibratedModel(final int nArguments) {
        this.arguments_ = new ArrayList<>(nArguments);
        // Pre-fill the slots with NullParameter so subclasses can use
        // arguments_.set(i, ...) per the C++ Parameter& reference-binding
        // pattern. Phase 2b WI-3 indirection: without pre-fill, set(i, ...)
        // throws IndexOutOfBoundsException because new ArrayList(capacity)
        // sets capacity but leaves size 0.
        for ( int i = 0; i < nArguments; i++ ) {
            this.arguments_.add(new NullParameter());
        }
        this.constraint_ = new PrivateConstraint(arguments_);
        this.shortRateEndCriteria_ = EndCriteria.Type.None;
    }

    /** Calibrates to a set of market instruments with equal weights. */
    public void calibrate(final List< ? extends CalibrationHelper > instruments, final OptimizationMethod method,
            final EndCriteria endCriteria) {
        calibrate(instruments, method, endCriteria, new NoConstraint());
    }

    public void calibrate(final List< ? extends CalibrationHelper > instruments, final OptimizationMethod method,
            final EndCriteria endCriteria, final Constraint additionalConstraint) {
        calibrate(instruments, method, endCriteria, additionalConstraint, null);
    }

    public void calibrate(final List< ? extends CalibrationHelper > instruments, final OptimizationMethod method,
            final EndCriteria endCriteria, final Constraint additionalConstraint, final double[] weights) {
        calibrate(instruments, method, endCriteria, additionalConstraint, weights, null);
    }

    /**
     * Calibrates to a set of market instruments, usually caps or swaptions.
     *
     * @param additionalConstraint a constraint that must hold in addition to those of the model
     * @param weights              one weight for each instrument; {@code null} or empty for equal weights
     * @param fixParameters        which parameters stay as they are; {@code null} or empty for none
     */
    public void calibrate(final List< ? extends CalibrationHelper > instruments, final OptimizationMethod method,
            final EndCriteria endCriteria, final Constraint additionalConstraint, final double[] weights,
            final boolean[] fixParameters) {

        QL.require(!instruments.isEmpty(), "no instruments provided");

        final Constraint c = additionalConstraint.empty()
                ? constraint_
                : new CompositeConstraint(constraint_, additionalConstraint);

        QL.require(weights == null || weights.length == 0 || weights.length == instruments.size(),
                "mismatch between number of instruments (" + instruments.size() + ") and weights ("
                        + (weights == null ? 0 : weights.length) + ")");

        final double[] w = weights == null || weights.length == 0 ? new double[instruments.size()] : weights.clone();
        if ( weights == null || weights.length == 0 ) {
            Arrays.fill(w, 1.0);
        }

        final Array prms = params();
        QL.require(fixParameters == null || fixParameters.length == 0 || fixParameters.length == prms.size(),
                "mismatch between number of parameters (" + prms.size() + ") and fixed-parameter specs ("
                        + (fixParameters == null ? 0 : fixParameters.length) + ")");
        final Projection proj = new Projection(prms,
                fixParameters == null || fixParameters.length == 0 ? new boolean[prms.size()] : fixParameters);

        final CalibrationFunction f = new CalibrationFunction(instruments, w, proj);
        final Problem prob = new Problem(f, new ProjectedConstraint(c, proj), proj.project(prms));
        shortRateEndCriteria_ = method.minimize(prob, endCriteria);
        final Array result = new Array(prob.currentValue());
        setParams(proj.include(result));
        problemValues_ = prob.values(result);
        functionEvaluation_ = prob.functionEvaluation();

        notifyObservers();
    }

    public double value(final Array params, final List< ? extends CalibrationHelper > instruments) {
        return new CalibrationFunction(instruments, ones(instruments.size()), new Projection(params)).value(params);
    }

    private static double[] ones(final int n) {
        final double[] result = new double[n];
        Arrays.fill(result, 1.0);
        return result;
    }

    public final Constraint constraint() /* @ReadOnly */ {
        return this.constraint_;
    }

    /** the weighted errors of the instruments after the last calibration */
    public Array problemValues() {
        return problemValues_;
    }

    /** how often the last calibration evaluated its function */
    public int functionEvaluation() {
        return functionEvaluation_;
    }

    /**
     * <p>returns end criteria result </p>
     */
    public EndCriteria.Type endCriteria() {
        return this.shortRateEndCriteria_;
    }

    /**
     * <p>Returns array of arguments on which calibration is done. </p>
     */
    public Array params() /* @ReadOnly */ {
        int size = 0;
        for ( int i = 0; i < arguments_.size(); i++ ) {
            size += arguments_.get(i).size();
        }
        final Array params = new Array(size);
        int k = 0;
        for ( int i = 0; i < arguments_.size(); i++ ) {
            for ( int j = 0; j < arguments_.get(i).size(); j++, k++ ) {
                final double value = arguments_.get(i).params().get(j);
                params.set(k, value);
            }
        }
        return params;
    }

    //
    // protected methods
    //

    public void setParams(final Array params) {

        int k = 0;
        for ( final Parameter argument : arguments_ ) {
            for ( int j = 0; j < argument.size(); j++, k++ ) {
                QL.require(k < params.size(), "parameter array too small");
                argument.setParam(j, params.get(k));
            }
        }
        QL.require(k == params.size(), "parameter array too big!");
        generateArguments();
        notifyObservers();
    }

    //
    // implements Observer
    //

    protected void generateArguments() {
        // nothing
    }

    //
    // implements Observable
    //

    /**
     * This method must be implemented in derived classes.
     * <p>
     * An instance of Observer does not call this method directly: instead, it will be called by the observables the
     * instance registered with when they need to notify any changes.
     */
    @Override
    public void update() {
        generateArguments();
        notifyObservers();
    }

    @Override
    public void addObserver(final org.jquantlib.util.Observer observer) {
        delegatedObservable.addObserver(observer);

    }

    @Override
    public int countObservers() {
        return delegatedObservable.countObservers();
    }

    @Override
    public void deleteObserver(final org.jquantlib.util.Observer observer) {
        delegatedObservable.deleteObserver(observer);

    }

    @Override
    public void deleteObservers() {
        delegatedObservable.deleteObservers();
    }

    @Override
    public List< org.jquantlib.util.Observer > getObservers() {
        return delegatedObservable.getObservers();
    }

    @Override
    public void notifyObservers() {
        delegatedObservable.notifyObservers();
    }

    @Override
    public void notifyObservers(final Object arg) {
        delegatedObservable.notifyObservers(arg);

    }

    //
    // private inner classes
    //

    private final class CalibrationFunction extends CostFunction {

        private final List< ? extends CalibrationHelper > instruments;
        private final double[] weights;
        private final Projection projection;

        CalibrationFunction(final List< ? extends CalibrationHelper > instruments, final double[] weights,
                final Projection projection) {
            this.instruments = instruments;
            this.weights = weights.clone();
            this.projection = projection;
        }

        @Override
        public double value(final Array params) /* @ReadOnly */ {
            setParams(projection.include(params));

            double value = 0.0;
            for ( int i = 0; i < instruments.size(); i++ ) {
                final double diff = instruments.get(i).calibrationError();
                value += diff * diff * weights[i];
            }

            return Math.sqrt(value);
        }

        /**
         * <p>method to overload to compute the cost function values in x </p>
         */
        @Override
        public Array values(final Array params) /* @ReadOnly */ {
            setParams(projection.include(params));

            final Array values = new Array(instruments.size());
            for ( int i = 0; i < instruments.size(); i++ ) {
                final double value = instruments.get(i).calibrationError() * Math.sqrt(weights[i]);
                values.set(i, value);
            }
            return values;
        }

        /**
         * Default epsilon for finite difference method:
         */
        @Override
        public double finiteDifferenceEpsilon() /* @ReadOnly */ {
            return 1e-6;
        }
    }

    private final class PrivateConstraint extends Constraint {

        //
        // public constructors
        //

        public PrivateConstraint(final List< Parameter > arguments) {
            super.impl = new Impl(arguments);
        }

        //
        // private inner classes
        //

        /**
         * Base class for constraint implementations.
         */
        private class Impl extends Constraint.Impl {

            //
            // private fields
            //

            private final List< Parameter > arguments;

            //
            // private constructors
            //

            private Impl(final List< Parameter > arguments) {
                this.arguments = arguments;
            }

            //
            // public abstract methods
            //

            /**
             * Tests if params satisfy the constraint.
             */
            @Override
            public boolean test(final Array params) /* @ReadOnly */ {
                int k = 0;
                for ( int i = 0; i < arguments_.size(); i++ ) {
                    final int size = arguments_.get(i).size();
                    final Array testParams = new Array(size);
                    for ( int j = 0; j < size; j++, k++ ) {
                        testParams.set(j, params.get(k));
                    }
                    if ( !arguments_.get(i).testParams(testParams) )
                        return false;
                }
                return true;
            }

            @Override
            public Array upperBound(final Array params) /* @ReadOnly */ {
                return bounds(params, Constraint::upperBound);
            }

            @Override
            public Array lowerBound(final Array params) /* @ReadOnly */ {
                return bounds(params, Constraint::lowerBound);
            }

            /** The bounds of each argument's own constraint, one after another. */
            private Array bounds(final Array params, final BiFunction< Constraint, Array, Array > bound) {
                final double[] result = new double[params.size()];
                int k = 0;
                for ( final Parameter argument : arguments_ ) {
                    final double[] own = Arrays.copyOfRange(params.$, k, k + argument.size());
                    System.arraycopy(bound.apply(argument.constraint, new Array(own)).$, 0, result, k, own.length);
                    k += own.length;
                }
                return new Array(result);
            }
        }
    }

}
