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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.jquantlib.QL;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Stock;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Port of {@code test-suite/lazyobject.cpp}. */
public class LazyObjectTest {

    public LazyObjectTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /**
     * Mirror of C++ {@code TearDown} fixture: capture the global default
     * before each test, restore it after - so individual tests can flip
     * the default without polluting subsequent tests.
     */
    private boolean savedDefault;

    @Before
    public void saveDefault() {
        savedDefault = LazyObject.Defaults.instance().forwardsAllNotifications();
    }

    @After
    public void restoreDefault() {
        if (savedDefault) {
            LazyObject.Defaults.instance().alwaysForwardNotifications();
        } else {
            LazyObject.Defaults.instance().forwardFirstNotificationOnly();
        }
    }

    @Test
    public void testDiscardingNotifications() {
        QL.info("Testing that lazy objects can discard notifications after the first against default...");

        // Flip the global default to alwaysForward, then opt this single
        // Stock back to forwardFirstOnly via the per-instance method.
        LazyObject.Defaults.instance().alwaysForwardNotifications();

        final SimpleQuote q = new SimpleQuote(0.0);
        final Instrument s = new Stock(new Handle<Quote>(q));

        final Flag f = new Flag();
        s.addObserver(f);

        s.forwardFirstNotificationOnly();

        s.NPV();
        q.setValue(1.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change");
        }

        f.lower();
        q.setValue(2.0);
        if (f.isUp()) {
            fail("Observer was notified of second change");
        }

        f.lower();
        s.NPV();
        q.setValue(3.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change after recalculation");
        }
    }

    @Test
    public void testDiscardingNotificationsByDefault() {
        QL.info("Testing that lazy objects can discard notifications after the first by default...");

        LazyObject.Defaults.instance().forwardFirstNotificationOnly();

        final SimpleQuote q = new SimpleQuote(0.0);
        final Instrument s = new Stock(new Handle<Quote>(q));

        final Flag f = new Flag();
        s.addObserver(f);

        s.NPV();
        q.setValue(1.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change");
        }

        f.lower();
        q.setValue(2.0);
        if (f.isUp()) {
            fail("Observer was notified of second change");
        }

        f.lower();
        s.NPV();
        q.setValue(3.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change after recalculation");
        }
    }

    @Test
    public void testForwardingNotificationsByDefault() {
        QL.info("Testing that lazy objects can forward all notifications by default...");

        LazyObject.Defaults.instance().alwaysForwardNotifications();

        final SimpleQuote q = new SimpleQuote(0.0);
        final Instrument s = new Stock(new Handle<Quote>(q));

        final Flag f = new Flag();
        s.addObserver(f);

        s.NPV();
        q.setValue(1.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change");
        }

        f.lower();
        q.setValue(2.0);
        if (!f.isUp()) {
            fail("Observer was not notified of second change");
        }
    }

    @Test
    public void testForwardingNotifications() {
        QL.info("Testing that lazy objects can forward all notifications against default...");

        LazyObject.Defaults.instance().forwardFirstNotificationOnly();

        final SimpleQuote q = new SimpleQuote(0.0);
        final Instrument s = new Stock(new Handle<Quote>(q));

        final Flag f = new Flag();
        s.addObserver(f);

        s.alwaysForwardNotifications();

        s.NPV();
        q.setValue(1.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change");
        }

        f.lower();
        q.setValue(2.0);
        if (!f.isUp()) {
            fail("Observer was not notified of second change");
        }
    }

    /**
     * Reference: lazyobject.cpp.
     * <p>The C++ helpers {@code Stock::registerWith(other)} and
     * {@code Stock::unregisterWithAll()} map to the Java Observable API as:
     * <ul>
     * <li>{@code s3.registerWith(s2)} -> {@code s2.addObserver(s3)}</li>
     * <li>{@code s1.unregisterWithAll()} -> {@code s1.deleteObservers()}
     * (clears the outgoing notification list; in Java the ring is
     * unreachable for GC once test-local refs go out of scope, so this
     * mirrors the C++ "break the ring" intent).</li>
     * </ul>
     */
    @Test
    public void testNotificationLoop() {
        QL.info("Testing that lazy objects manage recursive notifications...");

        LazyObject.Defaults.instance().alwaysForwardNotifications();

        final SimpleQuote q = new SimpleQuote(0.0);
        final Instrument s1 = new Stock(new Handle<Quote>(q));
        final Instrument s2 = new Stock(new Handle<Quote>());
        final Instrument s3 = new Stock(new Handle<Quote>());

        // C++ s3->registerWith(s2) <==> s2 emits, s3 listens.
        s2.addObserver(s3);
        s1.addObserver(s2);
        s3.addObserver(s1);

        final Flag f = new Flag();
        s3.addObserver(f);

        // Trigger the ring: q -> s1 -> s2 -> s3 -> s1 (silenced by updating_).
        q.setValue(2.0);

        if (!f.isUp()) {
            fail("Observer was not notified of change");
        }

        // Break the ring of dependencies (mirrors C++ unregisterWithAll() —
        // see https://github.com/lballabio/QuantLib/issues/1725 ).
        s1.deleteObservers();
        s2.deleteObservers();
        s3.deleteObservers();
    }

