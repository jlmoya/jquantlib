/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** {@link OISRateHelper} with each argument off its default: dates, payments, implied quotes, pillars and curves. */
public class OISRateHelperReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/ts_oishelper");

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Date today = new Date(23, Month.November, 2021);
    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void storeFixings() {
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        final OvernightIndex index = new Sofr();
        for (final Object item : (JSONArray) REFERENCE.getCase("fixings").expectedRaw()) {
            final JSONArray fixing = (JSONArray) item;
            index.addFixing(new Date(fixing.getLong(0)), fixing.getDouble(1));
        }
    }

    @After
    public void restore() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void datesAndImpliedQuotesMatchCpp() {
        for (final String group : new String[] { "helpers", "pillars" }) {
            final JSONObject cases = (JSONObject) REFERENCE.getCase(group).expectedRaw();
            for (final String name : cases.keySet()) {
                final JSONObject cpp = cases.getJSONObject(name);
                final JSONObject in = cpp.getJSONObject("inputs");
                if (cpp.has("error")) {
                    check.error(name, cpp.get("error"), () -> helper(in).impliedQuote());
                    continue;
                }
                final YieldTermStructure forward = flat(0.02).currentLink();
                final OISRateHelper helper = helper(in);
                try {
                    helper.setTermStructure(forward);
                    dates(name, cpp, helper);
                    check.dates(name + " fixed payments", cpp.get("fixed_payments"),
                            () -> payments(helper.swap().fixedLeg()));
                    check.dates(name + " overnight payments", cpp.get("overnight_payments"),
                            () -> payments(helper.swap().overnightLeg()));
                    check.value(name + " implied quote", cpp.get("implied"), helper::impliedQuote);
                } finally {
                    // As in ts_oishelper.cpp's emit(), release the helper before a date or fixing change
                    // can move the swap past its custom pillar (v1.44.1 observable.hpp:232-235).
                    helper.unregisterWithAll();
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void followsItsSpreadAndTheEvaluationDateLikeCpp() {
        final JSONArray quotes = (JSONArray) REFERENCE.getCase("quotes").expectedRaw();
        final SimpleQuote spread = new SimpleQuote(0.0);
        final OISRateHelper helper = new OISRateHelper(2, new Period(2, TimeUnit.Years), quote(0.02), new Sofr(),
                new Handle<YieldTermStructure>(), false, 0, BusinessDayConvention.Following, Frequency.Annual,
                new Calendar(), new Period(0, TimeUnit.Days), new Handle<Quote>(spread),
                Pillar.Choice.LastRelevantDate, new Date(), RateAveraging.Type.Compound);
        final YieldTermStructure forward = flat(0.02).currentLink();
        helper.setTermStructure(forward);
        check.value("without spread", quotes.get(0), helper::impliedQuote);
        spread.setValue(0.0025);
        check.value("with spread", quotes.get(1), helper::impliedQuote);

        final JSONObject moved = (JSONObject) REFERENCE.getCase("moved").expectedRaw();
        final OISRateHelper relative = new OISRateHelper(2, new Period(2, TimeUnit.Years), quote(0.02), new Sofr());
        final OISRateHelper dated = new OISRateHelper(new Date(26, Month.November, 2021),
                new Date(26, Month.November, 2023), quote(0.02), new Sofr());
        new Settings().setEvaluationDate(new Date(moved.getLong("today")));
        dates("relative", moved.getJSONObject("relative"), relative);
        dates("dated", moved.getJSONObject("dated"), dated);
        check.assertNoDifference();
    }

    @Test
    public void bootstrapsTheCurvesOfCpp() {
        final JSONObject cases = (JSONObject) REFERENCE.getCase("bootstrap").expectedRaw();
        for (final String name : cases.keySet()) {
            final JSONObject cpp = cases.getJSONObject(name);
            final JSONArray quotes = cpp.getJSONArray("quotes");
            final RateHelper[] helpers = new RateHelper[quotes.length()];
            for (int i = 0; i < helpers.length; i++) {
                final JSONArray quote = quotes.getJSONArray(i);
                final JSONObject in = new JSONObject(cpp.getJSONObject("inputs").toString());
                helpers[i] = helper(in.put("tenor", quote.get(0)).put("end", quote.get(1)).put("rate", quote.get(2)));
            }
            final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve = new PiecewiseYieldCurve<>(
                    Discount.class, LogLinear.class, IterativeBootstrap.class, today, helpers, new Actual360());
            final JSONArray nodes = cpp.getJSONArray("nodes");
            check.same(name + " nodes", nodes.length(), () -> curve.data().length);
            for (int i = 0; i < nodes.length(); i++) {
                final int n = i;
                check.date(name + " node " + i, nodes.getJSONArray(i).get(0), () -> curve.dates()[n]);
                check.value(name + " discount " + i, nodes.getJSONArray(i).get(1), () -> curve.data()[n]);
            }
        }
        check.assertNoDifference();
    }

    private void dates(final String name, final JSONObject cpp, final OISRateHelper helper) {
        check.dates(name + " dates", cpp.get("dates"), () -> List.of(helper.earliestDate(), helper.maturityDate(),
                helper.latestRelevantDate(), helper.latestDate(), helper.pillarDate()));
    }

    private OISRateHelper helper(final JSONObject in) {
        final OvernightIndex index = in.getString("index").equals("Sonia") ? new Sonia() : new Sofr();
        final Handle<Quote> rate = quote(in.getDouble("rate"));
        final Handle<YieldTermStructure> discount =
                in.getBoolean("discount") ? flat(0.035) : new Handle<YieldTermStructure>();
        final BusinessDayConvention paymentConvention = BusinessDayConvention.values()[in.getInt("payment_convention")];
        final Frequency frequency = Frequency.valueOf(in.getInt("frequency"));
        final Pillar.Choice pillar = Pillar.Choice.values()[in.getInt("pillar")];
        final RateAveraging.Type averaging =
                in.getBoolean("simple") ? RateAveraging.Type.Simple : RateAveraging.Type.Compound;
        final Boolean endOfMonth = in.isNull("end_of_month") ? null : in.getBoolean("end_of_month");
        final Frequency fixedFrequency =
                in.isNull("fixed_frequency") ? null : Frequency.valueOf(in.getInt("fixed_frequency"));
        final DateGeneration.Rule rule = DateGeneration.Rule.values()[in.getInt("rule")];
        final BusinessDayConvention convention = BusinessDayConvention.values()[in.getInt("convention")];
        final DayCounter bond = new Thirty360(Thirty360.Convention.BondBasis);
        final DayCounter fixedDayCount = bond.name().equals(in.opt("fixed_day_count")) ? bond : new DayCounter();
        if (!in.isNull("start")) {
            return new OISRateHelper(date(in, "start"), date(in, "end"), rate, index, discount,
                    in.getBoolean("telescopic"), in.getInt("lag"), paymentConvention, frequency,
                    calendar(in, "payment_calendar"), quote(in.getDouble("spread")), pillar,
                    date(in, "custom_pillar"), averaging, endOfMonth, fixedFrequency, calendar(in, "fixed_calendar"),
                    natural(in, "lookback"), in.getInt("lockout"), in.getBoolean("shift"), pricer(in), rule,
                    calendar(in, "overnight_calendar"), convention, fixedDayCount);
        }
        return new OISRateHelper(natural(in, "settlement_days"), period(in, "tenor"), rate, index, discount,
                in.getBoolean("telescopic"), in.getInt("lag"), paymentConvention, frequency,
                calendar(in, "payment_calendar"), period(in, "forward_start"), quote(in.getDouble("spread")), pillar,
                date(in, "custom_pillar"), averaging, endOfMonth, fixedFrequency, calendar(in, "fixed_calendar"),
                natural(in, "lookback"), in.getInt("lockout"), in.getBoolean("shift"), pricer(in), rule,
                calendar(in, "overnight_calendar"), convention, fixedDayCount);
    }

    private static FloatingRateCouponPricer pricer(final JSONObject in) {
        return switch (in.optString("pricer", "")) {
            case "takada" -> new ArithmeticAveragedOvernightIndexedCouponPricer(0.02, 0.15, true);
            case "convexity" -> new ArithmeticAveragedOvernightIndexedCouponPricer(0.02, 0.15, false);
            case "compounding" -> new CompoundingOvernightIndexedCouponPricer();
            case "ibor" -> new BlackIborCouponPricer();
            default -> null;
        };
    }

    private static int natural(final JSONObject in, final String key) {
        return in.isNull(key) ? Constants.NULL_NATURAL : in.getInt(key);
    }

    private static Date date(final JSONObject in, final String key) {
        return in.isNull(key) ? new Date() : new Date(in.getLong(key));
    }

    private static Period period(final JSONObject in, final String key) {
        return new Period(in.getJSONArray(key).getInt(0), TimeUnit.values()[in.getJSONArray(key).getInt(1)]);
    }

    private static Calendar calendar(final JSONObject in, final String key) {
        final String name = in.isNull(key) ? "" : in.getString(key);
        return name.isEmpty() ? new Calendar() : Arrays.asList(new Target(), new UnitedKingdom()).stream()
                .filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    private Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(
                new FlatForward(today, rate, new Actual360(), Compounding.Continuous, Frequency.Annual));
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static List<Date> payments(final Leg leg) {
        return leg.stream().map(flow -> flow.date()).toList();
    }
}
