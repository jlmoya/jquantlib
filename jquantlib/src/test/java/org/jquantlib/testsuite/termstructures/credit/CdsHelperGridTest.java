/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.termstructures.credit;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.CdsHelper;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.credit.UpfrontCdsHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.jquantlib.util.Pair;
import org.json.JSONArray;
import org.junit.Test;

/**
 * The CDS helpers for every date generation rule and pricing model, also after the evaluation date moved, and the
 * curves bootstrapped on them. Expected values: {@code migration-harness/cpp/probes/python/ts_cdshelper.cpp}.
 */
public class CdsHelperGridTest {

    /** In the order of C++, which the references number. */
    private static final DateGeneration.Rule[] RULES = {DateGeneration.Rule.Backward, DateGeneration.Rule.Forward,
            DateGeneration.Rule.Zero, DateGeneration.Rule.ThirdWednesday, DateGeneration.Rule.ThirdWednesdayInclusive,
            DateGeneration.Rule.Twentieth, DateGeneration.Rule.TwentiethIMM, DateGeneration.Rule.OldCDS,
            DateGeneration.Rule.CDS, DateGeneration.Rule.CDS2015};

    private final CppComparison comparison = new CppComparison();

    @Test
    public void helpers() {
        for (final CppCase c : CppCase.of("python/ts_cdshelper", comparison)) {
            // the pricing model is an enum here, so there is no unknown one
            if (!c.name().startsWith("curve_") && !c.name().endsWith("_unknown_model")) {
                new Settings().setEvaluationDate(c.date("eval_date"));
                new Settings().setIncludeTodaysCashFlows(include(c, "include_todays_cash_flows"));
                String message = null;
                try {
                    compare(c);
                } catch (final LibraryException e) {
                    message = e.getMessage();
                }
                comparison.same(c.name() + ": message", message, c.cpp().isNull("message") ? null
                        : c.cpp().get("message"));
            }
        }
        comparison.verify();
    }

    private void compare(final CppCase c) {
        final Date pricing = c.date(c.cpp().getLong("moved_to") == 0 ? "eval_date" : "moved_to");
        final Handle<YieldTermStructure> discount =
                new Handle<>(new FlatForward(pricing, 0.03, new Actual365Fixed()));
        final CdsHelper helper =
                helper(c, 0.01, new Period(c.cpp().getInt("tenor_months"), TimeUnit.Months), discount);
        try {
            compare(c, helper, pricing);
        } finally {
            // The C++ helper goes out of scope even when setTermStructure rejects the swap.
            helper.unregisterWithAll();
        }
    }

    private void compare(final CppCase c, final CdsHelper helper, final Date pricing) {
        helper.setTermStructure(new FlatHazardRate(pricing, 0.02, new Actual365Fixed()));
        if (c.cpp().getLong("moved_to") != 0) {
            new Settings().setEvaluationDate(pricing);
        }
        final CreditDefaultSwap swap = helper.swap();
        if (c.cpp().has("earliest_date")) {
            c.same("earliest_date", helper.earliestDate());
            c.same("latest_date", helper.latestDate());
            c.same("pillar_date", helper.pillarDate());
            c.same("maturity_date", helper.maturityDate());
            c.same("latest_relevant_date", helper.latestRelevantDate());
            c.same("trade_date", swap.tradeDate());
            c.same("protection_start", swap.protectionStartDate());
            c.same("protection_end", swap.protectionEndDate());
            c.same("upfront_date", swap.upfrontPayment().date());
            c.same("coupons", swap.coupons().size());
            c.tight("running_spread", swap::runningSpread);
            final JSONArray dates = new JSONArray();
            for (final CashFlow coupon : swap.coupons()) {
                dates.put(coupon.date().serialNumber());
            }
            comparison.same(c.name() + ": coupon_dates", dates.toString(),
                    c.cpp().getJSONArray("coupon_dates").toString());
        }
        final double implied = helper.impliedQuote();
        c.tight("implied_quote", () -> implied);
        c.tight("quote_error", helper::quoteError);
        comparison.same(c.name() + ": setting_after", new Settings().includeTodaysCashFlows(),
                include(c, "setting_after"));
    }

