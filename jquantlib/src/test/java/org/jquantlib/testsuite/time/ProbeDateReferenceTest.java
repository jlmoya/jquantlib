/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import static org.junit.Assert.assertEquals;

import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.DateParser;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class ProbeDateReferenceTest {

    @Test
    public void epochSerial() {
        final ReferenceReader.Case epoch = ReferenceReader.load("_smoke_test").getCase("epochSerial");
        final JSONObject in = epoch.inputs();
        final Date date = new Date(in.getInt("day"), in.getInt("month"), in.getInt("year"));
        assertEquals(epoch.expectedLong(), date.serialNumber());
    }

    @Test
    public void cdsDates() {
        final ReferenceReader ref = ReferenceReader.load("time/cds_schedule");
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final DateGeneration.Rule rule = switch (in.getInt("rule")) {
                case 7 -> DateGeneration.Rule.OldCDS;
                case 8 -> DateGeneration.Rule.CDS;
                case 9 -> DateGeneration.Rule.CDS2015;
                default -> throw new AssertionError(name);
            };
            if (in.has("date")) {
                assertEquals(name, DateParser.parseISO(cpp.getString("previous_twentieth")),
                        Schedule.previousTwentieth(DateParser.parseISO(in.getString("date")), rule));
            } else {
                final Period tenor = new Period(in.getInt("tenor_months"), TimeUnit.Months);
                if (in.has("trade_date")) {
                    assertEquals(name, DateParser.parseISO(cpp.getString("cds_maturity")),
                            CreditDefaultSwap.cdsMaturity(DateParser.parseISO(in.getString("trade_date")), tenor, rule));
                } else {
                    final Schedule schedule = new Schedule(DateParser.parseISO(in.getString("effective")),
                            DateParser.parseISO(in.getString("termination")), tenor, new WeekendsOnly(),
                            BusinessDayConvention.Following, BusinessDayConvention.Unadjusted, rule, false);
                    final JSONArray dates = cpp.getJSONArray("dates");
                    assertEquals(name, dates.length(), schedule.size());
                    for (int i = 0; i < dates.length(); i++) {
                        assertEquals(name + i, DateParser.parseISO(dates.getString(i)), schedule.at(i));
                    }
                }
            }
        }
        assertEquals(9, ref.caseNames().size());
    }
}
