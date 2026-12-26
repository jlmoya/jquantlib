package org.jquantlib.testsuite.indexes;

import java.util.Map;
import java.util.function.Supplier;

import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.EURLibor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.ibor.CustomIborIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.GBPLibor;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The fixing, value and maturity dates of indexes against C++. Reference:
 * {@code migration-harness/cpp/probes/indexes/index_dates_probe.cpp}.
 */
public class IndexDatesTest {

    private final ReferenceCheck check = new ReferenceCheck();

    /** A date, or the reason why there is none. */
    private void date(final String what, final Object cpp, final Supplier<Date> date) {
        if (cpp instanceof String) {
            check.error(what, cpp, date::get);
        } else {
            check.date(what, cpp, date);
        }
    }

    @Test
    public void matchesCpp() {
        final Map<String, InterestRateIndex> indexes = Map.of("BMA", new BMAIndex(), //
                "Custom", new CustomIborIndex("custom", new Period(3, TimeUnit.Months), 2, new EURCurrency(),
                        new Target(), new UnitedStates(UnitedStates.Market.GOVERNMENTBOND), new UnitedKingdom(),
                        BusinessDayConvention.ModifiedFollowing, true, new Actual360()), //
                "Estr", new Estr(), //
                "EURLibor3M", new EURLibor3M(), //
                "Euribor6M", new Euribor6M(), //
                "EuriborSwap5Y", new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years)), //
                "GBPLibor1M", new GBPLibor(new Period(1, TimeUnit.Months)), //
                "USDLibor6M", new USDLibor(new Period(6, TimeUnit.Months)));
        final ReferenceReader reference = ReferenceReader.load("indexes/index_dates");
        for (final String serial : reference.caseNames()) {
            final JSONObject cpp = (JSONObject) reference.getCase(serial).expectedRaw();
            final Date d = new Date(Integer.parseInt(serial));
            for (final String name : cpp.keySet()) {
                final InterestRateIndex index = indexes.get(name);
                final JSONArray dates = cpp.getJSONArray(name);
                date(name + ", fixing date for " + d, dates.get(0), () -> index.fixingDate(d));
                date(name + ", value date of " + d, dates.get(1), () -> index.valueDate(d));
                date(name + ", maturity from " + d, dates.get(2), () -> index.maturityDate(d));
                check.same(name + ", can fix on " + d, dates.get(3), () -> index.isValidFixingDate(d));
            }
        }
        check.assertNoDifference();
    }
}
