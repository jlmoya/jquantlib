// jquantlib/src/test/java/org/jquantlib/testsuite/patterns/ObservableBehaviorTest.java
package org.jquantlib.testsuite.patterns;

import org.jquantlib.Settings;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.DefaultObservable;
import org.jquantlib.util.Observable;
import org.jquantlib.util.ObservableSettings;
import org.jquantlib.util.Observer;
import org.junit.Test;

import java.lang.ref.Reference;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Cross-validates Java Observable/Observer notification semantics against
 * QuantLib C++ v1.42.1 reference values (observable_probe).
 *
 * Audit findings (2026-04-23): no divergences. Java Observer.update() has no
 * args (matches C++ virtual void update()). Notification semantics are
 * identical: notify all registered observers once per notifyObservers() call,
 * zero calls to deregistered observers, cumulative count matches notifies*1.
 */
public class ObservableBehaviorTest {

    private static final ReferenceReader REF = ReferenceReader.load("patterns/observable");

    /**
     * Creates a fresh DefaultObservable backed by a minimal Observable owner.
     * DefaultObservable uses the delegation pattern: it requires a reference to
     * the "outer" Observable so it can pass it to observers. Since these tests
     * own the observable directly (not via delegation from another class), we
     * supply a do-nothing owner that forwards nothing -- the tests only check
     * the count, not which observable was passed in the notification.
     */
    private static Observable makeObservable() {
        // DelegatingOwner: an Observable that owns a DefaultObservable internally.
        // Using this pattern mirrors how production classes (e.g. Quote) do it.
        return new Observable() {
            private final DefaultObservable delegate = new DefaultObservable(this);

            @Override public void addObserver(Observer observer) { delegate.addObserver(observer); }
            @Override public int countObservers() { return delegate.countObservers(); }
            @Override public List<Observer> getObservers() { return delegate.getObservers(); }
            @Override public void deleteObserver(Observer observer) { delegate.deleteObserver(observer); }
            @Override public void deleteObservers() { delegate.deleteObservers(); }
            @Override public void notifyObservers() { delegate.notifyObservers(); }
            @Override public void notifyObservers(Object arg) { delegate.notifyObservers(arg); }
        };
    }

