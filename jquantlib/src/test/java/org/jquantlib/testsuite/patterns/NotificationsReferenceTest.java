/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.patterns;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.util.DefaultObservable;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observable;
import org.jquantlib.util.ObservableSettings;
import org.jquantlib.util.Observer;
import org.jquantlib.util.WeakReferenceObservable;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Test;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Who is told, and how often, when a handle is linked to another object, when a lazy object is frozen and thawed, and
 * when an observer registers twice or leaves while its update waits.
 * Reference: {@code migration-harness/cpp/probes/patterns/notifications_probe.cpp}.
 */
public class NotificationsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("patterns/notifications");

    private final JSONArray steps = new JSONArray();

    @After
    public void tearDown() {
        ObservableSettings.instance().enableUpdates();
    }

    private static class Counter implements Observer {
        protected int count;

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

    private static List<Observable> observables() {
        final Observable owner = new SimpleQuote(1.0);
        return List.of(new DefaultObservable(owner), new WeakReferenceObservable(owner));
    }

    @Test
    public void anObserverIsRegisteredOnlyOnce() {
        for (final Observable observable : observables()) {
            final Counter twice = new Counter();
            final Counter once = new Counter();
            steps.clear();
            observable.addObserver(twice);
            observable.addObserver(once);
            observable.addObserver(twice);
            assertEquals(2, observable.countObservers());
            assertEquals(List.of(twice, once), observable.getObservers());
            observable.notifyObservers();
            step(twice.count, once.count);
            observable.deleteObserver(twice);
            observable.notifyObservers();
            step(twice.count, once.count);
            observable.deleteObserver(twice);
            observable.addObserver(twice);
            observable.notifyObservers();
            step(twice.count, once.count);
            assertEquals(REFERENCE.getCase("registeredTwice").expectedArray().toString(), steps.toString());
        }
    }

    /** Two of them are equal when they count in the same place. */
    private record Equal(AtomicInteger updates) implements Observer {
        @Override
        public void update() {
            updates.incrementAndGet();
        }
    }

    /** C++ keeps pointers, so observers that are equal are still two. */
    @Test
    public void equalObserversAreBothTold() {
        for (final Observable observable : observables()) {
            final AtomicInteger updates = new AtomicInteger();
            final Equal first = new Equal(updates);
            final Equal second = new Equal(updates);
            observable.addObserver(first);
            observable.addObserver(second);
            observable.notifyObservers();
            assertEquals(2, updates.get());
            ObservableSettings.instance().disableUpdates(true);
            observable.notifyObservers();
            ObservableSettings.instance().enableUpdates();
            assertEquals(4, updates.get());
            observable.deleteObserver(second);
            assertSame(first, observable.getObservers().get(0));
            assertEquals(1, observable.countObservers());
        }
    }

    @Test
    public void anObserverThatLeavesIsNotToldAnyMore() {
        for (final Observable observable : observables()) {
            final Counter leaves = new Counter();
            final Counter stays = new Counter();
            steps.clear();
            observable.addObserver(leaves);
            observable.addObserver(stays);
            ObservableSettings.instance().disableUpdates(true);
            observable.notifyObservers();
            observable.deleteObserver(leaves);
            ObservableSettings.instance().enableUpdates();
            step(leaves.count, stays.count);
            assertEquals("[" + REFERENCE.getCase("leavesWhileDeferred").expectedArray() + "]", steps.toString());
        }
    }

    /** The first of a pair that is told makes the other one leave. */
    private static final class Rival extends Counter {
        private Rival other;
        private Observable observable;

        @Override
        public void update() {
            super.update();
            observable.deleteObserver(other);
        }
    }

    @Test
    public void anObserverCanMakeAnotherOneLeave() {
        for (final boolean deferred : new boolean[] { false, true }) {
            for (final Observable observable : observables()) {
                final Rival a = new Rival();
                final Rival b = new Rival();
                a.other = b;
                b.other = a;
                a.observable = b.observable = observable;
                observable.addObserver(a);
                observable.addObserver(b);
                if (deferred) {
                    ObservableSettings.instance().disableUpdates(true);
                }
                observable.notifyObservers();
                ObservableSettings.instance().enableUpdates();
                assertEquals(REFERENCE.getCase(deferred ? "leavesDuringDeferredUpdates" : "leavesDuringUpdates")
                        .expectedLong(), a.count + b.count);
            }
        }
    }

    /** Without any notification: objects come and go while the evaluation date stays as it is. */
    @Test(timeout = 60_000L)
    public void collectedObserversMakeRoomForNewOnes() throws InterruptedException {
        final Observable observable = new WeakReferenceObservable(new SimpleQuote(1.0));
        final Counter stays = new Counter();
        observable.addObserver(stays);
        for (int round = 0; round < 20; ++round) {
            Counter last = null;
            for (int i = 0; i < 1000; ++i) {
                last = new Counter();
                observable.addObserver(last);
            }
            final WeakReference<Counter> collected = new WeakReference<>(last);
            last = null;
            while (collected.get() != null) {
                System.gc();
                Thread.sleep(1L);
            }
        }
        assertTrue("still " + observable.countObservers() + " observers", observable.countObservers() <= 4000);
        observable.notifyObservers();
        assertEquals(1, stays.count);
        assertEquals(List.of(stays), observable.getObservers());
    }
}
