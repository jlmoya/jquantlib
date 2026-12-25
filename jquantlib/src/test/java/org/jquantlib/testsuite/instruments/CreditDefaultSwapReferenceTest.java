/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.Protection;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link CreditDefaultSwap} against C++. References: {@code migration-harness/cpp/probes/python/inst_cdsinit.cpp},
 * {@code inst_cdsexpiry.cpp} and {@code inst_cdsimplied.cpp}, and
 * {@code migration-harness/cpp/probes/instruments/cds_implied_todays_flows_probe.cpp}.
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

    /** A swap is expired once its last coupon has been paid, and which day that is depends on the settings. */
    @Test
    public void expiry() {
        for (final CppCase c : CppCase.of("python/inst_cdsexpiry", comparison)) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(c.date("eval_date"));
            settings.setIncludeReferenceDateEvents(c.cpp().getBoolean("include_reference_date_events"));
            settings.setIncludeTodaysCashFlows(c.cpp().isNull("include_todays_cash_flows") ? null
                    : (Boolean) c.cpp().getBoolean("include_todays_cash_flows"));
            final Schedule schedule = new Schedule(new Date(20, Month.March, 2024), new Date(20, Month.June, 2026),
                    new Period(3, TimeUnit.Months), new WeekendsOnly(), BusinessDayConvention.Following,
                    BusinessDayConvention.Unadjusted, DateGeneration.Rule.CDS, false);
            final CreditDefaultSwap cds = new CreditDefaultSwap(Protection.Side.Buyer, NOTIONAL, 0.01, schedule,
                    BusinessDayConvention.Following, new Actual360(), true, true, new Date(20, Month.March, 2024), null,
                    new Actual360(true), true, new Date(), 3);
            final Handle<YieldTermStructure> discount =
                    new Handle<>(new FlatForward(0, new WeekendsOnly(), 0.03, new Actual365Fixed()));
            final Handle<DefaultProbabilityTermStructure> probability =
                    new Handle<>(new FlatHazardRate(0, new WeekendsOnly(), 0.02, new Actual365Fixed()));
            cds.setPricingEngine(new MidPointCdsEngine(probability, 0.4, discount));
            c.same("is_expired", cds.isExpired());
            c.tight("npv", cds::NPV);
            c.tight("fair_spread", cds::fairSpread);
            c.tight("coupon_leg_npv", cds::couponLegNPV);
            c.tight("coupon_leg_bps", cds::couponLegBPS);
            c.tight("default_leg_npv", cds::defaultLegNPV);
            c.tight("upfront_npv", cds::upfrontNPV);
        }
        comparison.verify();
    }

    @Test
    public void impliedHazardRateAndConventionalSpread() {
        for (final CppCase c : CppCase.of("python/inst_cdsimplied", comparison)) {
            final JSONObject in = c.cpp();
            new Settings().setEvaluationDate(c.date("eval_date"));
            final Schedule schedule = new Schedule(c.date("start"), new Date(20, Month.June, 2031),
                    new Period(3, TimeUnit.Months), new WeekendsOnly(), BusinessDayConvention.Following,
                    BusinessDayConvention.Unadjusted, DateGeneration.Rule.CDS, false);
            final CreditDefaultSwap cds = new CreditDefaultSwap(
                    in.getInt("side") == 0 ? Protection.Side.Buyer : Protection.Side.Seller, NOTIONAL,
                    in.getDouble("upfront"), in.getDouble("spread"), schedule, BusinessDayConvention.Following,
                    new Actual360(), true, true, c.date("protection_start"), new Date(), null, new Actual360(true),
                    true, new Date(), 3);
            final Handle<YieldTermStructure> discount =
                    new Handle<>(new FlatForward(c.date("curve_date"), 0.03, new Actual365Fixed()));
            final DayCounter dc =
                    in.getString("day_counter").equals("act365") ? new Actual365Fixed() : new Actual360();
            final double target = in.getDouble("target");
            final double recovery = in.getDouble("recovery");
            final double accuracy = in.getDouble("accuracy");
            c.tight("hazard_default_arguments", () -> cds.impliedHazardRate(target, discount, dc));
            c.tight("hazard_midpoint", () -> cds.impliedHazardRate(target, discount, dc, recovery, accuracy,
                    CreditDefaultSwap.PricingModel.Midpoint));
            c.tight("hazard_isda", () -> cds.impliedHazardRate(target, discount, dc, recovery, accuracy,
                    CreditDefaultSwap.PricingModel.ISDA));
            c.tight("spread_default_model", () -> cds.conventionalSpread(recovery, discount, dc));
            c.tight("spread_midpoint", () -> cds.conventionalSpread(recovery, discount, dc,
                    CreditDefaultSwap.PricingModel.Midpoint));
            c.tight("spread_isda", () -> cds.conventionalSpread(recovery, discount, dc,
                    CreditDefaultSwap.PricingModel.ISDA));
        }
        comparison.verify();
    }

    /** The upfront is paid on the evaluation date; Settings decide whether it counts, for both models. */
    @Test
    public void impliedValuesWithAnUpfrontPaidToday() {
        final Date today = new Date(17, Month.June, 2026);
        new Settings().setEvaluationDate(today);
        final Schedule schedule = new Schedule(new Date(20, Month.March, 2026), new Date(20, Month.June, 2031),
                new Period(3, TimeUnit.Months), new WeekendsOnly(), BusinessDayConvention.Following,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.CDS, false);
        final CreditDefaultSwap cds = new CreditDefaultSwap(Protection.Side.Buyer, NOTIONAL, 0.03, 0.01, schedule,
                BusinessDayConvention.Following, new Actual360(), true, true, today, today, null, new Actual360(true),
                true, new Date(), 3);
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        for (final CppCase c : CppCase.of("instruments/cds_implied_todays_flows", comparison)) {
            new Settings().setIncludeReferenceDateEvents(c.name().equals("reference_date_events"));
            new Settings().setIncludeTodaysCashFlows(c.name().equals("todays_cash_flows") ? true : null);
            for (final CreditDefaultSwap.PricingModel model : CreditDefaultSwap.PricingModel.values()) {
                final String suffix = "_" + model.name().toLowerCase();
                c.tight("hazard" + suffix, () -> cds.impliedHazardRate(0.0, discount, new Actual365Fixed(), 0.4, 1e-10,
                        model));
                c.tight("spread" + suffix, () -> cds.conventionalSpread(0.4, discount, new Actual365Fixed(), model));
            }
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
