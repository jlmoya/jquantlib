package org.jquantlib.testsuite.indexes;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Fixings stored for an index: what is refused, which names share a history, and who is told, against C++
 * (indexes/index_fixings_probe.cpp).
 */
public class IndexFixingsReferenceTest {

    private static final class Count implements Observer {

        private int n;

        @Override
        public void update() {
            n++;
        }

        private int taken() {
            final int k = n;
            n = 0;
            return k;
        }
    }

    private final ReferenceReader reference = ReferenceReader.load("indexes/index_fixings");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date monday = new Date(14, Month.September, 2015);
    private final Date tuesday = new Date(15, Month.September, 2015);
    private final Date saturday = new Date(12, Month.September, 2015);

    public IndexFixingsReferenceTest() {
        new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
        IndexManager.getInstance().clearHistories();
    }

    @Test
    public void refused() {
        final JSONObject cpp = (JSONObject) reference.getCase("refused").expectedRaw();
        final Euribor index = new Euribor(new Period(6, TimeUnit.Months));
        index.addFixing(monday, 0.0123456789);
        check.error("other value", cpp.get("other value"), () -> index.addFixing(monday, 0.02));
        assertEquals("no error", cpp.get("same value"));
        index.addFixing(monday, 0.0123456789);
        check.error("holiday", cpp.get("holiday"), () -> index.addFixing(saturday, 0.03));
        check.error("several", cpp.get("several"), () -> index.addFixings(List.of(monday, saturday, tuesday).iterator(),
                List.of(0.05, 0.06, 0.07).iterator(), false));
        check.value("the other day", cpp.get("the other day"), () -> index.pastFixing(tuesday));
        check.value("kept", cpp.get("kept"), () -> index.pastFixing(monday));
        index.addFixing(monday, 0.02, true);
        check.value("overwritten", cpp.get("overwritten"), () -> index.pastFixing(monday));
        check.error("past fixing", cpp.get("past fixing"), () -> index.pastFixing(saturday));

        final Euribor composite = new Euribor(new Period(6, TimeUnit.Months)) {
            @Override
            public boolean allowsNativeFixings() {
                return false;
            }
        };
        check.error("no fixings of its own", cpp.get("no fixings of its own"), () -> composite.addFixing(monday, 0.01));
        check.error("nothing to clear", cpp.get("nothing to clear"), composite::clearFixings);
        check.assertNoDifference();
    }

    private static IborIndex named(final String family) {
        return new IborIndex(family, new Period(3, TimeUnit.Months), 2, new EURCurrency(), new Target(),
                BusinessDayConvention.Following, false, new Actual360(), new Handle<YieldTermStructure>());
    }

    @Test
    public void told() {
        final JSONObject cpp = (JSONObject) reference.getCase("told").expectedRaw();
        final IborIndex upper = named("OWN");
        final IborIndex lower = named("own");
        final IborIndex again = named("OWN");
        final Euribor index = new Euribor(new Period(6, TimeUnit.Months));
        final Count sameName = new Count();
        final Count otherCase = new Count();
        again.addObserver(sameName);
        lower.addObserver(otherCase);

        upper.addFixing(monday, 0.01);
        counts("added", cpp, sameName, otherCase);
        check.values("seen by both", cpp.get("seen by both"),
                () -> new double[] {again.pastFixing(monday), lower.pastFixing(monday)});
        upper.addFixing(monday, 0.01);
        counts("added again", cpp, sameName, otherCase);
        upper.clearFixings();
        counts("cleared", cpp, sameName, otherCase);
        same("has one", cpp, List.of(again.hasHistoricalFixing(monday), lower.hasHistoricalFixing(monday)));
        IndexManager.getInstance().clearHistories();
        counts("nothing stored", cpp, sameName, otherCase);
        upper.addFixing(monday, 0.01);
        index.addFixing(monday, 0.01);
        same("histories", cpp, IndexManager.getInstance().histories());
        sameName.taken();
        otherCase.taken();
        IndexManager.getInstance().clearHistories();
        counts("all cleared", cpp, sameName, otherCase);
        same("none left", cpp, IndexManager.getInstance().histories());
        check.assertNoDifference();
    }

    private void counts(final String name, final JSONObject cpp, final Count first, final Count second) {
        same(name, cpp, List.of(first.taken(), second.taken()));
    }

    private void same(final String name, final JSONObject cpp, final List<?> values) {
        check.same(name, cpp.get(name).toString(), () -> new JSONArray(values).toString());
    }
}
