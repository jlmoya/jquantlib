package org.jquantlib.testsuite.termstructures.inflation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.inflation.YYEUHICP;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.ObservableSettings;
import org.junit.Test;

public class YoYHelperDateRollTest {
    private static final Date ISSUE = new Date(16, Month.September, 2015);
    private static final Date MATURITY = new Date(16, Month.September, 2020);
    private static final String REFUSAL = "effective date (September 17th, 2020) later than or equal to "
            + "termination date (September 16th, 2020)";

    private static YearOnYearInflationSwapHelper helper() {
        final Actual365Fixed dc = new Actual365Fixed();
        return new YearOnYearInflationSwapHelper(new Handle<Quote>(new SimpleQuote(0.02)),
                new Period(3, TimeUnit.Months), MATURITY, new Target(), BusinessDayConvention.ModifiedFollowing,
                dc, new YYEUHICP(), CPI.InterpolationType.Flat, new Handle<>(new FlatForward(ISSUE, 0.04, dc)));
    }

    @Test
    public void failedRollRetainsSwapUntilNextValidDate() {
        try (SavedSettings saved = new SavedSettings()) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(ISSUE);
            final var helper = helper();
            try {
                final var original = helper.swap();
                assertEquals(ISSUE, original.startDate());
                // Deliver this date directly to the helper so its own exception is observable.
                ObservableSettings.instance().disableUpdates(false);
                try {
                    settings.setEvaluationDate(MATURITY.add(1));
                } finally {
                    ObservableSettings.instance().enableUpdates();
                }
                assertEquals(REFUSAL, assertThrows(LibraryException.class, helper::update).getMessage());
                assertSame(original, helper.swap());
                assertEquals(ISSUE, helper.swap().startDate());
                settings.setEvaluationDate(ISSUE.add(1));
                assertNotSame(original, helper.swap());
                assertEquals(ISSUE.add(1), helper.swap().startDate());
            } finally {
                helper.unregisterWithAll();
            }
        }
    }

    @Test
    public void assignmentAfterMaturity() {
        try (SavedSettings saved = new SavedSettings()) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(ISSUE);
            final var helper = helper();
            try {
                final var original = helper.swap();
                final var error = assertThrows(LibraryException.class, () -> settings.setEvaluationDate(MATURITY.add(1)));
                final String prefix = "could not notify one or more observers: ";
                assertEquals(prefix + prefix + REFUSAL, error.getMessage());
                assertSame(original, helper.swap());
                settings.setEvaluationDate(ISSUE.add(1));
                assertNotSame(original, helper.swap());
                assertEquals(ISSUE.add(1), helper.swap().startDate());
            } finally {
                helper.unregisterWithAll();
            }
        }
    }
}
