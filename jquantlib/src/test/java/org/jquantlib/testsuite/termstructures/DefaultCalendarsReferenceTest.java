package org.jquantlib.testsuite.termstructures;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.AbstractTermStructure;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.InterpolatedDefaultDensityCurve;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.credit.InterpolatedSurvivalProbabilityCurve;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardRateStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroYieldStructure;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;

import java.util.function.Supplier;

/** Calendars and day counters of term structures without any, against {@code default_calendars_probe.cpp}. */
public class DefaultCalendarsReferenceTest {

    private final ReferenceReader reference = ReferenceReader.load("termstructures/default_calendars");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(18, Month.September, 2015);
    private final Calendar target = new Target();
    private final DayCounter dc = new Actual365Fixed();
    private final Handle<Quote> quote = new Handle<>(new SimpleQuote(0.2));

    public DefaultCalendarsReferenceTest() {
        new Settings().setEvaluationDate(today);
    }

    private static class Yield extends AbstractYieldTermStructure {
        Yield() {
        }

        Yield(final Date date) {
            super(date);
        }

        Yield(final int days, final Calendar calendar) {
            super(days, calendar);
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

    private static class Zero extends ZeroYieldStructure {
        Zero() {
        }

        Zero(final Date date) {
            super(date);
        }

        Zero(final int days, final Calendar calendar) {
            super(days, calendar);
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        protected double zeroYieldImpl(final double t) {
            return 0.01;
        }
    }

    private static class Forward extends ForwardRateStructure {
        Forward() {
        }

        Forward(final Date date) {
            super(date);
        }

        Forward(final int days, final Calendar calendar) {
            super(days, calendar);
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        protected double forwardImpl(final double t) {
            return 0.01;
        }
    }

    private static Object orMessage(final Supplier<Object> what) {
        try {
            return what.get();
        } catch (final LibraryException e) {
            return e.getMessage();
        }
    }

    private void compare(final String name, final AbstractTermStructure ts) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        check.same(name + ", calendar", cpp.get("calendar"),
                () -> ts.calendar().empty() ? "none" : ts.calendar().name());
        check.same(name + ", day counter", cpp.get("day counter"),
                () -> ts.dayCounter().empty() ? "none" : ts.dayCounter().name());
        check.same(name + ", reference date", cpp.get("reference date"),
                () -> orMessage(() -> ts.referenceDate().serialNumber()));
        check.same(name + ", settlement days", cpp.get("settlement days"), () -> orMessage(ts::settlementDays));
    }

    @Test
    public void baseClasses() {
        compare("yield", new Yield());
        compare("yield, date", new Yield(today));
        compare("yield, days", new Yield(2, target));
        compare("zero", new Zero());
        compare("zero, date", new Zero(today));
        compare("zero, days", new Zero(2, target));
        compare("forward", new Forward());
        compare("forward, date", new Forward(today));
        compare("forward, days", new Forward(2, target));
        check.assertNoDifference();
    }

    @Test
    public void curves() {
        final Date[] dates = {today, today.add(365), today.add(730)};
        final double[] hazard = {0.01, 0.02, 0.03};
        final double[] survival = {1.0, 0.98, 0.95};
        compare("flat forward, quote", new FlatForward(today, quote, dc));
        compare("flat forward, number", new FlatForward(today, 0.05, dc));
        compare("flat forward, days", new FlatForward(2, target, 0.05, dc));
        compare("flat hazard, quote", new FlatHazardRate(today, quote, dc));
        compare("flat hazard, number", new FlatHazardRate(today, 0.02, dc));
        compare("hazard", new InterpolatedHazardRateCurve<>(BackwardFlat.class, dates, hazard, dc));
        compare("survival", new InterpolatedSurvivalProbabilityCurve<>(LogLinear.class, dates, survival, dc));
        compare("density", new InterpolatedDefaultDensityCurve<>(Linear.class, dates, hazard, dc));
        check.error("flat forward, days without calendar",
                ((JSONObject) reference.getCase("refused").expectedRaw()).get("flat forward, days without calendar"),
                () -> new FlatForward(2, new Calendar(), 0.05, dc));
        check.assertNoDifference();
    }

    @Test
    public void constantLocalVolatility() {
        compare("local, date, number", new LocalConstantVol(today, 0.2, dc));
        compare("local, date, quote", new LocalConstantVol(today, quote, dc));
        compare("local, days, number", new LocalConstantVol(2, target, 0.2, dc));
        compare("local, days, quote", new LocalConstantVol(2, target, quote, dc));
        compare("local, days without calendar", new LocalConstantVol(2, new Calendar(), 0.2, dc));
        check.assertNoDifference();
    }
}
