package org.jquantlib.testsuite.patterns;

import static org.junit.Assert.assertEquals;

import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.util.Observer;
import org.junit.Test;

public class ObserverSourcesTest {
    private static final class Counter implements Observer.WithSources {
        private final Sources sources = new Sources();
        private int calls;

        @Override
        public Sources sources() {
            return sources;
        }

        @Override
        public void update() {
            ++calls;
        }
    }

    @Test
    public void removeCopiedSubscriptions() {
        final ReferenceReader ref = ReferenceReader.load("patterns/observer_sources");
        final SimpleQuote a = new SimpleQuote(1.);
        final SimpleQuote b = new SimpleQuote(2.);
        final Counter original = new Counter();
        final Counter copy = new Counter();
        a.addObserver(original);
        b.addObserver(original);
        copy.registerWithObservables(null);
        copy.registerWithObservables(original);
        copy.registerWithObservables(original);
        a.notifyObservers();
        b.notifyObservers();
        assertEquals(ref.getCase("after copy").expectedLong(), copy.calls);
        copy.unregisterWithAll();
        copy.unregisterWithAll();
        a.notifyObservers();
        b.notifyObservers();
        assertEquals(ref.getCase("after removal").expectedLong(), copy.calls);
        assertEquals(ref.getCase("original").expectedLong(), original.calls);
        copy.registerWithObservables(original);
        b.notifyObservers();
        assertEquals(ref.getCase("resubscribed").expectedLong(), copy.calls);
    }
}
