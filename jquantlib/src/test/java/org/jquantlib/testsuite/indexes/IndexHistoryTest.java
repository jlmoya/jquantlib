package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.util.Observer;
import org.junit.Test;

public class IndexHistoryTest {
    private final Date friday = new Date(3, 1, 2025);
    private final Euribor6M index = new Euribor6M();

    @Test
    public void rejectedFixingLeavesAMissingEntry() {
        final Date saturday = friday.add(1);
        final int[] updates = {0};
        final Observer counter = () -> ++updates[0];
        index.addObserver(counter);
        try {
            index.addFixing(friday, 0.0123456789);
            final LibraryException error = assertThrows(LibraryException.class, () -> index.addFixing(saturday, 0.01));
            assertEquals("At least one invalid fixing provided: Saturday January 4th, 2025, 0.01", error.getMessage());
            assertEquals(2, updates[0]);
            assertFalse(index.hasHistoricalFixing(saturday));
            assertEquals(2, index.timeSeries().size());
            assertEquals(saturday, index.timeSeries().lastDate());
            assertEquals(Constants.NULL_REAL, index.timeSeries().get(saturday), 0.0);
        } finally {
            index.deleteObserver(counter);
        }
    }

    @Test
    public void refusedClearRetainsFixings() {
        final IndexManager manager = IndexManager.getInstance();
        index.addFixing(friday, 0.0123456789);
        final int[] updates = {0};
        final Observer counter = () -> ++updates[0];
        final Observer refusing = () -> { throw new IllegalStateException("refused"); };
        index.addObserver(counter);
        index.addObserver(refusing);
        try {
            final LibraryException error = assertThrows(LibraryException.class, index::clearFixings);
            assertEquals("could not notify one or more observers: could not notify one or more observers: refused",
                    error.getMessage());
            assertEquals(0.0123456789, index.pastFixing(friday), 0.0);
            assertThrows(LibraryException.class, manager::clearHistories);
            assertEquals(0.0123456789, index.pastFixing(friday), 0.0);
            assertThrows(LibraryException.class, () -> manager.setHistory(index.name(), new TimeSeries<>(Double.class)));
            assertEquals(0.0123456789, index.pastFixing(friday), 0.0);
            assertEquals(3, updates[0]);
            index.deleteObserver(refusing);
            index.clearFixings();
            assertEquals(4, updates[0]);
            assertFalse(index.hasHistoricalFixing(friday));
        } finally {
            index.deleteObserver(refusing);
            index.deleteObserver(counter);
        }
    }

    @Test
    public void editingACopyCannotBypassNotifications() {
        index.addFixing(friday, 0.01);
        final int[] updates = {0};
        final Observer counter = () -> ++updates[0];
        index.addObserver(counter);
        try {
            final TimeSeries<Double> local = index.timeSeries();
            local.put(friday, 0.09);
            assertEquals(0.09, local.get(friday), 0.0);
            assertEquals(0.01, index.pastFixing(friday), 0.0);
            assertEquals(0, updates[0]);
            index.addFixing(friday, 0.02, true);
            assertEquals(0.02, index.pastFixing(friday), 0.0);
            assertEquals(1, updates[0]);
        } finally {
            index.deleteObserver(counter);
        }
    }

    @Test
    public void managerCopiesHistoryOnAssignmentAndRead() {
        final IndexManager manager = IndexManager.getInstance();
        final TimeSeries<Double> source = new TimeSeries<>(Double.class);
        source.put(friday, 0.01);
        manager.setHistory(index.name(), source);
        source.clear();
        assertEquals(0.01, index.pastFixing(friday), 0.0);
        manager.getHistory(index.name()).entrySet().iterator().next().setValue(0.09);
        assertEquals(0.01, index.pastFixing(friday), 0.0);
    }
}
