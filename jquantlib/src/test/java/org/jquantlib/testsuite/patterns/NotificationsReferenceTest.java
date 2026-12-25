/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.patterns;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.junit.Test;

/**
 * Who is told, and how often, when a handle is linked to another object, and when a lazy object is frozen and thawed.
 * Reference: {@code migration-harness/cpp/probes/patterns/notifications_probe.cpp}.
 */
public class NotificationsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("patterns/notifications");

    private final JSONArray steps = new JSONArray();

    private static class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }
    }

    private static class Lazy extends LazyObject {
        private int calculations;

        @Override
        protected void performCalculations() {
            calculations++;
        }

        private void force() {
            calculate();
        }
    }

    private void step(final int... counts) {
        steps.put(new JSONArray(counts));
    }

    @Test
    public void handleTellsItsOwnObserversOnly() {
        final SimpleQuote q1 = new SimpleQuote(1.0);
        final SimpleQuote q2 = new SimpleQuote(2.0);
        final RelinkableHandle<Quote> h = new RelinkableHandle<Quote>(q1);
        final Counter ofHandle = new Counter();
        final Counter of1 = new Counter();
        final Counter of2 = new Counter();
        h.addObserver(ofHandle);
        q1.addObserver(of1);
        q2.addObserver(of2);
        final Runnable[] changes = { () -> h.linkTo(q2), () -> h.linkTo(q2), () -> q1.setValue(3.0),
                () -> q2.setValue(3.0), () -> h.linkTo(q1, false), () -> q1.setValue(4.0), () -> h.linkTo(q1, true),
                () -> q1.setValue(5.0), () -> h.linkTo(null), () -> h.linkTo(q2), h::reset };
        for (final Runnable change : changes) {
            change.run();
            step(ofHandle.count, of1.count, of2.count);
        }
        assertEquals(REFERENCE.getCase("handle").expectedArray().toString(), steps.toString());
    }

    @Test
    public void emptyHandleCannotBeDereferenced() {
        assertTrue((Boolean) REFERENCE.getCase("emptyHandle").expectedRaw());
        assertThrows(LibraryException.class, () -> new RelinkableHandle<Quote>().currentLink());
    }

    @Test
    public void lazyObjectTellsOnlyWhenItWasFrozen() {
        final Lazy lazy = new Lazy();
        final Counter counter = new Counter();
        lazy.addObserver(counter);
        final Runnable freezeAndUpdate = () -> {
            lazy.freeze();
            lazy.update();
        };
        final Runnable freezeAndRecalculate = () -> {
            lazy.freeze();
            lazy.recalculate();
        };
        for (final Runnable change : new Runnable[] { lazy::force, lazy::unfreeze, freezeAndUpdate, lazy::force,
                lazy::unfreeze, lazy::unfreeze, lazy::force, freezeAndRecalculate }) {
            change.run();
            step(counter.count, lazy.calculations);
        }
        assertEquals(REFERENCE.getCase("lazy").expectedArray().toString(), steps.toString());
    }
}