    @Test
    public void bootstrappedCurves() {
        for (final CppCase c : CppCase.of("python/ts_cdshelper", comparison)) {
            if (c.name().startsWith("curve_hazard")) {
                compareCurve(c, PiecewiseDefaultCurve.Flavor.HAZARD_RATE, BackwardFlat.class);
            } else if (c.name().startsWith("curve_survival")) {
                compareCurve(c, PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY, LogLinear.class);
            }
        }
        comparison.verify();
    }

    private <I extends Interpolator> void compareCurve(final CppCase c, final PiecewiseDefaultCurve.Flavor flavor,
            final Class<I> interpolator) {
        final Date today = c.date("eval_date");
        new Settings().setEvaluationDate(today);
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        final int[] months = {6, 12, 36, 60, 120};
        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        for (int i = 0; i < months.length; i++) {
            helpers.add(helper(c, c.cpp().getJSONArray("quotes").getDouble(i), new Period(months[i], TimeUnit.Months),
                    discount));
        }
        final PiecewiseDefaultCurve<I> curve =
                new PiecewiseDefaultCurve<>(flavor, interpolator, today, helpers, new Actual365Fixed());
        final List<Pair<Date, Double>> nodes = curve.nodes();
        final JSONArray cpp = c.cpp().getJSONArray("nodes");
        comparison.same(c.name() + ": nodes", nodes.size(), cpp.length());
        for (int i = 0; i < cpp.length(); i++) {
            comparison.same(c.name() + ": date " + i, nodes.get(i).first().serialNumber(),
                    cpp.getJSONArray(i).getLong(0));
            comparison.tight(c.name() + ": node " + i, nodes.get(i).second(), cpp.getJSONArray(i).getDouble(1));
        }
        for (int i = 0; i <= 20; i++) {
            comparison.tight(c.name() + ": survival at " + 0.5 * i, curve.survivalProbability(0.5 * i),
                    c.cpp().getJSONArray("survival").getDouble(i));
        }
    }

    private static Boolean include(final CppCase c, final String key) {
        return c.cpp().isNull(key) ? null : c.cpp().getBoolean(key);
    }

    private static CdsHelper helper(final CppCase c, final double quote, final Period tenor,
            final Handle<YieldTermStructure> discount) {
        final CreditDefaultSwap.PricingModel model = CreditDefaultSwap.PricingModel.values()[c.cpp().getInt("model")];
        final DateGeneration.Rule rule = RULES[c.cpp().getInt("rule")];
        final int settlementDays = c.cpp().getInt("settlement_days");
        final boolean settles = c.cpp().optBoolean("settles_accrual", true);
        final boolean paysAtDefault = c.cpp().optBoolean("pays_at_default_time", true);
        final boolean rebates = c.cpp().optBoolean("rebates_accrual", true);
        final Date start = c.cpp().has("start") ? c.date("start") : new Date();
        final DayCounter last = c.cpp().optBoolean("last_period_day_counter", false) ? new Actual360(true) : null;
        if (c.cpp().getString("kind").equals("spread")) {
            return new SpreadCdsHelper(quote, tenor, settlementDays, new WeekendsOnly(), Frequency.Quarterly,
                    BusinessDayConvention.Following, rule, new Actual360(), 0.4, discount, settles, paysAtDefault,
                    start, last, rebates, model);
        }
        return new UpfrontCdsHelper(quote, 0.01, tenor, settlementDays, new WeekendsOnly(), Frequency.Quarterly,
                BusinessDayConvention.Following, rule, new Actual360(), 0.4, discount,
                c.cpp().optInt("upfront_settlement_days", 3), settles, paysAtDefault, start, last, rebates, model);
    }
}
