/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.patterns;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.inflation.EUHICPXT;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionlet;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionletAdapter;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DefaultObservable;
import org.jquantlib.util.Observable;
import org.jquantlib.util.ObservableSettings;
import org.jquantlib.util.Observer;
import org.junit.After;
import org.junit.Test;

/**
 * Port of {@code test-suite/observable.cpp}. The tests for the thread-safe observers use the threads and the garbage
 * collection of Java.
 */
public class ObservableTest {

    public ObservableTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /**
     * Defensive teardown - always restore the global
     * {@link ObservableSettings} to the default "updates enabled"
     * state, even if a test threw mid-flight.
     */
    @After
    public void tearDown() {
        ObservableSettings.instance().enableUpdates();
    }

    /**
     * Mirror of C++ {@code UpdateCounter}: counts how many times
     * {@code update()} has been called. Counter is volatile so a
     * post-join read on the test thread sees the final value written
     * by worker threads in the threading tests.
     */
    private static final class UpdateCounter implements Observer {
        private volatile int counter = 0;
        @Override public void update() { ++counter; }
        int counter() { return counter; }
    }

    /** An {@link UpdateCounter} of the threading cases; C++ counts its constructors and destructors. */
    private static final class MTUpdateCounter implements Observer {
        private static final List<WeakReference<MTUpdateCounter>> INSTANCES = new ArrayList<>();
        private volatile int counter = 0;

        MTUpdateCounter() {
            INSTANCES.add(new WeakReference<>(this));
        }

        @Override public void update() { ++counter; }
        int counter() { return counter; }

        /** The number of observers that are still there, after as many collections as it takes to come to the target. */
        static int instanceCounter(final int target) throws InterruptedException {
            for (int i = 0; i < 50; i++) {
                System.gc();
                INSTANCES.removeIf(instance -> instance.get() == null);
                if (INSTANCES.size() <= target) {
                    break;
                }
                Thread.sleep(10L);
            }
            return INSTANCES.size();
        }
    }

    /** The thread of the C++ suite that lets go of the observers, and of Java that collects them. */
    private static final class GarbageCollector implements Runnable {
        private final List<MTUpdateCounter> objList = new ArrayList<>();
        private volatile boolean terminate = false;

        void addObj(final MTUpdateCounter updateCounter) {
            synchronized (objList) {
                objList.add(updateCounter);
            }
        }

