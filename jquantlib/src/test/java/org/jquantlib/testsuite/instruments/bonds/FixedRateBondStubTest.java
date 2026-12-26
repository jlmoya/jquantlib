package org.jquantlib.testsuite.instruments.bonds;

import static org.junit.Assert.assertEquals;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

/**
 * A bond made from dates has the cash flows of the same bond made from a schedule, the only constructor that C++ has
 * (fixedratebond.cpp:31); that one is compared with C++ elsewhere.
 */
public class FixedRateBondStubTest {

    private static final Date START = new Date(15, Month.January, 2015);
    private static final Date END = new Date(15, Month.June, 2020);

    @Test
    public void stubAtTheStart() {
        compare(DateGeneration.Rule.Forward, new Date(15, Month.June, 2015));
    }

    @Test
    public void stubAtTheEnd() {
        compare(DateGeneration.Rule.Backward, new Date(15, Month.January, 2020));
    }

    @Test
    public void noStub() {
        compare(DateGeneration.Rule.Backward, new Date());
    }

    private static void compare(final DateGeneration.Rule rule, final Date stub) {
        new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
        final Calendar calendar = new Target();
        final Period tenor = new Period(1, TimeUnit.Years);
        final double[] rates = { 0.04 };
        final BusinessDayConvention convention = BusinessDayConvention.Following;
        final boolean forward = rule == DateGeneration.Rule.Forward;
        final Schedule schedule = new Schedule(START, END, tenor, calendar, convention, convention, rule, false,
                forward ? stub : new Date(), forward ? new Date() : stub);
        final Leg expected = new FixedRateBond(3, 100.0, schedule, rates, new Actual365Fixed(), convention, 100.0, START)
                .cashflows();
        final Leg actual = new FixedRateBond(3, calendar, 100.0, START, END, tenor, rates, new Actual365Fixed(), convention,
                convention, 100.0, START, stub, rule, false).cashflows();
        assertEquals("number of cash flows", expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            final CashFlow e = expected.get(i);
            assertEquals(e.date(), actual.get(i).date());
            assertEquals(e.amount(), actual.get(i).amount(), 0.0);
        }
    }
}
