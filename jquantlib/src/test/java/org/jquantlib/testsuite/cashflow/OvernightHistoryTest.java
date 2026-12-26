package org.jquantlib.testsuite.cashflow;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

public class OvernightHistoryTest {
    @Test
    public void plainPricersReadStoredFixings() {
        final ReferenceReader ref = ReferenceReader.load("cashflows/overnight_history");
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(16, 9, 2015);
        final OvernightIndex index = new OvernightIndex("CustomHistory", 0, new EURCurrency(),
                new Target(), new Actual360()) {
            @Override
            public double pastFixing(final Date date) {
                return 0.09;
            }
        };
        try (SavedSettings saved = new SavedSettings()) {
            new Settings().setEvaluationDate(today);
            index.addFixing(today.sub(1), 0.02);
            index.addFixing(today, 0.04);
            for (final String name : ref.caseNames()) {
                final ReferenceReader.Case c = ref.getCase(name);
                final Date start = today.add(c.inputs().getInt("offset"));
                final RateAveraging.Type method = RateAveraging.Type.valueOf(c.inputs().getString("method"));
                final OvernightIndexedCoupon coupon = new OvernightIndexedCoupon(start.add(1), 1.0, start,
                        start.add(1), index, 1.0, 0.0, new Date(), new Date(), new Actual360(), false, method);
                if (c.expectedRaw() instanceof String) {
                    check.error(name, c.expectedString(), coupon::rate);
                } else {
                    check.value(name, c.expectedRaw(), coupon::rate);
                }
            }
        } finally {
            index.clearFixings();
        }
        check.assertNoDifference();
    }
}