    /**
     * Java port of C++ {@code testNotificationAfterFailedCalculation} -
     * verifies that after a {@link LazyObject#performCalculations()} throws,
     * the lazy object still forwards a single notification on the next
     * input change (so observers learn the failed state has been invalidated).
     */
    @Test
    public void testNotificationAfterFailedCalculation() {
        QL.info("Testing that lazy objects forward notifications after a failed calculation...");

        LazyObject.Defaults.instance().forwardFirstNotificationOnly();

        final Failing s = new Failing();
        final SimpleQuote q = new SimpleQuote(0.0);
        q.addObserver(s);

        final Flag f = new Flag();
        s.addObserver(f);

        // successful calculation, then change => observer should be notified
        s.doCalculate();
        q.setValue(1.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change after successful calculation");
        }

        f.lower();

        // failed calculation
        s.failOnCalculation(true);
        try {
            s.doCalculate();
            fail("Expected intentional failure was not thrown");
        } catch (final RuntimeException expected) {
            if (!expected.getMessage().contains("intentional failure")) {
                fail("Wrong exception thrown: " + expected);
            }
        }

        if (f.isUp()) {
            fail("Observer was notified by failed calculation itself");
        }

        // fix the object
        s.failOnCalculation(false);

        // change input => observer should be notified despite the prior failure
        q.setValue(2.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change after failed calculation");
        }

        f.lower();

        // verify it can actually recalculate now
        try {
            s.doCalculate();
        } catch (final RuntimeException e) {
            fail("Unexpected exception on recovery recalculation: " + e);
        }

        if (f.isUp()) {
            fail("Observer was notified by successful recalculation itself");
        }

        // verify the "forward first only" contract is preserved:
        // after recalculation, one notification should be forwarded...
        q.setValue(3.0);
        if (!f.isUp()) {
            fail("Observer was not notified of change after recovery");
        }

        f.lower();

        // ...but a second change without recalculation should be discarded
        q.setValue(4.0);
        if (f.isUp()) {
            fail("Observer was notified of second change without recalculation");
        }
    }

    private static final class FailOnce extends LazyObject {
        private final AssertionError failure = new AssertionError("refused");
        private int attempts;

        void read() {
            calculate();
        }

        @Override
        protected void performCalculations() {
            if (++attempts == 1) {
                throw failure;
            }
        }
    }

    @Test
    public void retryAfterAnErrorRecalculatesOnce() {
        final FailOnce cache = new FailOnce();
        assertSame(cache.failure, assertThrows(AssertionError.class, cache::read));
        assertFalse(cache.isCalculated());
        cache.read();
        assertTrue(cache.isCalculated());
        cache.read();
        assertEquals(2, cache.attempts);
    }

    @Test
    public void firstUpdateAfterAnErrorConsumesTheFailure() {
        final FailOnce cache = new FailOnce();
        cache.forwardFirstNotificationOnly();
        final Flag flag = new Flag();
        cache.addObserver(flag);
        assertThrows(AssertionError.class, cache::read);
        assertFalse(flag.isUp());
        assertFalse(cache.isCalculated());
        cache.update();
        assertTrue(flag.isUp());
        flag.lower();
        cache.update();
        assertFalse(flag.isUp());
        cache.read();
        assertEquals(2, cache.attempts);
        assertTrue(cache.isCalculated());
        cache.update();
        assertTrue(flag.isUp());
    }

    @Test
    public void rejectedUpdateStillConsumesTheFailureAndReleasesTheGuard() {
        final FailOnce cache = new FailOnce();
        cache.forwardFirstNotificationOnly();
        final Observer refusing = () -> {
            throw new IllegalStateException("refused");
        };
        cache.addObserver(refusing);
        assertThrows(AssertionError.class, cache::read);
        assertThrows(LibraryException.class, cache::update);
        cache.update();
        cache.read();
        assertThrows(LibraryException.class, cache::update);
        cache.deleteObserver(refusing);
    }

    /**
     * Test-only subclass mirroring C++ {@code Failing} (inline class in
     * lazyobject.cpp): a LazyObject whose performCalculations can be
     * toggled to throw at will.
     */
    private static final class Failing extends LazyObject {
        private boolean fail = false;

        void failOnCalculation(final boolean b) {
            this.fail = b;
        }

        /** Public proxy to the protected {@link LazyObject#calculate()}. */
        void doCalculate() {
            calculate();
        }

        @Override
        protected void performCalculations() {
            if (fail) {
                throw new RuntimeException("intentional failure");
            }
        }
    }
}
