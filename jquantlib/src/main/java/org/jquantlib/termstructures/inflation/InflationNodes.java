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

package org.jquantlib.termstructures.inflation;

import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.termstructures.BootstrapCurve;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.GlobalGuess;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;

import java.util.List;

/**
 * An inflation curve for the bootstrap.
 *
 * @param <TS> the kind of curve the helpers need
 * @param <H>  the kind of helper
 */
abstract class InflationNodes< TS extends InflationTermStructure, H extends BootstrapHelper< TS > >
        implements BootstrapCurve< H > {

    /** The inflation curve forwards both its base curve's notifications and those of its lazy calculation. */
    static final class Calculation extends LazyObject {
        private final Runnable bootstrap;
        private final Observer forwarder;

        Calculation(final Runnable bootstrap, final Observer forwarder) {
            this.bootstrap = bootstrap;
            this.forwarder = forwarder;
            addObserver(this.forwarder);
        }

        @Override
        protected void performCalculations() {
            bootstrap.run();
        }

        void run() {
            calculate();
        }
    }

    private final TS curve;
    private final List< H > instruments;
    private final InflationBootstrapTraits< TS > traits;
    private final Interpolator interpolator;
    private final double accuracy;

    InflationNodes(final TS curve, final List< H > instruments, final InflationBootstrapTraits< TS > traits,
            final Interpolator interpolator, final double accuracy) {
        this.curve = curve;
        this.instruments = instruments;
        this.traits = traits;
        this.interpolator = interpolator;
        this.accuracy = accuracy;
    }

    @Override
    public final List< H > instruments() {
        return instruments;
    }

    @Override
    public final Interpolator interpolator() {
        return interpolator;
    }

    @Override
    public final double accuracy() {
        return accuracy;
    }

    /** Never: the reference date of these curves is given. */
    @Override
    public final boolean isMoving() {
        return false;
    }

    @Override
    public final double timeFromReference(final Date date) {
        return curve.timeFromReference(date);
    }

    @Override
    public final void observe(final H helper) {
        curve.registerWithObservables(helper);
    }

    @Override
    public final void link(final H helper) {
        helper.setTermStructure(curve);
    }

    @Override
    public final Date initialDate() {
        return traits.initialDate(curve);
    }

    @Override
    public final double initialValue() {
        return traits.initialValue(curve);
    }

    @Override
    public final double guess(final int i, final double[] data, final double[] times, final boolean validData) {
        return traits.guess(i, data, validData);
    }

    @Override
    public final GlobalGuess globalGuess(final double[] data, final double[] times, final boolean validData) {
        return traits.globalGuess(data, times, validData);
    }

    @Override
    public final double minValueAfter(final int i, final double[] data, final double[] times,
            final boolean validData) {
        return traits.minValueAfter(i, data, validData);
    }

    @Override
    public final double maxValueAfter(final int i, final double[] data, final double[] times,
            final boolean validData) {
        return traits.maxValueAfter(i, data, validData);
    }

    @Override
    public final void updateGuess(final double[] data, final double value, final int i) {
        traits.updateGuess(data, value, i);
    }

    @Override
    public final int maxIterations() {
        return traits.maxIterations();
    }
}
