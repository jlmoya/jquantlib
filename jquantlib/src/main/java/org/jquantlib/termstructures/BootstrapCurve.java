/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2005 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures;

import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.time.Date;

import java.util.List;

/**
 * What {@link IterativeBootstrap} and the global bootstrap need from a curve: its helpers, a place for the nodes, and
 * the rules of its kind of data, which are the traits of C++.
 *
 * @param <H> the kind of helper
 */
public interface BootstrapCurve< H extends BootstrapHelper< ? > > {

    /** The helpers of the curve; {@link IterativeBootstrap} sorts them. */
    List< H > instruments();

    Interpolator interpolator();

    double accuracy();

    /** Whether the reference date follows the evaluation date. */
    boolean isMoving();

    double timeFromReference(Date date);

    /** Subscribes the curve to the sources of the helper. */
    void observe(H helper);

    /** Gives the curve to the helper. */
    void link(H helper);

    /** Gives the curve its nodes; the bootstrap goes on changing the arrays afterwards. */
    void setNodes(Date[] dates, double[] times, double[] data, Date maxDate);

    void setInterpolation(Interpolation interpolation);

    /** The date of the first node. */
    Date initialDate();

    /** The value of the first node. */
    double initialValue();

    /**
     * Where the search for node {@code i} starts.
     *
     * @param validData whether the data are those of an earlier iteration or an earlier solution
     */
    double guess(int i, double[] data, double[] times, boolean validData);

    double minValueAfter(int i, double[] data, double[] times, boolean validData);

    double maxValueAfter(int i, double[] data, double[] times, boolean validData);

    /** Puts a value into the data. */
    void updateGuess(double[] data, double value, int i);

    /** Upper bound for the convergence loop. */
    int maxIterations();

    /**
     * Where the global bootstrap starts; null if it has to guess the nodes one after the other, because these data have no
     * guess for the whole curve.
     */
    default GlobalGuess globalGuess(final double[] data, final double[] times, final boolean validData) {
        return null;
    }

    /** From the unconstrained variable of the global bootstrap to the value of node {@code i}. */
    default double transformDirect(final double x, final int i, final double[] times) {
        return x;
    }

    /** From the value of node {@code i} to the unconstrained variable of the global bootstrap. */
    default double transformInverse(final double value, final int i, final double[] times) {
        return value;
    }

    /** The global bootstrap can be run without the curve having asked for it, which must not start another one. */
    default void setCalculated() {
    }
}
