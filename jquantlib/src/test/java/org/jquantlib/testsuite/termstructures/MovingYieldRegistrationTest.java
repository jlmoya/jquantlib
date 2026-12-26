/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.Test;

public class MovingYieldRegistrationTest {
    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/moving_yield_registration");
    private static final Actual365Fixed DC = new Actual365Fixed();

    private static final class MovingCurve extends AbstractYieldTermStructure {
        MovingCurve(final Calendar calendar, final Date... dates) {
            super(0, calendar, DC, null, dates);
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        protected double discountImpl(final double t) {
            return 1.0;
        }
    }

    @Test
    public void refusedCurves() {
        final ReferenceCheck check = new ReferenceCheck();
        final Handle<SimpleQuote> quote = new Handle<>(new SimpleQuote(0.03));
        refused(check, "rate", () -> new FlatForward(0, new Calendar(), 0.03, DC));
        refused(check, "quote", () -> new FlatForward(0, new Calendar(), quote, DC));
        refused(check, "empty jumps", () -> new MovingCurve(new Calendar()));
        refused(check, "mismatched jumps", () -> new MovingCurve(new NullCalendar(), new Date(16, 9, 2015).add(90)));
        check.assertNoDifference();
    }

    private static void refused(final ReferenceCheck check, final String name, final Runnable construct) {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final Date date = new Settings().evaluationDate();
        final var before = date.getObservers();
        check.error(name, expected.getString("error"), construct);
        check.same(name + " subscriptions", expected.getInt("subscriptions"),
                () -> date.getObservers().stream().filter(o -> !before.contains(o)).count());
    }

    @Test
    public void acceptedCurveTracksDate() {
        final ReferenceCheck check = new ReferenceCheck();
        final JSONObject expected = (JSONObject) REFERENCE.getCase("accepted").expectedRaw();
        final Settings settings = new Settings();
        final Date saved = settings.evaluationDate().clone();
        final Date today = new Date(16, 9, 2015);
        try {
            settings.setEvaluationDate(today);
            final FlatForward curve = new FlatForward(2, new NullCalendar(), new Handle<>(new SimpleQuote(0.03)), DC);
            settings.setEvaluationDate(today.add(1));
            check.same("subscriptions", expected.getInt("subscriptions"),
                    () -> settings.evaluationDate().getObservers().stream().filter(o -> o == curve).count());
            check.date("moved reference", expected.get("reference"), curve::referenceDate);
            check.assertNoDifference();
        } finally {
            settings.setEvaluationDate(saved);
        }
    }
}
