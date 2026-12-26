package org.jquantlib.testsuite.time;

import static org.junit.Assert.assertEquals;

import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.DateParser;
import org.junit.Test;

public class FormattedDatesTest {
    @Test
    public void formattedDates() {
        final ReferenceReader ref = ReferenceReader.load("time/formatted_dates");
        final ReferenceCheck check = new ReferenceCheck();
        for ( final String name : ref.caseNames() ) {
            final ReferenceReader.Case entry = ref.getCase(name);
            final String input = entry.inputs().getString("input");
            final String format = entry.inputs().getString("format");
            if ( entry.expectedRaw() instanceof Number expected ) {
                assertEquals(name, expected.longValue(), DateParser.parseFormatted(input, format).serialNumber());
            } else {
                check.error(name, entry.expectedRaw(), () -> DateParser.parseFormatted(input, format));
            }
        }
        check.assertNoDifference();
    }
}
