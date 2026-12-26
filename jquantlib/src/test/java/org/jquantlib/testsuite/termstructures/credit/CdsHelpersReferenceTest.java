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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.CdsHelper;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.credit.UpfrontCdsHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The CDS helpers against C++: their dates by date-generation rule, the quotes they imply, also after the evaluation
 * date moves, and curves bootstrapped on them. Reference:
 * {@code migration-harness/cpp/probes/termstructures/credit/cds_helpers_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CdsHelpersReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/credit/cds_helpers");

    private final String name;
    private final List<CdsHelper> fixtureHelpers = new ArrayList<>();
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final Boolean savedIncludeTodaysCashFlows = new Settings().includeTodaysCashFlows();

    public CdsHelpersReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @After
    public void tearDown() {
        new Settings().setIncludeTodaysCashFlows(savedIncludeTodaysCashFlows);
        fixtureHelpers.forEach(CdsHelper::unregisterWithAll);
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private CdsHelper helper(final JSONObject t, final Period tenor, final double quote, final double running,
            final Handle<YieldTermStructure> discount) {
        final CdsHelper helper = makeHelper(t, tenor, quote, running, discount);
        fixtureHelpers.add(helper);
        return helper;
    }

    private static CdsHelper makeHelper(final JSONObject t, final Period tenor, final double quote, final double running,
            final Handle<YieldTermStructure> discount) {
        final Handle<Quote> handle = new Handle<>(new SimpleQuote(quote));
        final Calendar calendar = t.getBoolean("target") ? new Target() : new WeekendsOnly();
        final Frequency frequency = Frequency.valueOf(t.getInt("coupons_per_year"));
        final BusinessDayConvention convention = BusinessDayConvention.valueOf(t.getString("convention"));
        final DateGeneration.Rule rule = DateGeneration.Rule.valueOf(t.getString("rule"));
        final DayCounter lastPeriod = t.getBoolean("last_day_included") ? new Actual360(true) : null;
        final Date start = t.isNull("start") ? null : new Date(t.getLong("start"));
        final Date trade = t.isNull("trade") ? null : new Date(t.getLong("trade"));
        final CreditDefaultSwap.PricingModel model =
                t.getBoolean("isda") ? CreditDefaultSwap.PricingModel.ISDA : CreditDefaultSwap.PricingModel.Midpoint;
        if (t.getBoolean("upfront")) {
            return new UpfrontCdsHelper(handle, running, tenor, t.getInt("settlement_days"), calendar, frequency,
                    convention, rule, new Actual360(), 0.4, discount, t.getInt("upfront_settlement_days"),
                    t.getBoolean("settles_accrual"), t.getBoolean("pays_at_default_time"), start, lastPeriod,
                    t.getBoolean("rebates_accrual"), model, trade);
        }
        return new SpreadCdsHelper(handle, tenor, t.getInt("settlement_days"), calendar, frequency, convention, rule,
                new Actual360(), 0.4, discount, t.getBoolean("settles_accrual"),
                t.getBoolean("pays_at_default_time"), start, lastPeriod, t.getBoolean("rebates_accrual"), model,
                trade);
    }

    private static Period tenor(final JSONObject t) {
        return new Period(t.getInt("tenor_length"), t.getBoolean("tenor_in_months") ? TimeUnit.Months : TimeUnit.Years);
    }

    private static void check(final String message, final double expected, final double actual) {
        assertEquals(message, expected, actual, Math.max(1.0e-14, 1.0e-12 * Math.abs(expected)));
    }

    private static void check(final String message, final long expected, final Date actual) {
        assertEquals(message, new Date(expected), actual);
    }

    @Test
    public void matchesCpp() {
        final ReferenceReader.Case reference = REFERENCE.getCase(name);
        if (name.startsWith("refused/")) {
            checkRefusal(reference.inputs(), (JSONObject) reference.expectedRaw());
            return;
        }
        final JSONArray expected = (JSONArray) reference.expectedRaw();
        if (name.startsWith("dates/")) {
            checkDates(reference.inputs(), expected);
        } else if (name.startsWith("quotes/")) {
            checkQuotes(reference.inputs(), expected);
        } else {
            checkCurves(reference.inputs(), expected);
        }
    }

    /** The swap would be settled before the protection starts. */
    private void checkRefusal(final JSONObject in, final JSONObject expected) {
        new Settings().setEvaluationDate(new Date(in.getLong("today")));
        final JSONObject terms = in.getJSONObject("terms");
        final CdsHelper helper = helper(terms, tenor(terms), 0.01, 0.01,
                new Handle<>(new FlatForward(0, new NullCalendar(), 0.03, new Actual365Fixed())));
        final FlatHazardRate hazard = new FlatHazardRate(0, new NullCalendar(), 0.025, new Actual365Fixed());
        assertEquals(expected.getString("message"),
                assertThrows(LibraryException.class, () -> helper.setTermStructure(hazard)).getMessage());
    }

    private void checkDates(final JSONObject in, final JSONArray expected) {
        final JSONObject terms = in.getJSONObject("terms");
        final JSONArray days = in.getJSONArray("days");
        final Handle<YieldTermStructure> discount = new Handle<>();
        for (int i = 0; i < days.length(); ++i) {
            final Date today = new Date(days.getLong(i));
            new Settings().setEvaluationDate(today);
            if (expected.isNull(i)) {
                assertThrows("no exception on " + today, LibraryException.class,
                        () -> helper(terms, tenor(terms), 0.01, 0.01, discount));
            } else {
                // addDates in cds_helpers_probe.cpp constructs a fresh helper for each day.
                final CdsHelper helper = makeHelper(terms, tenor(terms), 0.01, 0.01, discount);
                try {
                    check("earliest date on " + today, expected.getJSONArray(i).getLong(0), helper.earliestDate());
                    check("latest date on " + today, expected.getJSONArray(i).getLong(1), helper.latestDate());
                } finally {
                    helper.unregisterWithAll();
                }
            }
        }
    }

    private void checkQuotes(final JSONObject in, final JSONArray expected) {
        final JSONObject terms = in.getJSONObject("terms");
        final Boolean include =
                in.isNull("include_todays_cash_flows") ? null : in.getBoolean("include_todays_cash_flows");
        new Settings().setEvaluationDate(new Date(in.getLong("today")));
        new Settings().setIncludeTodaysCashFlows(include);

        final YieldTermStructure yields = in.isNull("discount_start")
                ? new FlatForward(0, new NullCalendar(), 0.03, new Actual365Fixed())
                : new FlatForward(new Date(in.getLong("discount_start")), 0.03, new Actual365Fixed());
        final FlatHazardRate hazard = new FlatHazardRate(0, new NullCalendar(), 0.025, new Actual365Fixed());
        final CdsHelper helper = helper(terms, tenor(terms), in.getDouble("quote"), in.getDouble("running"),
                new Handle<>(yields));
        helper.setTermStructure(hazard);

        for (int i = 0; i < expected.length(); ++i) {
            final Date today = new Date(in.getLong(i == 0 ? "today" : "next"));
            new Settings().setEvaluationDate(today);
            final JSONObject step = expected.getJSONObject(i);
            final String on = " on " + today;
            check("earliest date" + on, step.getLong("earliest"), helper.earliestDate());
            check("maturity date" + on, step.getLong("maturity"), helper.maturityDate());
            check("latest relevant date" + on, step.getLong("latest_relevant"), helper.latestRelevantDate());
            check("pillar date" + on, step.getLong("pillar"), helper.pillarDate());
            check("latest date" + on, step.getLong("latest"), helper.latestDate());
            if (step.has("error")) {
                assertThrows(step.getString("error") + on, LibraryException.class, helper::impliedQuote);
            } else {
                check("implied quote" + on, step.getDouble("implied"), helper.impliedQuote());
                check("quote error" + on, step.getDouble("quote_error"), helper.quoteError());
            }
            assertEquals("includeTodaysCashFlows" + on, include, new Settings().includeTodaysCashFlows());

            final CreditDefaultSwap swap = helper.swap();
            check("protection start" + on, step.getLong("protection_start"), swap.protectionStartDate());
            check("protection end" + on, step.getLong("protection_end"), swap.protectionEndDate());
            check("trade date" + on, step.getLong("trade_date"), swap.tradeDate());
            check("upfront date" + on, step.getLong("upfront_date"), swap.upfrontPayment().date());
            final Leg coupons = swap.coupons();
            assertEquals("coupons" + on, step.getInt("coupons"), coupons.size());
            check("first payment" + on, step.getLong("first_payment"), coupons.first().date());
            check("last payment" + on, step.getLong("last_payment"), coupons.last().date());
            double total = 0.0;
            for (final CashFlow c : coupons) {
                total += c.amount();
            }
            check("total coupons" + on, step.getDouble("total_coupons"), total);
        }
    }

    private void checkCurves(final JSONObject in, final JSONArray expected) {
        if (name.endsWith("/hazard_rate")) {
            checkCurves(in, expected, PiecewiseDefaultCurve.Flavor.HAZARD_RATE, BackwardFlat.class);
        } else {
            checkCurves(in, expected, PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY, LogLinear.class);
        }
    }

    private <I extends Interpolator> void checkCurves(final JSONObject in, final JSONArray expected,
            final PiecewiseDefaultCurve.Flavor flavor, final Class<I> interpolator) {
        new Settings().setEvaluationDate(new Date(in.getLong("today")));
        final Handle<YieldTermStructure> discount =
                new Handle<>(new FlatForward(0, new NullCalendar(), 0.03, new Actual365Fixed()));
        final JSONArray years = in.getJSONArray("years");
        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        for (int i = 0; i < years.length(); ++i) {
            helpers.add(helper(in.getJSONObject("terms"), new Period(years.getInt(i), TimeUnit.Years),
                    in.getJSONArray("quotes").getDouble(i), in.getDouble("running"), discount));
        }
        for (int step = 0; step < expected.length(); ++step) {
            final Date today = new Date(in.getLong(step == 0 ? "today" : "next"));
            new Settings().setEvaluationDate(today);
            final PiecewiseDefaultCurve<I> curve =
                    new PiecewiseDefaultCurve<>(flavor, interpolator, today, helpers, new Actual365Fixed());
            final JSONObject e = expected.getJSONObject(step);
            final Date[] dates = curve.dates();
            assertEquals("dates on " + today, e.getJSONArray("dates").length(), dates.length);
            for (int i = 0; i < dates.length; ++i) {
                final String at = "[" + i + "] on " + today;
                check("date" + at, e.getJSONArray("dates").getLong(i), dates[i]);
                check("data" + at, e.getJSONArray("data").getDouble(i), curve.data()[i]);
                check("survival probability" + at, e.getJSONArray("survival").getDouble(i),
                        curve.survivalProbability(dates[i]));
            }
        }
    }
}
