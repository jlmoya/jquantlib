/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflow;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicInteger;

import org.jquantlib.cashflow.IndexedCashFlow;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observer;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** An indexed cash flow is registered with its index for as long as it lives. */
public class IndexedCashFlowObserverTest {

    @Test
    public void tellsItsObserversAfterAGarbageCollection() throws InterruptedException {
        final IborIndex index = new Euribor(new Period(3, TimeUnit.Months));
        final IndexedCashFlow flow = new IndexedCashFlow(100.0, index, new Date(5, Month.January, 2026),
                new Date(5, Month.January, 2027), new Date(7, Month.January, 2027));
        // it would not pass on a change before its amount was asked for
        flow.alwaysForwardNotifications();
        final AtomicInteger notifications = new AtomicInteger();
        final Observer observer = notifications::incrementAndGet;
        flow.addObserver(observer);
        index.notifyObservers();
        assertEquals("before", 1, notifications.get());

        // observables hold their observers weakly
        final WeakReference<Object> garbage = new WeakReference<>(new Object());
        for (int i = 0; i < 100 && garbage.get() != null; i++) {
            System.gc();
            Thread.sleep(10);
        }
        assertNull("garbage collected", garbage.get());
        index.notifyObservers();
        assertEquals("after", 2, notifications.get());
        assertEquals(100.0, flow.notional(), 0.0);
    }
}
