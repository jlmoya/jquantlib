/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.OvernightIndexFuture;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Values and errors of an {@link OvernightIndexFuture} against C++. Reference:
 * {@code migration-harness/cpp/probes/instruments/overnight_future_probe.cpp}.
 */
public class OvernightIndexFutureReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/overnight_future");

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
    }

    @After
    public void restore() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final Date today, final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today, rate, new Actual365Fixed()));
    }

    private static RateAveraging.Type averaging(final JSONObject in) {
        return in.getInt("averaging") == 0 ? RateAveraging.Type.Simple : RateAveraging.Type.Compound;
    }

    private static OvernightIndexFuture endsOnAHoliday(final JSONObject in) {
        final Date today = new Date(in.getLong("today"));
        new Settings().setEvaluationDate(today);
        final Date value = new Date(in.getLong("value"));
        final Sofr sofr = new Sofr(flat(today, 0.05));
        sofr.addFixing(value, 0.03);
        if (in.getBoolean("fixed")) {
            sofr.addFixing(today, 0.09);
        }
        return new OvernightIndexFuture(sofr, value, new Date(in.getLong("maturity")), new Handle<Quote>(),
                averaging(in));
    }

    private static OvernightIndexFuture fromASaturday(final JSONObject in) {
        final Date today = new Date(in.getLong("today"));
        new Settings().setEvaluationDate(today);
        final Sofr sofr = new Sofr(in.getBoolean("curve") ? flat(new Date(3, Month.August, 2015), 0.03)
                : new Handle<YieldTermStructure>());
        final Calendar calendar = sofr.fixingCalendar();
        final String fixings = in.getString("fixings");
        final Date first = new Date(14, Month.August, 2015);
        final Date last = fixings.equals("until yesterday") ? today.sub(1) : today;
        for (Date d = first; d.le(last); d = d.add(1)) {
            final boolean missing = fixings.equals("one is missing") && d.equals(new Date(20, Month.August, 2015));
            if (calendar.isBusinessDay(d) && !missing) {
                sofr.addFixing(d, 0.02 + 0.0001 * d.sub(first));
            }
        }
        return new OvernightIndexFuture(sofr, new Date(15, Month.August, 2015), new Date(16, Month.September, 2015),
                new Handle<Quote>(), averaging(in));
    }

    @Test
    public void matchesCpp() {
        for (final String name : REFERENCE.caseNames()) {
            IndexManager.getInstance().clearHistories();
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final OvernightIndexFuture future = in.has("value") ? endsOnAHoliday(in) : fromASaturday(in);
            final Object cpp = REFERENCE.getCase(name).expectedRaw();
            if (cpp instanceof String) {
                check.error(name, cpp, future::NPV);
            } else {
                check.same(name + " expired", ((JSONObject) cpp).get("expired"), future::isExpired);
                check.value(name + " npv", ((JSONObject) cpp).get("npv"), future::NPV);
            }
        }
        check.assertNoDifference();
    }
}
