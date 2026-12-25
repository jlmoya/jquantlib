/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.inflation;

import java.util.stream.IntStream;

import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** An inflation curve can be read from its base date on, which lies before its reference date. */
public class InflationCurveRangeTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/inflation/swap_helpers");

    private final JSONObject cpp = (JSONObject) REFERENCE.getCase("ranges").expectedRaw();
    private final ReferenceCheck check = new ReferenceCheck();

    private interface Rate {
        double get();
    }

    @Test
    public void curvesCanBeReadFromTheirBaseDateOn() {
        final Date today = new Date(13, Month.August, 2007);
        final Thirty360 dc = new Thirty360(Thirty360.Convention.BondBasis);
        final JSONArray curveDates = (JSONArray) REFERENCE.getCase("curve_dates").expectedRaw();
        final JSONArray curveRates = (JSONArray) REFERENCE.getCase("curve_rates").expectedRaw();
        final Date[] dates = IntStream.range(0, curveDates.length())
                .mapToObj(i -> new Date(curveDates.getLong(i))).toArray(Date[]::new);
        final double[] rates = IntStream.range(0, curveRates.length()).mapToDouble(curveRates::getDouble).toArray();
        final ZeroInflationTermStructure zero = new InterpolatedZeroInflationCurve<>(Linear.class, today, dates,
                rates, Frequency.Monthly, dc);
        final YoYInflationTermStructure yoy = new InterpolatedYoYInflationCurve<>(Linear.class, today, dates, rates,
                Frequency.Monthly, dc);

        for (final boolean extrapolate : new boolean[] { false, true }) {
            final String x = extrapolate ? "_extrapolated" : "";
            final Object[][] points = { { "before_base", new Date(30, Month.June, 2007) },
                    { "base_period", new Date(31, Month.July, 2007) },
                    { "last_period", new Date(31, Month.January, 2040) },
                    { "past_end", new Date(1, Month.February, 2040) } };
            for (final Object[] p : points) {
                read("zero_" + p[0] + x, () -> zero.zeroRate((Date) p[1], extrapolate));
                read("yoy_" + p[0] + x, () -> yoy.yoyRate((Date) p[1], extrapolate));
            }
            final Object[][] times = { { "time_before_base", -0.5 }, { "time_before_reference", -0.0625 },
                    { "time_inside", 5.25 }, { "time_past_end", 40.0 } };
            for (final Object[] p : times) {
                read("zero_" + p[0] + x, () -> zero.zeroRate((double) p[1], extrapolate));
                read("yoy_" + p[0] + x, () -> yoy.yoyRate((double) p[1], extrapolate));
            }
        }
        read("zero_base_rate", zero::baseRate);
        read("yoy_base_rate", yoy::baseRate);
        check.assertNoDifference();
    }

    /** A number, or the message of an error; C++ prints the times in it with fewer digits. */
    private void read(final String what, final Rate rate) {
        if (cpp.get(what) instanceof Number) {
            check.value(what, cpp.get(what), rate::get);
        } else if (what.contains("time")) {
            check.error(what, withoutTimes(cpp.getString(what)), () -> {
                try {
                    rate.get();
                } catch (final LibraryException e) {
                    throw new LibraryException(withoutTimes(e.getMessage()));
                }
            });
        } else {
            check.error(what, cpp.get(what), rate::get);
        }
    }

    private static String withoutTimes(final String message) {
        return message.replaceAll("\\([-0-9.]*\\)", "()");
    }
}
