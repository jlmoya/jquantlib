/*
 Copyright (C) 2008 Srinivas Hasti

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.methods.finitedifferences;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;

import java.util.*;

import static org.jquantlib.util.DataFormatters.number;

/**
 * @author Srinivas Hasti
 *
 */
// Code Review; Is this the best way ? Code duplication of FiniteDifferenceModel
@SuppressWarnings("unchecked")
public class StandardSystemFiniteDifferenceModel {

    private final ParallelEvolver< TridiagonalOperator, CrankNicolson< TridiagonalOperator > > evolver;
    private final List< Double > stoppingTimes;

    public StandardSystemFiniteDifferenceModel(final List< TridiagonalOperator > L,
            final BoundaryConditionSet< BoundaryCondition< TridiagonalOperator > > bcs,
            final List< Double > stoppingTimes) {
        this.evolver = new StandardSystemFiniteDifferenceModelParallelEvolver(L, bcs);
        // This takes care of removing duplicates
        this.stoppingTimes = new ArrayList<>(new TreeSet<>(stoppingTimes));
    }

    public StandardSystemFiniteDifferenceModel(final List< TridiagonalOperator > L,
            final BoundaryConditionSet< BoundaryCondition< TridiagonalOperator > > bcs) {
        this(L, bcs, new ArrayList<>());
    }

    public ParallelEvolver< TridiagonalOperator, CrankNicolson< TridiagonalOperator > > getEvolver() {
        return evolver;
    }

    public < V extends List< Array > > void rollback(final V a, final/* @Time */double from, final/* @Time */double to,
            final int steps) {
        rollbackImpl(a, from, to, steps, null);
    }

    /*
     * ! solves the problem between the given times, applying a condition at
     * every step. \warning being this a rollback, <tt>from</tt> must be a later
     * time than <tt>to</tt>.
     */
    public List< Array > rollback(final List< Array > a, final/* @Time */double from, final/* @Time */double to,
            final int steps, final StepConditionSet< Array > condition) {
        return rollbackImpl(a, from, to, steps, condition);
    }

    private List< Array > rollbackImpl(List< Array > a, final/* @Time */double from, final/* @Time */double to,
            final int steps, final StepConditionSet< Array > condition) {
        if ( !(from >= to) ) {
            throw new LibraryException("trying to roll back from " + number(from) + " to " + number(to));
        }

        /* @Time */
        final double dt = (from - to) / steps;
        double t = from;
        evolver.setStep(dt);

        if ( condition != null && !stoppingTimes.isEmpty()
                && stoppingTimes.get(stoppingTimes.size() - 1) == from ) {
            condition.applyTo(a, from);
        }

        for ( int i = 0; i < steps; ++i, t -= dt ) {
            /* Time */
            double now = t;
            // the last step ends exactly at the end, so that a stopping time there is not missed
            double next = (i < steps - 1) ? t - dt : to;
            if ( Math.abs(to - next) < Math.sqrt(Constants.QL_EPSILON) ) {
                next = to;
            }
            boolean hit = false;
            for ( int j = stoppingTimes.size() - 1; j >= 0; --j ) {
                if ( next <= stoppingTimes.get(j) && stoppingTimes.get(j) < now ) {
                    // a stopping time was hit
                    hit = true;

                    // perform a small step to stoppingTimes_[j]...
                    evolver.setStep(now - stoppingTimes.get(j));
                    a = evolver.step(a, now);
                    if ( condition != null ) {
                        condition.applyTo(a, stoppingTimes.get(j));
                    }
                    // ...and continue the cycle
                    now = stoppingTimes.get(j);
                }
            }
            // if we did hit...
            if ( hit ) {
                // ...we might have to make a small step to
                // complete the big one...
                if ( now > next ) {
                    evolver.setStep(now - next);
                    a = evolver.step(a, now);
                    if ( condition != null ) {
                        condition.applyTo(a, next);
                    }
                }
                // ...and in any case, we have to reset the
                // evolver to the default step.
                evolver.setStep(dt);
            } else {
                // if we didn't, the evolver is already set to the
                // default step, which is ok for us.
                a = evolver.step(a, now);
                if ( condition != null ) {
                    condition.applyTo(a, next);
                }
            }
        }

        return a;
    }

    //Doing this way so that we can dynamically determine Parameterized types
    static class StandardSystemFiniteDifferenceModelParallelEvolver
            extends ParallelEvolver< TridiagonalOperator, CrankNicolson< TridiagonalOperator > > {

        public StandardSystemFiniteDifferenceModelParallelEvolver(final List< TridiagonalOperator > L,
                final BoundaryConditionSet< BoundaryCondition< TridiagonalOperator > > bcs) {
            super(TridiagonalOperator.class, CrankNicolson.class, L, bcs);
        }
    }
}
