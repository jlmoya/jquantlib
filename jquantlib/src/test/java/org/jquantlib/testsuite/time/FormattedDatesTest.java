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
        assertEquals(233, ref.caseNames().size());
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

    @Test
    public void malformedUtf16IsNotASeparator() {
        final ReferenceReader ref = ReferenceReader.load("time/formatted_dates");
        final Object failure = ref.getCase("not-a-date-time").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        for ( final String surrogate : new String[] { "\uD800", "\uDC00" } ) {
            check.error("input", failure, () -> DateParser.parseFormatted("2015" + surrogate + "09", "%Y-%m"));
            check.error("format", failure, () -> DateParser.parseFormatted("2015-09", "%Y" + surrogate + "%m"));
        }
        check.assertNoDifference();
    }
}
