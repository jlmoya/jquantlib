package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observable;
import org.junit.Test;

public class IndexRegistrationTest {
    private final Settings settings = new Settings();

    @Test
    public void rejectedEuriborDoesNotSubscribe() {
        final Handle<YieldTermStructure> curve = new Handle<>();
        final Observable history = IndexManager.getInstance().notifier("EuriborSN Actual/360");
        final var dates = settings.evaluationDate().getObservers();
        final var observers = history.getObservers();
        final LibraryException error = assertThrows(LibraryException.class,
                () -> new Euribor(new Period(1, TimeUnit.Days), curve));
        assertEquals("for daily tenors (1D) dedicated DailyTenor constructor must be used", error.getMessage());
        assertEquals(dates, settings.evaluationDate().getObservers());
        assertEquals(observers, history.getObservers());
        assertTrue(curve.getObservers().isEmpty());

        final Euribor accepted = new Euribor(new Period(6, TimeUnit.Months), curve);
        assertTrue(settings.evaluationDate().getObservers().contains(accepted));
        assertTrue(IndexManager.getInstance().notifier(accepted.name()).getObservers().contains(accepted));
        assertTrue(curve.getObservers().contains(accepted));
    }
}
