/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.MakeCreditDefaultSwap;
import org.jquantlib.instruments.Protection;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.credit.IsdaCdsEngine;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.jquantlib.util.Pair;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link CreditDefaultSwap} against C++. References: {@code migration-harness/cpp/probes/python/inst_cdsinit.cpp},
 * {@code inst_cdsexpiry.cpp}, {@code inst_cdsimplied.cpp} and {@code inst_isdacalc.cpp}, and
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

    /** The numbers behind the reconciliation with Markit in the C++ test suite, with their bootstrapped curves. */
    @Test
    public void isdaCalculator() {
        final ReferenceReader reference = ReferenceReader.load("python/inst_isdacalc");
        new Settings().setEvaluationDate(new Date(21, Month.May, 2009));
        final Handle<YieldTermStructure> discount2009 = isdaCurve("curve_2009", reference,
                new int[] {1, 2, 3, 6, 9, 12},
                new double[] {0.003081, 0.005525, 0.007163, 0.012413, 0.014, 0.015488},
                new int[] {2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30},
                new double[] {0.011907, 0.01699, 0.021198, 0.02444, 0.026937, 0.028967, 0.030504, 0.031719, 0.03279,
                        0.034535, 0.036217, 0.036981, 0.037246, 0.037605},
                Frequency.Semiannual, 3, new America.USDCurrency());
        for (final Object o : reference.getCase("trades_2009").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final Date termDate = new Date(cpp.getLong("term_date"));
            final double recovery = cpp.getDouble("recovery");
            final double hazardRate = new MakeCreditDefaultSwap(termDate, cpp.getDouble("spread"))
                    .withNominal(NOTIONAL).build().impliedHazardRate(0.0, discount2009, new Actual365Fixed(), recovery,
                            1e-10, CreditDefaultSwap.PricingModel.ISDA);
            compareTrade(new CppCase("trade to " + termDate + " at " + cpp.getDouble("spread"), cpp, comparison),
                    hazardRate, new MakeCreditDefaultSwap(termDate, 0.01).withNominal(NOTIONAL)
                            .withPricingEngine(isdaEngine(hazardRate, recovery, discount2009)).build());
        }

        new Settings().setEvaluationDate(new Date(26, Month.July, 2021));
        final Handle<YieldTermStructure> discount2021 = isdaCurve("curve_2021", reference,
                new int[] {1, 3, 6, 12}, new double[] {-0.0056, -0.005440, -0.005190, -0.004930},
                new int[] {2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 30},
                new double[] {-0.004820, -0.004420, -0.003990, -0.003520, -0.002970, -0.002370, -0.001760, -0.001140,
                        -0.000540, 0.000570, 0.001880, 0.002940, 0.002820},
                Frequency.Annual, 6, new Europe.EURCurrency());
        final Date maturity = new Date(20, Month.June, 2026);
        final double hazardRate = new MakeCreditDefaultSwap(maturity, 0.006713).withNominal(1e6).build()
                .impliedHazardRate(0.0, discount2021, new Actual365Fixed(), 0.4, 1e-10,
                        CreditDefaultSwap.PricingModel.ISDA);
        final PricingEngine engine = isdaEngine(hazardRate, 0.4, discount2021);
        for (final String name : new String[] {"single_quote", "issue_date_in_the_past"}) {
            final MakeCreditDefaultSwap trade =
                    new MakeCreditDefaultSwap(maturity, 0.01).withNominal(1e6).withPricingEngine(engine);
            if (name.equals("issue_date_in_the_past")) {
                trade.withTradeDate(new Date(20, Month.July, 2019));
            }
            compareTrade(new CppCase(name, (JSONObject) reference.getCase(name).expectedRaw(), comparison), hazardRate,
                    trade.build());
        }
        comparison.verify();
    }

    private static void compareTrade(final CppCase c, final double hazardRate, final CreditDefaultSwap cds) {
        c.tight("hazard_rate", () -> hazardRate);
        c.tight("npv", cds::NPV);
        if (c.cpp().has("fair_upfront")) {
            c.tight("fair_upfront", cds::fairUpfront);
        }
        c.tight("fair_spread", cds::fairSpread);
        c.tight("coupon_leg_npv", cds::couponLegNPV);
        c.tight("default_leg_npv", cds::defaultLegNPV);
        c.tight("accrual_rebate_npv", cds::accrualRebateNPV);
        c.same("accrual_rebate_date", cds.accrualRebate().date());
    }

    private static PricingEngine isdaEngine(final double hazardRate, final double recovery,
            final Handle<YieldTermStructure> discount) {
        return new IsdaCdsEngine(
                new Handle<DefaultProbabilityTermStructure>(
                        new FlatHazardRate(0, new WeekendsOnly(), hazardRate, new Actual365Fixed())),
                recovery, discount);
    }

    private Handle<YieldTermStructure> isdaCurve(final String name, final ReferenceReader reference,
            final int[] depositMonths, final double[] depositQuotes, final int[] swapYears, final double[] swapQuotes,
            final Frequency fixedFrequency, final int indexMonths, final Currency currency) {
        final IborIndex index = new IborIndex("IsdaIbor", new Period(indexMonths, TimeUnit.Months), 2, currency,
                new WeekendsOnly(), BusinessDayConvention.ModifiedFollowing, false, new Actual360());
        final RateHelper[] helpers = new RateHelper[depositMonths.length + swapYears.length];
        for (int i = 0; i < depositMonths.length; i++) {
            helpers[i] = new DepositRateHelper(depositQuotes[i], new Period(depositMonths[i], TimeUnit.Months), 2,
                    new WeekendsOnly(), BusinessDayConvention.ModifiedFollowing, false, new Actual360());
        }
        for (int i = 0; i < swapYears.length; i++) {
            helpers[depositMonths.length + i] = new SwapRateHelper(swapQuotes[i],
                    new Period(swapYears[i], TimeUnit.Years), new WeekendsOnly(), fixedFrequency,
                    BusinessDayConvention.ModifiedFollowing, new Thirty360(Thirty360.Convention.BondBasis), index);
        }
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve = new PiecewiseYieldCurve<>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, 0, new WeekendsOnly(), helpers,
                new Actual365Fixed());
        final JSONArray cpp = reference.getCase(name).expectedArray();
        final List<Pair<Date, Double>> nodes = curve.nodes();
        comparison.same(name + ": nodes", nodes.size(), cpp.length());
        for (int i = 0; i < cpp.length(); i++) {
            comparison.same(name + ": date", nodes.get(i).first().serialNumber(), cpp.getJSONArray(i).getLong(0));
            comparison.tight(name + ": discount", nodes.get(i).second(), cpp.getJSONArray(i).getDouble(1));
        }
        return new Handle<>(curve);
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