    @Test
    public void aFailingObserverIsReportedAfterAllAreNotified() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final Observer first = makeObserver(count);
        final Observer last = makeObserver(count);
        final Observer failing = () -> {
            throw new IllegalStateException("no quote");
        };
        obs.addObserver(first);
        obs.addObserver(failing);
        obs.addObserver(last);
        final LibraryException e = assertThrows(LibraryException.class, obs::notifyObservers);
        assertEquals("could not notify one or more observers: no quote", e.getMessage());
        assertEquals(2, count.get());
    }

    @Test
    public void assertionFailureIsReportedAfterAllObserversRun() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final AssertionError failure = new AssertionError("observer failure");
        obs.addObserver(() -> { throw failure; });
        obs.addObserver(makeObserver(count));
        obs.addObserver(makeObserver(count));

        final LibraryException error = assertThrows(LibraryException.class, obs::notifyObservers);
        assertEquals(2, count.get());
        assertEquals("could not notify one or more observers: ", error.getMessage());
        assertSame(failure, error.getCause());
    }

    @Test
    public void assertionFailureDoesNotOverwriteAnExceptionMessage() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final AssertionError failure = new AssertionError("observer failure");
        obs.addObserver(() -> { throw new IllegalStateException("refused"); });
        obs.addObserver(() -> { throw failure; });
        obs.addObserver(makeObserver(count));

        final LibraryException error = assertThrows(LibraryException.class, obs::notifyObservers);
        assertEquals(1, count.get());
        assertEquals("could not notify one or more observers: refused", error.getMessage());
        assertSame(failure, error.getCause());
    }

    @Test
    public void virtualMachineErrorStopsNotificationImmediately() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final StackOverflowError fatal = new StackOverflowError();
        obs.addObserver(() -> { throw fatal; });
        obs.addObserver(makeObserver(count));

        assertSame(fatal, assertThrows(StackOverflowError.class, obs::notifyObservers));
        assertEquals(0, count.get());
    }

    @Test
    public void aFailingObserverIsReportedAfterAllDeferredUpdates() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final Observer first = makeObserver(count);
        final Observer last = makeObserver(count);
        final Observer failing = () -> {
            throw new IllegalStateException("no quote");
        };
        obs.addObserver(first);
        obs.addObserver(failing);
        obs.addObserver(last);
        ObservableSettings.instance().disableUpdates(true);
        obs.notifyObservers();
        final LibraryException e = assertThrows(LibraryException.class, ObservableSettings.instance()::enableUpdates);
        assertEquals("could not notify one or more observers: no quote", e.getMessage());
        assertEquals(2, count.get());
    }

    @Test
    public void deferredAssertionFailureIsReportedAfterAllObserversRun() {
        final Observable obs = makeObservable();
        final AssertionError failure = new AssertionError("observer failure");
        final AtomicInteger second = new AtomicInteger();
        final AtomicInteger third = new AtomicInteger();
        obs.addObserver(() -> { throw failure; });
        obs.addObserver(makeObserver(second));
        obs.addObserver(makeObserver(third));

        final LibraryException error = deferredFailure(obs, LibraryException.class);
        assertEquals(1, second.get());
        assertEquals(1, third.get());
        assertEquals("could not notify one or more observers: ", error.getMessage());
        assertSame(failure, error.getCause());
    }

    @Test
    public void deferredAssertionFailureDoesNotOverwriteAnExceptionMessage() {
        final Observable obs = makeObservable();
        final AssertionError failure = new AssertionError("observer failure");
        final AtomicInteger count = new AtomicInteger();
        obs.addObserver(() -> { throw new IllegalStateException("refused"); });
        obs.addObserver(() -> { throw failure; });
        obs.addObserver(makeObserver(count));

        final LibraryException error = deferredFailure(obs, LibraryException.class);
        assertEquals(1, count.get());
        assertEquals("could not notify one or more observers: refused", error.getMessage());
        assertSame(failure, error.getCause());
    }

    @Test
    public void virtualMachineErrorStopsDeferredUpdatesImmediately() {
        final Observable obs = makeObservable();
        final StackOverflowError fatal = new StackOverflowError();
        final AtomicInteger count = new AtomicInteger();
        obs.addObserver(() -> { throw fatal; });
        obs.addObserver(makeObserver(count));

        assertSame(fatal, deferredFailure(obs, StackOverflowError.class));
        assertEquals(0, count.get());
    }

    private static <T extends Throwable> T deferredFailure(final Observable obs, final Class<T> type) {
        final ObservableSettings settings = ObservableSettings.instance();
        settings.disableUpdates(true);
        try {
            obs.notifyObservers();
            final T failure = assertThrows(type, settings::enableUpdates);
            assertTrue(settings.updatesEnabled());
            assertFalse(settings.updatesDeferred());
            assertFalse(settings.runningDeferredUpdates());
            return failure;
        } finally {
            // Only the observable holds strong references to the queued observers.
            Reference.reachabilityFence(obs);
            settings.enableUpdates();
        }
    }

    @Test
    public void aFailingObserverDoesNotKeepTheEvaluationDateFromChanging() {
        final Settings settings = new Settings();
        final Date saved = settings.evaluationDate().clone();
        final AtomicInteger count = new AtomicInteger();
        final Observer first = makeObserver(count);
        final Observer last = makeObserver(count);
        final AtomicInteger failures = new AtomicInteger();
        final Observer failing = () -> {
            failures.incrementAndGet();
            throw new IllegalStateException("refused");
        };
        settings.evaluationDate().addObserver(first);
        settings.evaluationDate().addObserver(failing);
        settings.evaluationDate().addObserver(last);
        try {
            final Date date = new Date(15, Month.May, 2025);
            final LibraryException error = assertThrows(LibraryException.class, () -> settings.setEvaluationDate(date));
            assertEquals("could not notify one or more observers: refused", error.getMessage());
            assertEquals(date, settings.evaluationDate());
            assertEquals(2, count.get());
            assertEquals(1, failures.get());

            settings.setEvaluationDate(date);
            assertEquals(2, count.get());
            assertEquals(1, failures.get());

            final Date next = date.add(1);
            assertThrows(LibraryException.class, () -> settings.setEvaluationDate(next));
            assertEquals(next, settings.evaluationDate());
            assertEquals(4, count.get());
            assertEquals(2, failures.get());
        } finally {
            settings.evaluationDate().deleteObserver(first);
            settings.evaluationDate().deleteObserver(last);
            settings.evaluationDate().deleteObserver(failing);
            settings.setEvaluationDate(saved);
        }
    }

    @Test
    public void singleNotify() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final Observer o = makeObserver(count);
        obs.addObserver(o);
        obs.notifyObservers();
        assertEquals(REF.getCase("singleNotify").expectedLong(), count.get());
    }

    @Test
    public void deregisteredThenNotify() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final Observer o = makeObserver(count);
        obs.addObserver(o);
        obs.deleteObserver(o);
        obs.notifyObservers();
        assertEquals(REF.getCase("deregisteredThenNotify").expectedLong(), count.get());
    }

    @Test
    public void multipleNotify() {
        final Observable obs = makeObservable();
        final AtomicInteger count = new AtomicInteger();
        final Observer o = makeObserver(count);
        obs.addObserver(o);
        for (int i = 0; i < 5; i++) obs.notifyObservers();
        assertEquals(REF.getCase("multipleNotify").expectedLong(), count.get());
    }

    // Java Observer is a @FunctionalInterface-style interface with a single
    // abstract method update(). Using anonymous class for Java 11 compatibility.
    private static Observer makeObserver(final AtomicInteger count) {
        return new Observer() {
            @Override
            public void update() {
                count.incrementAndGet();
            }
        };
    }
}
