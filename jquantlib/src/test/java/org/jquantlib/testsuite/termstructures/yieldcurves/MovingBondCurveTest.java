package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.SimpleDayCounter;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FixedRateBondHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;

public class MovingBondCurveTest {

    @Test
    public void rollWithUnchangedBondPrice() {
        final JSONObject expected = (JSONObject) ReferenceReader.load("termstructures/yield/moving_bond_curve")
                .getCase("roll").expectedRaw();
        final Settings settings = new Settings();
        final Date saved = settings.evaluationDate().clone();
        try {
            final Date today = new Date(16, Month.September, 2015);
            settings.setEvaluationDate(today);
            final Target calendar = new Target();
            final SimpleDayCounter dc = new SimpleDayCounter();
            final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
            final Date maturity = calendar.advance(today, 2, TimeUnit.Years);
            final Schedule dates = new Schedule(today, maturity, new Period(Frequency.Annual), calendar,
                    convention, convention, DateGeneration.Rule.Backward, false);
            final RateHelper helper = new FixedRateBondHelper(new Handle<>(new SimpleQuote(100)), 0, 100,
                    dates, new double[] { 0.02 }, dc, convention, 100);
            final var curve = new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class,
                    0, calendar, new RateHelper[] { helper }, dc);
            assertEquals("initial", expected.getDouble("initial"), curve.discount(maturity), 1e-14);
            settings.setEvaluationDate(calendar.advance(today, 23, TimeUnit.Months, convention));
            assertEquals("later", expected.getDouble("later"), curve.discount(maturity), 1e-14);
        } finally {
            settings.setEvaluationDate(saved);
        }
    }
}
