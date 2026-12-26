package org.jquantlib.testsuite.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.Settings;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;
import org.jquantlib.util.Observer;
import org.junit.Test;
import org.junit.runner.Description;

public class GlobalStateListenerTest {
    @Test
    public void aFinishedFixtureNoLongerReceivesDateChanges() throws Exception {
        final GlobalStateListener scope = new GlobalStateListener();
        final Description test = Description.createTestDescription(getClass(), "fixture");
        scope.testRunStarted(test);
        final Settings settings = new Settings();
        final Date today = settings.evaluationDate();
        final int[] calls = new int[2];
        final Observer before = () -> ++calls[0];
        final Observer during = () -> {
            ++calls[1];
            throw new LibraryException("expired fixture");
        };
        today.addObserver(before);
        try {
            scope.testStarted(test);
            today.addObserver(during);
            assertThrows(LibraryException.class, () -> settings.setEvaluationDate(today.add(1)));
            assertEquals(1, calls[0]);
            assertEquals(1, calls[1]);
            scope.testFinished(test);
            assertEquals(2, calls[0]);
            assertEquals(1, calls[1]);
            settings.setEvaluationDate(today.add(2));
            assertEquals(3, calls[0]);
            assertEquals(1, calls[1]);
        } finally {
            today.deleteObserver(during);
            today.deleteObserver(before);
            settings.setEvaluationDate(today);
        }
    }
}
