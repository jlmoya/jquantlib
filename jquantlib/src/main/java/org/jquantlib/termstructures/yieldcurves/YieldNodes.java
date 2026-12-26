/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.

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

import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.termstructures.BootstrapCurve;
import org.jquantlib.termstructures.GlobalGuess;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.time.Date;

import java.util.Arrays;
import java.util.List;

/** A yield curve for the bootstraps. */
public final class YieldNodes implements BootstrapCurve< RateHelper > {

    private final PiecewiseYieldCurve ts;
    private final Traits traits;

    public YieldNodes(final PiecewiseYieldCurve ts) {
        this.ts = ts;
        this.traits = ts.traits();
    }

    @Override
    public List< RateHelper > instruments() {
        return Arrays.asList(ts.instruments());
    }

    @Override
    public Interpolator interpolator() {
        return ts.interpolator();
    }

    @Override
    public double accuracy() {
        return ts.accuracy();
    }

    @Override
    public boolean isMoving() {
        return ts.isMoving();
    }

    @Override
    public double timeFromReference(final Date date) {
        return ts.timeFromReference(date);
    }

    @Override
    public void observe(final RateHelper helper) {
        ts.registerWithObservables(helper);
    }

    @Override
    public void link(final RateHelper helper) {
        helper.setTermStructure(ts);
    }

    @Override
    public void setNodes(final Date[] dates, final double[] times, final double[] data, final Date maxDate) {
        ts.setDates(dates);
        ts.setTimes(times);
        ts.setData(data);
        ts.setMaxDate(maxDate);
    }

    @Override
    public void setInterpolation(final Interpolation interpolation) {
        ts.setInterpolation(interpolation);
    }

    @Override
    public Date initialDate() {
        return traits.initialDate(ts);
    }

    @Override
    public double initialValue() {
        return traits.initialValue(ts);
    }

    @Override
    public double guess(final int i, final double[] data, final double[] times, final boolean validData) {
        return traits.guess(i, ts, validData);
    }

    @Override
    public double minValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
        return traits.minValueAfter(i, data, validData, times);
    }

    @Override
    public double maxValueAfter(final int i, final double[] data, final double[] times, final boolean validData) {
        return traits.maxValueAfter(i, data, validData, times);
    }

    @Override
    public void updateGuess(final double[] data, final double value, final int i) {
        traits.updateGuess(data, value, i);
    }

    @Override
    public int maxIterations() {
        return traits.maxIterations();
    }

    @Override
    public GlobalGuess globalGuess(final double[] data, final double[] times, final boolean validData) {
        return traits.globalGuess(data, times, validData);
    }

    @Override
    public double transformDirect(final double x, final int i, final double[] times) {
        return traits.transformDirect(x, i, times);
    }

    @Override
    public double transformInverse(final double value, final int i, final double[] times) {
        return traits.transformInverse(value, i, times);
    }

    @Override
    public void setCalculated() {
        ts.setCalculated(true);
    }
}
