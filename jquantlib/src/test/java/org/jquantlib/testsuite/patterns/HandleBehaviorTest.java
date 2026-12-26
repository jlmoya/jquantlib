// jquantlib/src/test/java/org/jquantlib/testsuite/patterns/HandleBehaviorTest.java
package org.jquantlib.testsuite.patterns;

import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Handles and relinkable handles against the reference values of C++.
 * Reference: {@code migration-harness/cpp/probes/patterns/handle_probe.cpp}.
 */
public class HandleBehaviorTest {

    private static final ReferenceReader REF = ReferenceReader.load("patterns/handle");

    @Test
    public void basicValue() {
        final SimpleQuote q = new SimpleQuote(1.23);
        // SimpleQuote extends Quote extends Observable; Handle<SimpleQuote> is valid.
        final Handle<SimpleQuote> h = new Handle<SimpleQuote>(q);
        assertTrue(Tolerance.tight(h.currentLink().value(),
                REF.getCase("basicValue").expectedDouble()));
    }

    @Test
    public void relinkChangesValue() {
        final SimpleQuote q1 = new SimpleQuote(1.00);
        final SimpleQuote q2 = new SimpleQuote(2.00);
        final RelinkableHandle<SimpleQuote> h = new RelinkableHandle<SimpleQuote>(q1);
        final double before = h.currentLink().value();
        h.linkTo(q2);
        final double after = h.currentLink().value();

        final JSONArray expected = REF.getCase("relinkChangesValue").expectedArray();
        assertTrue(Tolerance.tight(before, expected.getDouble(0)));
        assertTrue(Tolerance.tight(after,  expected.getDouble(1)));
    }

    /** In C++ only a relinkable handle has linkTo, so that a plain one cannot be changed by who gets it. */
    @Test
    public void aPlainHandleCannotBeLinkedAgain() {
        for (final Method method : Handle.class.getMethods()) {
            assertNotEquals("linkTo", method.getName());
        }
    }
}
