/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import java.util.List;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.interpolations.factories.MonotonicLogCubic;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSimpleZeroCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSpreadDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The interpolated yield curves before, at and beyond their last node, where the last instantaneous forward rate goes
 * on, against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/interpolated_curves_beyond_the_end_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class InterpolatedCurvesBeyondTheEndTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/interpolated_curves_beyond_the_end");

    // the difference of two discount factors is divided by a time of 0.0001
    private static final double INSTANTANEOUS = 1.0e-9;

    private final String name;

    public InterpolatedCurvesBeyondTheEndTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static YieldTermStructure curve(final String kind, final Interpolator interpolator) {
        final Date today = new Date(16, 9, 2015);
        final DayCounter dayCounter = new Actual365Fixed();
        final int[] days = {0, 180, 400, 800, 1800, 3650};
        final Date[] dates = new Date[days.length];
        for (int i = 0; i < days.length; ++i) {
            dates[i] = today.add(days[i]);
        }
        final double[] discounts = {1.0, 0.99, 0.975, 0.94, 0.85, 0.66};
        final double[] rates = {0.02, 0.021, 0.024, 0.029, 0.034, 0.042};
        final Class<? extends Interpolator> type = interpolator.getClass();
        final Calendar none = new Calendar();
        switch (kind) {
            case "discount":
                return new InterpolatedDiscountCurve<>(type, dates, discounts, dayCounter, none, interpolator);
            case "zero":
                return new InterpolatedZeroCurve<>(type, dates, rates, dayCounter, none, interpolator);
            case "forward":
                return new InterpolatedForwardCurve<>(type, dates, rates, dayCounter, none, interpolator);
            case "simple":
                return new InterpolatedSimpleZeroCurve<>(type, dates, rates, dayCounter, none, interpolator);
            default:
                final YieldTermStructure base = new FlatForward(today, 0.015, dayCounter);
                base.enableExtrapolation();
                return new InterpolatedSpreadDiscountCurve<>(type, new Handle<>(base), dates, discounts,
                        interpolator);
        }
    }

    @Test
    public void againstCpp() {
        final String[] parts = name.split("_");
        final YieldTermStructure curve = curve(parts[0], switch (parts[1]) {
            case "linear" -> new Linear();
            case "cubic" -> new Cubic();
            case "loglinear" -> new LogLinear();
            case "logcubic" -> new MonotonicLogCubic();
            default -> new BackwardFlat();
        });
        final ReferenceCheck check = new ReferenceCheck();
        final JSONArray rows = REFERENCE.getCase(name).expectedArray();
        final Compounding continuous = Compounding.Continuous;
        final Frequency annual = Frequency.Annual;
        for (int i = 0; i < rows.length() - 1; ++i) {
            final JSONObject cpp = rows.getJSONObject(i);
            final double t = cpp.getDouble("t");
            check.value("discount " + t, cpp.get("discount"), () -> curve.discount(t, true));
            check.value("zero " + t, cpp.get("zero"), () -> curve.zeroRate(t, continuous, annual, true).rate());
            check.value("instantaneous " + t, cpp.get("instantaneous"), INSTANTANEOUS,
                    () -> curve.forwardRate(t, t, continuous, annual, true).rate());
            check.value("forward " + t, cpp.get("forward"),
                    () -> curve.forwardRate(t, t + 0.5, continuous, annual, true).rate());
        }
        final Date last = new Date(16, 9, 2015).add(3650);
        check.value("at the last date", rows.getJSONObject(rows.length() - 1).get("atLastDate"), INSTANTANEOUS,
                () -> curve.forwardRate(last, last, new Actual365Fixed(), continuous, annual, true).rate());
        check.assertNoDifference();
    }
}
