package org.jquantlib.testsuite.daycounters;

import static org.junit.Assert.assertEquals;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual364;
import org.jquantlib.daycounters.Actual36525;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Actual366;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.Business252;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.SimpleDayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.daycounters.Thirty365;
import org.jquantlib.math.Constants;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link DayCounter#yearFractionToDate} against C++ v1.44.1: times of dates and between two dates, half way too, and a
 * few hundred epsilons away from them.
 */
public class YearFractionToDateTest {

    private static final Map<String, DayCounter> COUNTERS = new LinkedHashMap<>();
    static {
        COUNTERS.put("Actual365Fixed", new Actual365Fixed());
        COUNTERS.put("Actual365Fixed, no leap", new Actual365Fixed(Actual365Fixed.Convention.NoLeap));
        COUNTERS.put("Actual360", new Actual360());
        COUNTERS.put("Actual360, last day", new Actual360(true));
        COUNTERS.put("Actual36525", new Actual36525());
        COUNTERS.put("Actual364", new Actual364());
        COUNTERS.put("Actual366, last day", new Actual366(true));
        COUNTERS.put("ActualActual, ISDA", new ActualActual(ActualActual.Convention.ISDA));
        COUNTERS.put("ActualActual, ISMA", new ActualActual(ActualActual.Convention.ISMA));
        COUNTERS.put("ActualActual, AFB", new ActualActual(ActualActual.Convention.AFB));
        COUNTERS.put("Business252", new Business252());
        COUNTERS.put("Thirty360, USA", new Thirty360(Thirty360.Convention.USA));
        COUNTERS.put("Thirty360, BondBasis", new Thirty360(Thirty360.Convention.BondBasis));
        COUNTERS.put("Thirty360, European", new Thirty360(Thirty360.Convention.European));
        COUNTERS.put("Thirty360, Italian", new Thirty360(Thirty360.Convention.Italian));
        COUNTERS.put("Thirty360, German", new Thirty360(Thirty360.Convention.German));
        COUNTERS.put("Thirty365", new Thirty365());
        COUNTERS.put("SimpleDayCounter", new SimpleDayCounter());
    }

    private final ReferenceReader reference = ReferenceReader.load("time/year_fraction_to_date");
    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void datesMatchCpp() {
        for (final String name : reference.caseNames()) {
            if (!COUNTERS.containsKey(name)) {
                continue;
            }
            final DayCounter dc = COUNTERS.get(name);
            final ReferenceReader.Case c = reference.getCase(name);
            final JSONObject inputs = c.inputs();
            final Date from = new Date(inputs.getLong("reference"));
            final JSONArray days = inputs.getJSONArray("days");
            final JSONArray parts = inputs.getJSONArray("parts");
            final JSONArray epsilons = inputs.getJSONArray("epsilons");
            final String[] expected = ((String) c.expectedRaw()).trim().split(" ");
            int k = 0;
            for (int i = 0; i < days.length(); i++) {
                final double t = dc.yearFraction(from, from.add(days.getInt(i)));
                final double next = dc.yearFraction(from, from.add(days.getInt(i) + 1));
                for (int p = 0; p < parts.length(); p++) {
                    for (int e = 0; e < epsilons.length(); e++) {
                        final double time = t + parts.getDouble(p) * (next - t)
                                + epsilons.getInt(e) * Constants.QL_EPSILON;
                        check.same(name + " " + days.getInt(i) + " + " + parts.getDouble(p) + ", " + epsilons.getInt(e),
                                Long.valueOf(expected[k++]),
                                () -> DayCounter.yearFractionToDate(dc, from, time).sub(from));
                    }
                }
            }
            assertEquals(expected.length, k);
        }
        check.assertNoDifference();
    }

    @Test
    public void tooManyDaysAreRefused() {
        final ReferenceReader.Case c = reference.getCase("refused");
        final JSONArray times = c.inputs().getJSONArray("times");
        final JSONArray messages = (JSONArray) c.expectedRaw();
        for (int i = 0; i < times.length(); i++) {
            final double t = times.getDouble(i);
            check.error("t = " + t, messages.get(i), () -> DayCounter.yearFractionToDate(new Actual365Fixed(),
                    new Date(31, Month.January, 2023), t));
        }
        check.assertNoDifference();
    }

    /** A date without a time of day stays as it is, as in the default build of C++. */
    @Test
    public void roundToDayStart() {
        assertEquals(((Number) reference.getCase("round to the start of the day").expectedRaw()).longValue(),
                DayCounter.roundToDayStart(new Date(31, Month.January, 2023)).serialNumber());
    }

    /** As with QL_HIGH_RESOLUTION_DATE in C++ (yearfractiontodate.cpp:103-108), whose build the harness does not have. */
    @Test
    public void aTimeOfDayIsRoundedToTheNearestMidnight() {
        final Date morning = DayCounter.roundToDayStart(new Date(31, Month.January, 2023, 11, 59, 59));
        assertEquals(new Date(31, Month.January, 2023), morning);
        assertEquals(0L, morning.timeOfDayNanos());
        final Date noon = DayCounter.roundToDayStart(new Date(31, Month.January, 2023, 12, 0, 0));
        assertEquals(new Date(1, Month.February, 2023), noon);
        assertEquals(0L, noon.timeOfDayNanos());
    }
}
