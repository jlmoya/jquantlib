package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.Settings;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.time.Date;
import org.jquantlib.util.Observer;
import org.junit.Test;

public class DepositObserverTest {
    private final Settings settings = new Settings();
    private final Date friday = new Date(3, 1, 2025);
    private final Euribor6M index = new Euribor6M();
    private final Handle<Quote> rate = new Handle<>(new SimpleQuote(0.01));

    @Test
    public void numericAndQuotedRatesBothForwardChanges() {
        settings.setEvaluationDate(friday.clone());
        checkQuote(new DepositRateHelper(0.01, index));
        checkQuote(new DepositRateHelper(rate, index));
    }

    private void checkQuote(final DepositRateHelper deposit) {
        final int[] updates = {0};
        final Observer counter = () -> ++updates[0];
        deposit.addObserver(counter);
        try {
            ((SimpleQuote) deposit.quote().currentLink()).setValue(0.02);
            assertEquals(0.02, deposit.quote().currentLink().value(), 0.0);
            assertEquals(1, updates[0]);
        } finally {
            deposit.deleteObserver(counter);
        }
    }

    @Test
    public void rejectedDepositReleasesQuoteDateAndClone() {
        settings.setEvaluationDate(Date.maxDate());
        final var dates = settings.evaluationDate().getObservers();
        final var quotes = rate.getObservers();
        final var history = IndexManager.getInstance().notifier(index.name());
        final var indexes = history.getObservers();
        final LibraryException error = assertThrows(LibraryException.class, () -> new DepositRateHelper(rate, index));
        assertEquals("Date's serial number (109575) outside allowed range [367-109574], i.e. "
                + "[January 1st, 1901-December 31st, 2199]", error.getMessage());
        assertEquals(quotes, rate.getObservers());
        assertEquals(dates, settings.evaluationDate().getObservers());
        assertEquals(indexes, history.getObservers());
        settings.setEvaluationDate(friday.clone());
        checkQuote(new DepositRateHelper(rate, index));
    }

    @Test
    public void rejectedFixedDateAndTenorDepositsReleaseTheirIndexes() {
        settings.setEvaluationDate(Date.maxDate());
        final var dates = settings.evaluationDate().getObservers();
        final var quotes = rate.getObservers();
        final var history = IndexManager.getInstance().notifier("no-fix6M Actual/360");
        final var indexes = history.getObservers();
        assertThrows(LibraryException.class, () -> new DepositRateHelper(rate, index.tenor(), index.fixingDays(),
                index.fixingCalendar(), index.businessDayConvention(), index.endOfMonth(), index.dayCounter()));
        assertEquals(indexes, history.getObservers());
        assertEquals(dates, settings.evaluationDate().getObservers());
        assertEquals(quotes, rate.getObservers());
        final LibraryException error = assertThrows(LibraryException.class,
                () -> new DepositRateHelper(rate, friday.add(1), index));
        assertEquals("January 4th, 2025 is not a valid fixing date", error.getMessage());
        assertEquals(dates, settings.evaluationDate().getObservers());
        assertEquals(quotes, rate.getObservers());
    }
}
