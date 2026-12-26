package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.function.Function;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.EURLibor;
import org.jquantlib.indexes.Euribor365;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Bbsw;
import org.jquantlib.indexes.ibor.Bibor;
import org.jquantlib.indexes.ibor.Bkbm;
import org.jquantlib.indexes.ibor.DailyTenorLibor;
import org.jquantlib.indexes.ibor.Libor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

public class IborRejectionTest {
    private static final String DAILY = "for daily tenors (1D) dedicated DailyTenor constructor must be used";
    private static final String EUR_LIBOR = "for EUR Libor dedicated EurLibor constructor must be used";

    private static void assertRejected(final String name, final String message,
            final Function<Handle<YieldTermStructure>, IborIndex> construct) {
        final var curve = new Handle<YieldTermStructure>();
        final var date = new Settings().evaluationDate();
        final var history = IndexManager.getInstance().notifier(name);
        final var before = List.of(date.getObservers(), history.getObservers(), curve.getObservers());
        final var error = assertThrows(LibraryException.class, () -> construct.apply(curve));
        assertEquals(message, error.getMessage());
        assertEquals("date, history and curve observers", before,
                List.of(date.getObservers(), history.getObservers(), curve.getObservers()));
    }

    @Test
    public void euribor365RejectsDailyTenorsBeforeSubscribing() {
        assertRejected("Euribor365SN Actual/365 (Fixed)", DAILY,
                h -> new Euribor365(new Period(1, TimeUnit.Days), h));

        final var curve = new Handle<YieldTermStructure>();
        final var accepted = new Euribor365(new Period(6, TimeUnit.Months), curve);
        assertTrue(new Settings().evaluationDate().getObservers().contains(accepted));
        assertTrue(IndexManager.getInstance().notifier(accepted.name()).getObservers().contains(accepted));
        assertTrue(curve.getObservers().contains(accepted));
    }

    @Test
    public void liborRejectsDailyTenorsBeforeSubscribing() {
        assertRejected("LiborSN Actual/360", DAILY, h -> new Libor("Libor", new Period(1, TimeUnit.Days),
                2, new GBPCurrency(), new Target(), new Actual360(), h));
    }

    @Test
    public void liborChecksUnitsAndDailyTenorsBeforeCurrency() {
        assertRejected("Libor1H Actual/360", "invalid time units", h -> new Libor("Libor",
                new Period(1, TimeUnit.Hours), 2, new EURCurrency(), new Target(), new Actual360(), h));
        assertRejected("LiborSN Actual/360", DAILY, h -> new Libor("Libor", new Period(1, TimeUnit.Days),
                2, new EURCurrency(), new Target(), new Actual360(), h));
    }

    @Test
    public void liborRejectsEurosBeforeSubscribing() {
        assertRejected("Libor6M Actual/360", EUR_LIBOR, h -> new Libor("Libor", new Period(6, TimeUnit.Months),
                2, new EURCurrency(), new Target(), new Actual360(), h));
    }

    @Test
    public void dailyTenorLiborRejectsEurosBeforeSubscribing() {
        assertRejected("LiborON Actual/360", EUR_LIBOR, h -> new DailyTenorLibor("Libor", 0,
                new EURCurrency(), new Target(), new Actual360(), h));
    }

    @Test
    public void eurLiborRejectsDailyTenorsBeforeSubscribing() {
        assertRejected("EURLiborSN Actual/360", DAILY,
                h -> new EURLibor(new Period(1, TimeUnit.Days), h));
    }

    @Test
    public void bbswRejectsDailyTenorsBeforeSubscribing() {
        assertRejected("BbswON Actual/365 (Fixed)", DAILY,
                h -> new Bbsw(new Period(1, TimeUnit.Days), h));
    }

    @Test
    public void biborRejectsDailyTenorsBeforeSubscribing() {
        assertRejected("BiborSN Actual/365 (Fixed)", DAILY,
                h -> new Bibor(new Period(1, TimeUnit.Days), h));
    }

    @Test
    public void bkbmRejectsDailyTenorsBeforeSubscribing() {
        assertRejected("BkbmON Actual/365 (Fixed)", DAILY,
                h -> new Bkbm(new Period(1, TimeUnit.Days), h));
    }
}
