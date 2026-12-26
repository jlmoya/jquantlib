package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import org.jquantlib.Settings;
import org.jquantlib.indexes.Euribor6M;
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
}
