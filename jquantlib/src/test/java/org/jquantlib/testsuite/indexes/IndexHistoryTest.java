package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.time.Date;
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
}
