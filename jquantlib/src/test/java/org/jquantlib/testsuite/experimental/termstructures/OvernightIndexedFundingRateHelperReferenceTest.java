/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.termstructures;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.termstructures.OvernightIndexedFundingRateHelper;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Aonia;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Australia;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Dates, cash flows, implied margins, curves and messages of {@link OvernightIndexedFundingRateHelper} against C++.
 * Reference:
 * {@code migration-harness/cpp/probes/experimental/termstructures/overnight_indexed_funding_rate_helper_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class OvernightIndexedFundingRateHelperReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/termstructures/overnight_indexed_funding_rate_helper");

    private static final Date TODAY = new Date(30, Month.September, 2025);

    private final String name;

    public OvernightIndexedFundingRateHelperReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames().stream().filter(n -> !n.equals("fixings")).toList();
    }

    @After
    public void forgetFixingsAndHelpers() {
        // a helper with a custom pillar refuses to move to the evaluation dates of the other cases
        new Settings().evaluationDate().deleteObservers();
        IndexManager.getInstance().notifier(new Sofr().name()).deleteObservers();
        IndexManager.getInstance().clearHistories();
    }

    private static Handle<YieldTermStructure> curve(final double... rates) {
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] {TODAY, TODAY.add(new Period(1, TimeUnit.Years)), TODAY.add(new Period(40, TimeUnit.Years))},
                rates, new Actual365Fixed()));
    }

    private static Period period(final JSONArray p) {
        final TimeUnit unit = switch (p.getInt(1)) {
            case 0 -> TimeUnit.Days;
            case 2 -> TimeUnit.Months;
            case 3 -> TimeUnit.Years;
            default -> throw new IllegalArgumentException(p.toString());
        };
        return new Period(p.getInt(0), unit);
    }

    private static Date date(final JSONObject in, final String key) {
        return in.isNull(key) ? new Date() : new Date(in.getLong(key));
    }

    private static OvernightIndexedFundingRateHelper build(final JSONObject in, final Period tenor,
            final double margin, final Handle<YieldTermStructure> projection) {
        final Handle<YieldTermStructure> curve =
                in.getString("index").equals("no_curve") ? new Handle<YieldTermStructure>() : projection;
        final boolean aonia = in.getBoolean("aonia");
        final OvernightIndex index = in.getString("index").equals("null") ? null
                : aonia ? new Aonia(curve) : new Sofr(curve);
        final Calendar calendar = aonia ? new Australia() : new UnitedStates(UnitedStates.Market.SETTLEMENT);
        final BusinessDayConvention convention = switch (in.getInt("convention")) {
            case 0 -> BusinessDayConvention.Following;
            case 1 -> BusinessDayConvention.ModifiedFollowing;
            case 4 -> BusinessDayConvention.Unadjusted;
            default -> throw new IllegalArgumentException(in.toString());
        };
        final DayCounter dayCounter = switch (in.getString("day_counter")) {
            case "" -> new DayCounter();
            case "Actual/360" -> new Actual360();
            default -> new Actual365Fixed();
        };
        final Handle<Quote> quote = new Handle<Quote>(new SimpleQuote(margin));
        final boolean endOfMonth = in.getBoolean("end_of_month");
        final Period paymentTenor = period(in.getJSONArray("payment_tenor"));
        final int lag = in.getInt("payment_lag");
        final boolean telescopic = in.getBoolean("telescopic");
        final DateGeneration.Rule rule = DateGeneration.Rule.values()[in.getInt("rule")];
        final Pillar.Choice pillar = List.of(Pillar.Choice.MaturityDate, Pillar.Choice.LastRelevantDate,
                Pillar.Choice.CustomDate).get(in.getInt("pillar"));
        final Date customPillar = date(in, "custom_pillar");
        if (!in.isNull("start")) {
            return new OvernightIndexedFundingRateHelper(quote, date(in, "start"), date(in, "end"), calendar,
                    convention, endOfMonth, index, paymentTenor, dayCounter, lag, telescopic, rule, pillar,
                    customPillar);
        }
        return new OvernightIndexedFundingRateHelper(quote, tenor, in.getInt("settlement_days"), calendar, convention,
                endOfMonth, index, paymentTenor, dayCounter, lag, telescopic, rule, pillar, customPillar);
    }

    private static OvernightIndexedFundingRateHelper build(final JSONObject in,
            final Handle<YieldTermStructure> projection) {
        return build(in, period(in.getJSONArray("tenor")), 0.003, projection);
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY.clone());
        final JSONArray fixings =
                ((JSONObject) REFERENCE.getCase("fixings").expectedRaw()).getJSONArray("fixings");
        final Sofr sofr = new Sofr();
        for (int i = 0; i < fixings.length(); i++) {
            sofr.addFixing(new Date(fixings.getJSONArray(i).getLong(0)), fixings.getJSONArray(i).getDouble(1));
        }
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        switch (name.substring(0, name.indexOf('/'))) {
            case "options" -> checkOptions(in, expected);
            case "moving" -> checkMovingDates(in, expected.getJSONArray("rows"));
            case "bootstrap" -> checkBootstrap(in, expected.getJSONArray("nodes"));
            case "error" -> assertEquals(expected.getString("message"), assertThrows(LibraryException.class,
                    () -> build(in, curve(0.040, 0.036, 0.042)).impliedQuote()).getMessage());
            default -> throw new IllegalArgumentException(name);
        }
    }

    private static void checkOptions(final JSONObject in, final JSONObject expected) {
        final OvernightIndexedFundingRateHelper helper = build(in, curve(0.040, 0.036, 0.042));
        helper.setTermStructure(curve(0.045, 0.043, 0.051).currentLink());
        assertEquals("dates", expected.getString("dates"), dates(helper));
        assertEquals("coupons", expected.getJSONArray("coupons").toString(), coupons(helper.swap().leg(0)));
        final JSONArray exchanges = expected.getJSONArray("exchanges");
        final Leg leg = helper.swap().leg(1);
        assertEquals("number of exchanges", exchanges.length(), leg.size());
        for (int i = 0; i < leg.size(); i++) {
            assertEquals("date", exchanges.getJSONArray(i).getLong(0), leg.get(i).date().serialNumber());
            assertEquals("amount", exchanges.getJSONArray(i).getDouble(1), leg.get(i).amount(), 0.0);
        }
        // the value and the margin are what is left of flows of 100
        assertTight("NPV", expected.getDouble("npv"), helper.swap().NPV(), 1.0e-12 * 100.0);
        assertEquals("implied quote", expected.getDouble("implied_quote"), helper.impliedQuote(), 1.0e-14);
        assertEquals("quote error", expected.getDouble("quote_error"), helper.quoteError(), 1.0e-14);
    }

    private static void checkMovingDates(final JSONObject in, final JSONArray rows) {
        RateHelper moved = null;
        for (int i = 0; i < rows.length(); i++) {
            final String row = rows.getString(i);
            final Date today = new Date(Long.parseLong(row.substring(0, row.indexOf(' '))));
            new Settings().setEvaluationDate(today);
            final Handle<YieldTermStructure> flat =
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.04, new Actual365Fixed()));
            assertEquals("made on " + today, row, today.serialNumber() + " " + dates(build(in, flat)));
            new Settings().evaluationDate().deleteObservers();
            if (moved == null) {
                moved = build(in, flat);
            } else {
                moved.update();
            }
            assertEquals("moved to " + today, row, today.serialNumber() + " " + dates(moved));
            new Settings().evaluationDate().deleteObservers();
        }
    }

    private static void checkBootstrap(final JSONObject in, final JSONArray nodes) {
        final JSONArray quotes = in.getJSONArray("quotes");
        final RateHelper[] helpers = new RateHelper[quotes.length()];
        for (int i = 0; i < helpers.length; i++) {
            final JSONObject q = quotes.getJSONObject(i);
            helpers[i] = build(in, period(q.getJSONArray("tenor")), q.getDouble("margin"), curve(0.040, 0.036, 0.042));
        }
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve = new PiecewiseYieldCurve<>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, TODAY, helpers, new Actual365Fixed());
        final Date[] dates = curve.dates();
        final double[] discounts = curve.data();
        assertEquals("number of nodes", nodes.length(), dates.length);
        for (int i = 0; i < dates.length; i++) {
            assertEquals("node " + i, nodes.getJSONArray(i).getLong(0), dates[i].serialNumber());
            final double discount = nodes.getJSONArray(i).getDouble(1);
            assertEquals("discount at " + dates[i], discount, discounts[i], 1.0e-12 * discount);
        }
    }

    private static String dates(final RateHelper helper) {
        return helper.earliestDate().serialNumber() + " " + helper.maturityDate().serialNumber() + " "
                + helper.latestRelevantDate().serialNumber() + " " + helper.pillarDate().serialNumber() + " "
                + helper.latestDate().serialNumber();
    }

    private static String coupons(final Leg leg) {
        return new JSONArray(leg.stream().map(Coupon.class::cast).map(c -> c.accrualStartDate().serialNumber() + " "
                + c.accrualEndDate().serialNumber() + " " + c.date().serialNumber()).toList()).toString();
    }
}
