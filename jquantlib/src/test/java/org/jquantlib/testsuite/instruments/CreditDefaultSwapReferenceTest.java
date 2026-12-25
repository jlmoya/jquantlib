/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.Protection;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.junit.Test;

/**
 * {@link CreditDefaultSwap} against C++. References: {@code migration-harness/cpp/probes/python/inst_cdsinit.cpp},
 * {@code inst_cdsexpiry.cpp} and {@code inst_cdsimplied.cpp}.
 */
public class CreditDefaultSwapReferenceTest {

    private static final double NOTIONAL = 10000000.0;

    private final CppComparison comparison = new CppComparison();

    /** What the constructors derive from their arguments, for every date-generation rule. */
    @Test
    public void init() {
        new Settings().setEvaluationDate(new Date(46190));
        for (final CppCase c : CppCase.of("python/inst_cdsinit", comparison)) {
            final Schedule schedule = schedule(c.cpp().getString("rule"));
            final JSONArray dates = c.cpp().getJSONArray("schedule");
            comparison.same(c.name() + ": schedule size", schedule.size(), dates.length());
            for (int i = 0; i < dates.length(); i++) {
                comparison.same(c.name() + ": schedule date", schedule.date(i).serialNumber(), dates.getLong(i));
            }
            final boolean rebates = c.cpp().getBoolean("in_rebates_accrual");
            final int lag = c.cpp().getInt("in_cash_settlement_days");
            final CreditDefaultSwap cds;
            try {
                cds = c.cpp().getString("ctor").equals("running")
                        ? new CreditDefaultSwap(Protection.Side.Buyer, NOTIONAL, 0.01, schedule,
                                BusinessDayConvention.Following, new Actual360(), true, true,
                                c.date("in_protection_start"), null, new Actual360(true), rebates,
                                c.date("in_trade_date"), lag)
                        : new CreditDefaultSwap(Protection.Side.Buyer, NOTIONAL, 0.02, 0.01, schedule,
                                BusinessDayConvention.Following, new Actual360(), true, true,
                                c.date("in_protection_start"), c.date("in_upfront_date"), null, new Actual360(true),
                                rebates, c.date("in_trade_date"), lag);
            } catch (final LibraryException e) {
                c.same("message", e.getMessage());
                continue;
            }
            c.same("raises", false);
            if (c.cpp().getBoolean("raises")) {
                continue;
            }
            c.same("protection_start", cds.protectionStartDate());
            c.same("protection_end", cds.protectionEndDate());
            c.same("trade_date", cds.tradeDate());
            c.same("upfront_date", cds.upfrontPayment().date());
            c.tight("upfront_amount", cds.upfrontPayment()::amount);
            c.same("rebates_accrual", cds.rebatesAccrual());
            comparison.same(c.name() + ": has a rebate", cds.accrualRebate() != null, c.cpp().has("rebate_date"));
            if (cds.accrualRebate() != null && c.cpp().has("rebate_date")) {
                c.same("rebate_date", cds.accrualRebate().date());
                c.tight("rebate_amount", cds.accrualRebate()::amount);
            }
            c.same("n_coupons", cds.coupons().size());
            c.tight("last_coupon_amount", cds.coupons().get(cds.coupons().size() - 1)::amount);
        }
        comparison.verify();
    }

    /** "none" strips the rule: the same dates, built with the constructor that takes a list of them. */
    private static Schedule schedule(final String rule) {
        final boolean none = rule.equals("none");
        final Schedule schedule = new Schedule(new Date(46190), new Date(46924), new Period(3, TimeUnit.Months),
                new WeekendsOnly(), BusinessDayConvention.Following, BusinessDayConvention.Unadjusted,
                none ? DateGeneration.Rule.TwentiethIMM : DateGeneration.Rule.valueOf(rule), false);
        return none ? new Schedule(schedule.dates(), new WeekendsOnly(), BusinessDayConvention.Following) : schedule;
    }
}
