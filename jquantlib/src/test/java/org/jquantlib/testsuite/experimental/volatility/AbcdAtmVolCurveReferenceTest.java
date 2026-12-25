/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.volatility;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.AbcdAtmVolCurve;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Abcd at-the-money volatility curve while its quotes, their handles and the evaluation date change. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/abcd_atm_vol_curve_probe.cpp}.
 */
public class AbcdAtmVolCurveReferenceTest {

    private static final double[] TIMES = {0.0, 0.4, 1.0, 2.5, 6.0, 12.0};
    private static final double[] VOLS = {0.160, 0.170, 0.165, 0.155, 0.145, 0.135};
    private static final int[] YEARS = {1, 2, 3, 5, 7, 10};

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private Date savedDate;
    private int values;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    private static final class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }
    }

    private void check(final String name, final Object expected, final Supplier<Object> f) {
        values++;
        Object actual;
        try {
            actual = f.get();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        // the fit uses numerical derivatives
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.loose(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void check(final String name, final JSONObject e, final AbcdAtmVolCurve c, final Counter counter) {
        final int count = counter.count;
        check(name + "/notifications", e.get("notifications"), () -> count);
        for (int i = 0; i < TIMES.length; i++) {
            final double t = TIMES[i];
            check(name + "/atmVol/" + t, e.getJSONArray("atmVol").get(i), () -> c.atmVol(t, true));
            check(name + "/atmVariance/" + t, e.getJSONArray("atmVariance").get(i), () -> c.atmVariance(t, true));
        }
        for (int i = 0; i < YEARS.length; i++) {
            final int n = i;
            check(name + "/optionDate/" + i, e.getJSONArray("optionDates").get(i),
                    () -> (int) c.optionDates().get(n).serialNumber());
            check(name + "/optionTime/" + i, e.getJSONArray("optionTimes").get(i), () -> c.optionTimes().get(n));
        }
        check(name + "/tenorsInInterpolation", e.get("tenorsInInterpolation"),
                () -> c.optionTenorsInInterpolation().size());
        final JSONArray k = e.getJSONArray("k");
        check(name + "/k", k.length(), () -> c.k().size());
        for (int i = 0; i < k.length(); i++) {
            final int n = i;
            check(name + "/k/" + i, k.get(i), () -> c.k().get(n));
        }
        check(name + "/kAt3", e.get("kAt3"), () -> c.k(3.0));
        check(name + "/kAt20", e.get("kAt20"), () -> c.k(20.0));
        final JSONArray abcd = e.getJSONArray("abcd");
        check(name + "/a", abcd.get(0), c::a);
        check(name + "/b", abcd.get(1), c::b);
        check(name + "/c", abcd.get(2), c::c);
        check(name + "/d", abcd.get(3), c::d);
        check(name + "/rmsError", e.get("rmsError"), c::rmsError);
        check(name + "/maxError", e.get("maxError"), c::maxError);
        check(name + "/endCriteria", e.get("endCriteria"), () -> c.endCriteria().ordinal());
        check(name + "/maxDate", e.get("maxDate"), () -> (int) c.maxDate().serialNumber());
        check(name + "/referenceDate", e.get("referenceDate"), () -> (int) c.referenceDate().serialNumber());
    }

    @Test
    public void curveFollowsItsData() {
        final ReferenceReader reference = ReferenceReader.load("termstructures/volatility/abcd_atm_vol_curve");
        final Date today = new Date(15, Month.January, 2026);
        for (final String name : reference.caseNames()) {
            settings.setEvaluationDate(today);
            final JSONArray steps = (JSONArray) reference.getCase(name).expectedRaw();
            final List<SimpleQuote> quotes = new ArrayList<>();
            final List<Handle<Quote>> handles = new ArrayList<>();
            final List<Period> tenors = new ArrayList<>();
            for (int i = 0; i < VOLS.length; i++) {
                quotes.add(new SimpleQuote(VOLS[i]));
                handles.add(new Handle<Quote>(quotes.get(i)));
                tenors.add(new Period(YEARS[i], TimeUnit.Years));
            }
            final RelinkableHandle<Quote> relinkable = new RelinkableHandle<Quote>(quotes.get(3));
            handles.set(3, relinkable);
            final AbcdAtmVolCurve curve = new AbcdAtmVolCurve(2, new Target(), tenors, handles,
                    "all tenors".equals(name) ? List.of(true) : List.of(true, true, false, true, true, true),
                    BusinessDayConvention.Following, new Actual365Fixed());
            final Counter counter = new Counter();
            curve.addObserver(counter);
            check(name + "/0", steps.getJSONObject(0), curve, counter);
            quotes.get(1).setValue(0.172);
            check(name + "/quote", steps.getJSONObject(1), curve, counter);
            relinkable.linkTo(new SimpleQuote(0.153));
            check(name + "/linked", steps.getJSONObject(2), curve, counter);
            quotes.get(3).setValue(0.5);
            check(name + "/old quote", steps.getJSONObject(3), curve, counter);
            int step = 4;
            for (final int days : new int[] {40, 70, 100}) {
                settings.setEvaluationDate(today.add(days));
                check(name + "/" + days + " days later", steps.getJSONObject(step++), curve, counter);
            }
        }
        assertEquals(failures.size() + " of " + values + " differ: " + failures, 0, failures.size());
    }
}
