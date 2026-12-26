package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.GbpLiborSwapIsdaFix;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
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

    @Test
    public void rejectedSpreadDoesNotSubscribe() {
        final Period tenor = new Period(5, TimeUnit.Years);
        final var eur = new EuriborSwapIsdaFixA(tenor);
        final var gbp = new GbpLiborSwapIsdaFix(tenor);
        final var dates = settings.evaluationDate().getObservers();
        final var first = eur.getObservers();
        final var second = gbp.getObservers();
        final LibraryException error = assertThrows(LibraryException.class,
                () -> new SwapSpreadIndex("spread", eur, gbp));
        assertEquals("index1 fixing days (2)must be equal to index2 fixing days (0)", error.getMessage());
        assertEquals(first, eur.getObservers());
        assertEquals(second, gbp.getObservers());
        assertEquals(dates, settings.evaluationDate().getObservers());

        final var other = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years));
        final var spread = new SwapSpreadIndex("spread", eur, other);
        final int[] updates = {0};
        final Observer counter = () -> ++updates[0];
        spread.addObserver(counter);
        try {
            eur.notifyObservers();
            other.notifyObservers();
            assertEquals(2, updates[0]);
        } finally {
            spread.deleteObserver(counter);
        }
    }

    @Test
    public void tenorChangesCannotRedirectFixings() {
        final Period supplied = new Period(6, TimeUnit.Months);
        final Euribor euribor = new Euribor(supplied);
        final Date friday = new Date(3, 1, 2025);
        euribor.addFixing(friday, 0.01);
        final Period month = new Period(1, TimeUnit.Months);
        euribor.tenor().addAssign(month);
        assertEquals("Euribor6M Actual/360", euribor.name());
        assertTrue(euribor.hasHistoricalFixing(friday));
        supplied.addAssign(month);
        assertEquals(new Period(6, TimeUnit.Months), euribor.tenor());
        assertEquals(0.01, euribor.pastFixing(friday), 0.0);
        assertTrue(IndexManager.getInstance().notifier(euribor.name()).getObservers().contains(euribor));
    }

    @Test
    public void onlyOptionalHistoryErrorsFallBackToForecast() {
        final Date friday = new Date(3, 1, 2025);
        settings.setEvaluationDate(friday.clone());
        final Euribor6M index = new Euribor6M() {
            @Override public double pastFixing(final Date date) { throw new LibraryException("history error"); }
            @Override protected double forecastFixing(final Date date) { return 0.07; }
        };
        settings.setEnforcesTodaysHistoricFixings(false);
        assertEquals(0.07, index.fixing(friday), 0.0);
        assertEquals("history error", assertThrows(LibraryException.class, () -> index.fixing(friday.sub(1))).getMessage());
        settings.setEnforcesTodaysHistoricFixings(true);
        assertEquals("history error", assertThrows(LibraryException.class, () -> index.fixing(friday)).getMessage());
        assertEquals(0.07, index.fixing(friday, true), 0.0);
    }
}