        @Override
        public void run() {
            while (!terminate) {
                final boolean collect;
                synchronized (objList) {
                    collect = objList.size() > 20;
                    if (collect) {
                        objList.clear();
                    }
                }
                if (collect) {
                    System.gc();
                }
                try {
                    Thread.sleep(2L);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            synchronized (objList) {
                objList.clear();
            }
        }

        void terminate() {
            terminate = true;
        }
    }

    @Test
    public void testDuplicateRegistration() {
        QL.info("Testing duplicate observer registration...");

        final Observable observable = new DefaultObservable(new SimpleQuote());
        final UpdateCounter firstObserver = new UpdateCounter();
        final UpdateCounter secondObserver = new UpdateCounter();

        observable.addObserver(firstObserver);
        assertEquals(1, observable.countObservers());
        observable.addObserver(firstObserver);
        assertEquals(1, observable.countObservers());
        observable.addObserver(secondObserver);

        observable.notifyObservers();
        assertEquals(1, firstObserver.counter());
        assertEquals(1, secondObserver.counter());

        observable.deleteObserver(firstObserver);
        assertEquals(1, observable.countObservers());
        observable.notifyObservers();
        assertEquals(1, firstObserver.counter());
        assertEquals(2, secondObserver.counter());

        observable.addObserver(firstObserver);
        assertEquals(2, observable.countObservers());
        observable.notifyObservers();
        assertEquals(2, firstObserver.counter());
        assertEquals(3, secondObserver.counter());
    }

    /**
     * Java port of C++ {@code testObservableSettings}. Exercises the
     * three modes:
     * <ul>
     *   <li>{@code disableUpdates(false)} - drop notifications.</li>
     *   <li>{@code disableUpdates(true)} - defer notifications;
     *       single dispatch on {@code enableUpdates()}.</li>
     *   <li>multiple observers + deferred batching - each observer
     *       receives exactly one update on enableUpdates.</li>
     * </ul>
     */
    @Test
    public void testObservableSettings() {
        QL.info("Testing observable settings...");

        final SimpleQuote quote = new SimpleQuote(100.0);
        final UpdateCounter updateCounter = new UpdateCounter();

        quote.addObserver(updateCounter);
        if (updateCounter.counter() != 0) {
            fail("update counter value is not zero");
        }

        quote.setValue(1.0);
        if (updateCounter.counter() != 1) {
            fail("update counter value is not one (after first setValue)");
        }

        // disableUpdates(false): notifications dropped silently
        ObservableSettings.instance().disableUpdates(false);
        quote.setValue(2.0);
        if (updateCounter.counter() != 1) {
            fail("update counter value is not one (after disableUpdates(false))");
        }
        ObservableSettings.instance().enableUpdates();
        if (updateCounter.counter() != 1) {
            fail("update counter value is not one (after enableUpdates with no deferred)");
        }

        // disableUpdates(true): notifications deferred; one dispatch on
        // enableUpdates() regardless of how many setValues fired
        ObservableSettings.instance().disableUpdates(true);
        quote.setValue(3.0);
        if (updateCounter.counter() != 1) {
            fail("update counter value is not one (after disableUpdates(true) + setValue)");
        }
        ObservableSettings.instance().enableUpdates();
        if (updateCounter.counter() != 2) {
            fail("update counter value is not two (after enableUpdates drained deferred)");
        }

        // multi-observer + multi-setValue batch under deferred mode
        final UpdateCounter updateCounter2 = new UpdateCounter();
        quote.addObserver(updateCounter2);
        ObservableSettings.instance().disableUpdates(true);
        for (int i = 0; i < 10; ++i) {
            quote.setValue((double) i);
        }
        if (updateCounter.counter() != 2) {
            fail("update counter value is not two (during deferred batch of 10)");
        }
        ObservableSettings.instance().enableUpdates();
        if (updateCounter.counter() != 3 || updateCounter2.counter() != 1) {
            fail("update counter values are not correct: counter=" + updateCounter.counter()
                    + " counter2=" + updateCounter2.counter()
                    + " (expected 3 and 1)");
        }
    }

    /**
     * Observers that nobody holds disappear while others register and are told. C++ has this case in its build with
     * the thread-safe observers.
     */
    @Test(timeout = 300_000L)
    public void testAsyncGarbagCollector() throws Exception {
        QL.info("Testing observer pattern with an asynchronous garbage collector (JVM/.NET use case)...");

        final SimpleQuote quote = new SimpleQuote(-1.0);

        final GarbageCollector gc = new GarbageCollector();
        final Thread workerThread = new Thread(gc);
        workerThread.start();
        try {
            for (int i = 0; i < 10000; ++i) {
                final MTUpdateCounter observer = new MTUpdateCounter();
                quote.addObserver(observer);
                gc.addObj(observer);

                for (int j = 0; j < 10; ++j) {
                    quote.setValue(j);
                }
            }
        } finally {
            gc.terminate();
            workerThread.join();
        }

        assertEquals("garbage collection does not work.", 0, MTUpdateCounter.instanceCounter(0));
    }

    /** As the case before, while the updates are deferred: what is deferred does not keep an observer. */
    @Test(timeout = 300_000L)
    public void testMultiThreadingGlobalSettings() throws Exception {
        QL.info("Testing observer global settings in a multithreading environment...");

        final SimpleQuote quote = new SimpleQuote(-1.0);

        ObservableSettings.instance().disableUpdates(true);

        final GarbageCollector gc = new GarbageCollector();
        final Thread workerThread = new Thread(gc);
        workerThread.start();
        final List<MTUpdateCounter> localList = new ArrayList<>();
        try {
            for (int i = 0; i < 4000; ++i) {
                final MTUpdateCounter observer = new MTUpdateCounter();
                quote.addObserver(observer);

                if ((i % 4) == 0) {
                    localList.add(observer);
                    for (int j = 0; j < 5; ++j) {
                        quote.setValue(j);
                    }
                }
                gc.addObj(observer);
            }
        } finally {
            gc.terminate();
            workerThread.join();
        }

        assertEquals("garbage collection does not work.", localList.size(),
                MTUpdateCounter.instanceCounter(localList.size()));

        for (final MTUpdateCounter counter : localList) {
            assertEquals("notification should have been blocked", 0, counter.counter());
        }

        ObservableSettings.instance().enableUpdates();

        for (final MTUpdateCounter counter : localList) {
            assertEquals("only one notification should have been sent", 1, counter.counter());
        }
    }

    /** Four threads register observers and change the quote at the same time, while the updates are deferred. */
    @Test(timeout = 60_000L)
    public void observersRegisteredByManyThreadsAreToldOnceAfterDeferredUpdates() throws Exception {
        final SimpleQuote quote = new SimpleQuote(-1.0);

        ObservableSettings.instance().disableUpdates(true);
        try {
            final int nThreads = 4;
            final int iterationsPerThread = 1000;
            // Strong-ref bag mirrors the C++ {@code localList}: every
            // 4th observer is retained for the post-drain assertion;
            // the rest are released so the JVM is free to collect them.
            final List<UpdateCounter> retained =
                    java.util.Collections.synchronizedList(
                            new ArrayList<>());

            final CyclicBarrier start = new CyclicBarrier(nThreads);
            final CountDownLatch done = new CountDownLatch(nThreads);
            final ExecutorService pool =
                    Executors.newFixedThreadPool(nThreads);
            final List<java.util.concurrent.Future<?>> futures =
                    new ArrayList<>(nThreads);

            for (int t = 0; t < nThreads; t++) {
                futures.add(pool.submit(new Runnable() {
                    @Override public void run() {
                        try {
                            start.await();
                            for (int i = 0; i < iterationsPerThread; i++) {
                                final UpdateCounter observer = new UpdateCounter();
                                quote.addObserver(observer);
                                if ((i % 4) == 0) {
                                    retained.add(observer);
                                    for (int j = 0; j < 5; j++) {
                                        // Deferred-mode: each setValue
                                        // adds the observer to the
                                        // ObservableSettings deferred
                                        // queue but must NOT fire
                                        // observer.update().
                                        quote.setValue((double) j);
                                    }
                                }
                            }
                        } catch (final Exception e) {
                            throw new RuntimeException(e);
                        } finally {
                            done.countDown();
                        }
                    }
                }));
            }

            if (!done.await(45L, java.util.concurrent.TimeUnit.SECONDS)) {
                pool.shutdownNow();
                fail("worker threads did not complete in time - possible deadlock");
            }
            pool.shutdown();
            if (!pool.awaitTermination(5L, java.util.concurrent.TimeUnit.SECONDS)) {
                pool.shutdownNow();
                fail("executor pool did not terminate");
            }
            // Surface any exception thrown inside a worker.
            for (final java.util.concurrent.Future<?> f : futures) {
                f.get(5L, java.util.concurrent.TimeUnit.SECONDS);
            }

            // Invariant (1): no retained observer saw an update while
            // deferred mode was in force.
            for (final UpdateCounter c : retained) {
                if (c.counter() != 0) {
                    fail("notification should have been blocked while "
                       + "ObservableSettings was disabled (deferred). "
                       + "Saw counter=" + c.counter());
                }
            }

            // Drain. Every retained observer must see exactly one
            // notification (the deferred queue dedups by identity).
            ObservableSettings.instance().enableUpdates();

            for (final UpdateCounter c : retained) {
                if (c.counter() != 1) {
                    fail("only one notification should have been sent. "
                       + "Saw counter=" + c.counter());
                }
            }
            // Sanity: we must have retained at least one observer.
            if (retained.isEmpty()) {
                fail("no observers were retained - test setup mistake");
            }
        } finally {
            ObservableSettings.instance().enableUpdates();
        }
    }

    /**
     * Java port of C++ v1.42.1 {@code testDeepUpdate} (test-suite/observable.cpp).
     *
     * <p>Exercises {@link Observer#deepUpdate()} cascading through a
     * {@link StrippedOptionletAdapter} backed by a {@link StrippedOptionlet}
     * whose vol matrix references a single shared {@link SimpleQuote}.
     *
     * <p>Under {@code ObservableSettings.disableUpdates(true)} (deferred mode),
     * the quote's {@code setValue} fires no notification. The adapter caches
     * the initial vol value; {@code update()} invalidates only the adapter's
     * cache (not the underlying {@code StrippedOptionlet}'s own cache, which
     * keeps the stale value); only {@code deepUpdate()} cascades through and
     * forces a re-read of the underlying quotes.
     *
     * <p>Mirrors {@code Real v1 = 0.20, v2 = 0.20, v3 = 0.20, v4 = 0.21}.
     */
    @Test
    public void testDeepUpdate() {
        QL.info("Testing deep update of observers...");

        final Date refDate = new Settings().evaluationDate().clone();

        ObservableSettings.instance().disableUpdates(true);
        try {
            // FlatForward(settlementDays=0, NullCalendar(), 0.02, Actual365Fixed())
            final FlatForward flatForward = new FlatForward(
                    0, new NullCalendar(), 0.02, new Actual365Fixed());
            final Handle<YieldTermStructure> yts =
                    new Handle<YieldTermStructure>(flatForward);
            // Euribor(3*Months, yts) — mirrors C++ ext::make_shared<Euribor>(3*Months, yts).
            final IborIndex ibor = new Euribor(new Period(3, TimeUnit.Months), yts);
            final SimpleQuote q = new SimpleQuote(0.20);
            final Handle<Quote> qHandle = new Handle<Quote>(q);

            // strikes = {0.01, 0.02}
            final List<Double> strikes = new ArrayList<>(2);
            strikes.add(0.01);
            strikes.add(0.02);

            // dates = {refDate + 90, refDate + 180}
            final List<Date> dates = new ArrayList<>(2);
            dates.add(refDate.add(90));
            dates.add(refDate.add(180));

            // 2x2 vol-quote matrix, all rows hold the same shared quote.
            final List<List<Handle<? extends Quote>>> quotes =
                    new ArrayList<List<Handle<? extends Quote>>>(2);
            for (int i = 0; i < 2; ++i) {
                final List<Handle<? extends Quote>> row =
                        new ArrayList<>(2);
                row.add(qHandle);
                row.add(qHandle);
                quotes.add(row);
            }

            final StrippedOptionlet stripped = StrippedOptionlet.ofUniformStrikes(
                    0, new NullCalendar(), BusinessDayConvention.Unadjusted,
                    ibor, dates, strikes, quotes, new Actual365Fixed());

            final StrippedOptionletAdapter vol = new StrippedOptionletAdapter(stripped);

            final Date queryDate = refDate.add(100);
            final double v1 = vol.volatility(queryDate, 0.01);
            q.setValue(0.21);
            final double v2 = vol.volatility(queryDate, 0.01);
            vol.update();
            final double v3 = vol.volatility(queryDate, 0.01);
            vol.deepUpdate();
            final double v4 = vol.volatility(queryDate, 0.01);

            // 1e-10 percent
            final double tol = 1.0E-12 * 0.20;
            assertEquals("v1 (initial cached vol)", 0.20, v1, tol);
            assertEquals("v2 (deferred quote update; cache unchanged)", 0.20, v2, tol);
            assertEquals("v3 (adapter.update() does not cascade)", 0.20, v3, tol);
            assertEquals("v4 (deepUpdate() forces re-read from quote)", 0.21, v4, tol);
        } finally {
            ObservableSettings.instance().enableUpdates();
        }
    }

    /**
     * A minimal {@link Observer} that does nothing - used to exercise
     * {@code deleteObserver} on an Observable with an unrelated observer.
     */
    private static final class DummyObserver implements Observer {
        @Override
        public void update() { /* no-op */ }
    }

    @Test
    public void testEmptyObserverList() {
        QL.info("Testing unregisterWith call on empty observer...");

        // C++ test creates a DummyObserver then calls unregisterWith(quote);
        // the observer was never registered with the quote, so the call
        // must be a no-op rather than throwing.
        final DummyObserver dummy = new DummyObserver();
        final SimpleQuote quote = new SimpleQuote(10.0);
        // Java equivalent: deleteObserver on a quote that doesn't hold
        // the observer must be a safe no-op.
        try {
            quote.deleteObserver(dummy);
        } catch (final RuntimeException e) {
            fail("deleteObserver on missing observer should be a no-op, threw: " + e);
        }
    }

    @Test
    public void testAddAndDeleteObserverDuringNotifyObservers() {
        QL.info("Testing addition and deletion of observers during notifyObserver...");

        final int nrInitialObserver = 20;
        final MersenneTwisterUniformRng rng = new MersenneTwisterUniformRng(42);
        for (int t = 0; t < 100; t++) {
            final TestSetup setup = new TestSetup(rng);
            for (int i = 0; i < nrInitialObserver; i++) {
                final boolean changes = i == nrInitialObserver / 3 || i == nrInitialObserver / 2;
                final TestObserver obs = new TestObserver(changes ? setup : null);
                setup.observable.addObserver(obs);
                setup.expected.add(obs);
            }
            setup.observable.notifyObservers();
            for (final TestObserver obs : setup.expected) {
                if (obs.updates == 0) {
                    fail("missed observer update detected");
                }
            }
        }
    }

    private static final class TestSetup {
        private final MersenneTwisterUniformRng rng;
        private final SimpleQuote observable = new SimpleQuote(0.0);
        private final List<TestObserver> expected = new ArrayList<TestObserver>();
        private final List<TestObserver> additional = new ArrayList<TestObserver>();

        private TestSetup(final MersenneTwisterUniformRng rng) {
            this.rng = rng;
        }
    }

    /** Counts its updates; with a setup, each update also adds 100 observers and drops up to five. */
    private static final class TestObserver implements Observer {
        private final TestSetup setup;
        private int updates = 0;

        private TestObserver(final TestSetup setup) {
            this.setup = setup;
        }

        @Override
        public void update() {
            ++updates;
            if (setup == null) {
                return;
            }
            for (int i = 0; i < 100; i++) {
                final TestObserver obs = new TestObserver(null);
                setup.observable.addObserver(obs);
                setup.additional.add(obs);
            }
            for (int i = 0; i < 5; i++) {
                final int j = (int) (setup.rng.nextInt32() % setup.expected.size());
                if (setup.expected.get(j) != this) {
                    setup.expected.remove(j);
                }
            }
        }
    }

    /**
     * Faithful port of C++ {@code testDeferredObserverLifetime}
     * (observable.cpp:403-415, v1.42.1).
     *
     * <p>This is a lifetime-semantics smoke test. The C++ test was added
     * to verify that toggling
     * {@link ObservableSettings#disableUpdates(boolean) disableUpdates(true)}
     * and then {@link ObservableSettings#enableUpdates()} around a
     * change to {@link Settings#evaluationDate} does not crash when a
     * {@link ZeroCouponInflationSwapHelper} (which observes evaluation
     * date) is the deferred observer being drained on
     * {@code enableUpdates()}. The C++ failure mode was a use-after-free
     * on the helper when the observable-settings deferred-updates queue
     * fired after the helper had been destroyed; the C++ fix tracks
     * helper lifetime via {@code weak_ptr} inside the deferred queue.
     *
     * <p>Java port: {@link ZeroCouponInflationSwapHelper} is GC-managed,
     * but the deferred-updates path is still exercised end-to-end —
     * the test passes if the construct / disable / setEvaluationDate /
     * enable sequence runs to completion without throwing.
     *
     * <p>Phase 5e.5b-CFC-d-209 — un-ignored after
     * {@link ZeroCouponInflationSwapHelper} landed
     * (Phase 5e.5b-CFC-d-204).
     */
    @Test
    public void testDeferredObserverLifetime() {
        QL.info("Testing deferred-observer lifetime for "
              + "ZeroCouponInflationSwapHelper...");

        final Settings settings = new Settings();
        final Date today = new Date(24, Month.December, 2025);
        final Date savedEvalDate = settings.evaluationDate().clone();
        try {
            settings.setEvaluationDate(today);
            final Handle<Quote> quote =
                    new Handle<Quote>(new SimpleQuote(0.02));

            // Construct the helper — registers as an observer of
            // {@code Settings.evaluationDate} and {@code quote}.
            // We retain a reference for the duration of the test to
            // mirror C++ shared_ptr semantics.
            final ZeroCouponInflationSwapHelper zciHelper =
                    new ZeroCouponInflationSwapHelper(
                            quote,
                            new Period(3, TimeUnit.Months),
                            new Date(29, Month.December, 2026),
                            new Target(),
                            BusinessDayConvention.ModifiedFollowing,
                            new ActualActual(ActualActual.Convention.ISDA),
                            new EUHICPXT(),
                            CPI.InterpolationType.Flat);

            // Defer + bump evaluation date + drain. Must not throw.
            ObservableSettings.instance().disableUpdates(true);
            settings.setEvaluationDate(new Date(29, Month.December, 2025));
            ObservableSettings.instance().enableUpdates();

            // Reference the helper after the deferred drain to prevent
            // the JVM from collecting it mid-drain (mirrors the C++
            // contract that the observer must be alive when the deferred
            // queue fires).
            if (zciHelper == null) {
                fail("helper unexpectedly null");
            }
        } finally {
            settings.setEvaluationDate(savedEvalDate);
            ObservableSettings.instance().enableUpdates();
        }
    }

    /** Suppress unused warning for {@link Observable} import. */
    @SuppressWarnings("unused")
    private void unusedReference(final Observable o) { }
}
