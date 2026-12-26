package org.jquantlib.testsuite.patterns;

import java.util.concurrent.atomic.AtomicInteger;

import org.jquantlib.Settings;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.ObservableValue;
import org.jquantlib.util.Observer;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ObservableValueTest {

    @Test
    public void dateChangesRequireAssignment() {
        final Date original = new Date(3, Month.January, 2025, 9, 17, 0, 123, 456);
        final Date input = original.clone();
        final ObservableValue<Date> box = new ObservableValue<>(input);
        final ObservableValue<Date> copy = new ObservableValue<>(box);
        final AtomicInteger updates = new AtomicInteger();
        final Observer counter = updates::incrementAndGet;
        box.addObserver(counter);
        try {
            input.inc();
            assertTrue(original.equalsExact(box.value()));
            assertTrue(original.equalsExact(copy.value()));
            box.value().inc();
            assertTrue(original.equalsExact(box.value()));
            assertTrue(original.equalsExact(copy.value()));
            assertEquals(0, updates.get());

            box.assign(input);
            assertEquals(1, updates.get());
            input.inc();
            assertTrue(original.add(1).equalsExact(box.value()));
            assertTrue(original.equalsExact(copy.value()));
            box.assign(copy);
            copy.value().inc();
            assertTrue(original.equalsExact(box.value()));
            assertEquals(2, updates.get());
            box.assign(original);
            assertEquals(3, updates.get());
            copy.assign(new Date());
            assertTrue(copy.value().isNull());
            assertEquals(3, updates.get());
        } finally {
            box.deleteObserver(counter);
        }
    }

    @Test
    public void boxedDatesDoNotShareTheSourcesObservers() {
        final Date source = new Date(3, Month.January, 2025);
        final AtomicInteger updates = new AtomicInteger();
        final Observer counter = updates::incrementAndGet;
        source.addObserver(counter);
        try {
            final ObservableValue<Date> box = new ObservableValue<>(source);
            box.value().addAssign(1);
            assertEquals(0, updates.get());
            source.addAssign(1);
            assertEquals(1, updates.get());
            final Date evaluationDate = new Settings().evaluationDate();
            evaluationDate.addObserver(counter);
            try {
                box.assign(evaluationDate);
                assertEquals(0, box.value().countObservers());
            } finally {
                evaluationDate.deleteObserver(counter);
            }
        } finally {
            source.deleteObserver(counter);
        }
    }
}
