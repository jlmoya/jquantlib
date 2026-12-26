/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.inflation;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IndexedCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.ZeroCouponInflationSwap;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.inflation.MultiplicativePriceSeasonality;
import org.jquantlib.termstructures.inflation.PiecewiseYoYInflationCurve;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.inflation.Seasonality;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link ZeroCouponInflationSwapHelper} and the piecewise inflation curves. The curves with a low accuracy show where
 * the bootstrap starts from after a change of a quote: it is the last solution.
 */
public class InflationSwapHelpersReferenceTest {

    private final YoYHelperFixture yoyHelpers = new YoYHelperFixture();

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/inflation/swap_helpers");
    private static final DayCounter DC = new Thirty360(Thirty360.Convention.BondBasis);
    private static final Calendar UK = new UnitedKingdom();
    private static final BusinessDayConvention BDC = BusinessDayConvention.ModifiedFollowing;
    private static final CPI.InterpolationType FLAT = CPI.InterpolationType.Flat;
    private static final CPI.InterpolationType LINEAR = CPI.InterpolationType.Linear;
    private static final Pillar.Choice LAST = Pillar.Choice.LastRelevantDate;

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Date today = new Date(13, Month.August, 2007);
    private final Date base = new Date(1, Month.July, 2007);
    private final Date y5 = new Date(13, Month.August, 2012);
    private final Date late = new Date(25, Month.August, 2012);
    private final Period lag = new Period(3, TimeUnit.Months);
    private final Date[] readDates = dates("read_dates");
    private final ReferenceCheck check = new ReferenceCheck();
    private ZeroInflationIndex rpi;
    private Handle<YieldTermStructure> nominal;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        rpi = new UKRPI();
        final double[] levels = numbers("fixings");
        for (int i = 0; i < levels.length; i++) {
            rpi.addFixing(new Date(1, Month.January, 2005).add(new Period(i, TimeUnit.Months)), levels[i]);
        }
        nominal = new Handle<YieldTermStructure>(new FlatForward(today, 0.05, new Actual365Fixed()));
    }

    @After
    public void restore() {
        yoyHelpers.close();
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void zeroCouponHelpersMatchCpp() {
        final JSONObject cpp = object("helpers");
        final Date none = new Date();
        helper(cpp, "flat", zero(y5, FLAT, none, LAST, none, lag));
        helper(cpp, "flat_saturday", zero(new Date(13, Month.August, 2016), FLAT, none, LAST, none, lag));
        helper(cpp, "as_index", zero(y5, CPI.InterpolationType.AsIndex, none, LAST, none, lag));
        helper(cpp, "linear", zero(y5, LINEAR, none, LAST, none, lag));
        helper(cpp, "linear_late", zero(late, LINEAR, none, LAST, none, lag));
        helper(cpp, "linear_late_start_early", zero(late, LINEAR, today, LAST, none, lag));
        helper(cpp, "linear_early_start_late",
                zero(y5, LINEAR, new Date(25, Month.August, 2007), LAST, none, lag));
        helper(cpp, "flat_start_past", zero(new Date(1, Month.September, 2009), FLAT,
                new Date(1, Month.September, 2006), LAST, none, lag));
        helper(cpp, "flat_start_future", zero(new Date(13, Month.November, 2012), FLAT,
                new Date(13, Month.November, 2007), LAST, none, lag));
        helper(cpp, "linear_maturity_pillar", zero(y5, LINEAR, none, Pillar.Choice.MaturityDate, none, lag));
        helper(cpp, "linear_custom_pillar",
                zero(y5, LINEAR, none, Pillar.Choice.CustomDate, new Date(20, Month.May, 2012), lag));
        helper(cpp, "flat_custom_pillar",
                zero(y5, FLAT, none, Pillar.Choice.CustomDate, new Date(20, Month.May, 2002), lag));
        helper(cpp, "linear_shortest_lag", zero(y5, LINEAR, none, LAST, none, new Period(2, TimeUnit.Months)));
        helper(cpp, "flat_shortest_lag", zero(y5, FLAT, none, LAST, none, new Period(1, TimeUnit.Months)));

        final YearOnYearInflationSwapHelper yoy = yoyHelpers.track(new YearOnYearInflationSwapHelper(quote(0.03),
                new Period(2, TimeUnit.Months), late, UK, BDC, DC, new InterpolatedRatio(rpi),
                CPI.InterpolationType.AsIndex, nominal));
        yoy.setTermStructure(yoyCurve());
        dates("yoy, interpolated index", object("yoy_interpolated_index"), yoy);
        check.assertNoDifference();
    }

    private static final class InterpolatedRatio extends YoYInflationIndex {
        private InterpolatedRatio(final ZeroInflationIndex underlying) {
            super(underlying);
            interpolated = true;
        }
    }

    @Test
    public void onlyAHelperWithoutStartDateFollowsTheEvaluationDate() {
        final JSONObject cpp = object("moved");
        final ZeroCouponInflationSwapHelper relative = zero(y5, FLAT, new Date(), LAST, new Date(), lag);
        final ZeroCouponInflationSwapHelper fixed = zero(y5, FLAT, today, LAST, new Date(), lag);
        final ZeroInflationTermStructure curve = zeroCurve();
        relative.setTermStructure(curve);
        fixed.setTermStructure(curve);
        new Settings().setEvaluationDate(new Date(cpp.getLong("today")));
        values("relative", cpp.getJSONObject("relative"), relative);
        values("fixed", cpp.getJSONObject("fixed"), fixed);
        check.assertNoDifference();
    }

    /** C++ v1.44.1 has none anymore: the only handle that a constructor takes is the quote. */
    @Test
    public void zeroCouponHelperTakesNoNominalCurve() {
        for (final Constructor<?> constructor : ZeroCouponInflationSwapHelper.class.getDeclaredConstructors()) {
            assertEquals(constructor.toGenericString(), 1,
                    Arrays.stream(constructor.getParameterTypes()).filter(Handle.class::equals).count());
        }
    }

    @Test
    public void refusesWhatCppRefuses() {
        final Date none = new Date();
        final Pillar.Choice custom = Pillar.Choice.CustomDate;
        final JSONObject cpp = object("errors");
        check.error("too early", cpp.get("custom_pillar_too_early"),
                () -> zero(y5, LINEAR, none, custom, new Date(30, Month.April, 2012), lag));
        check.error("too late", cpp.get("custom_pillar_too_late"),
                () -> zero(y5, LINEAR, none, custom, new Date(2, Month.June, 2012), lag));
        check.error("linear lag", cpp.get("linear_lag_too_short"),
                () -> zero(y5, LINEAR, none, LAST, none, new Period(1, TimeUnit.Months)));
        check.error("flat lag", cpp.get("flat_lag_too_short"),
                () -> zero(y5, FLAT, none, LAST, none, new Period(2, TimeUnit.Weeks)));
        check.error("no curve", cpp.get("no_curve"),
                () -> zero(y5, FLAT, none, LAST, none, lag).impliedQuote());
        check.error("null curve", cpp.get("null_curve"),
                () -> zero(y5, FLAT, none, LAST, none, lag).setTermStructure(null));

        final JSONObject refused = object("refused");
        final ZeroCouponInflationSwapHelper y1 = zero(new Date(13, Month.August, 2008), FLAT, none, LAST, none, lag);
        refused("no_helpers", refused, List.of());
        refused("same_pillar", refused,
                List.of(zero(y5, FLAT, none, LAST, none, lag), zero(late, FLAT, none, LAST, none, lag)));
        refused("same_latest_date", refused, List.of(zero(y5, LINEAR, none, LAST, none, lag),
                zero(late, LINEAR, none, custom, new Date(20, Month.May, 2012), lag)));
        refused("invalid_quote", refused, List.of(y1, new ZeroCouponInflationSwapHelper(
                new Handle<Quote>(new SimpleQuote()), lag, y5, UK, BDC, DC, rpi, LINEAR)));
        refused("not_bracketed", refused, List.of(y1,
                new ZeroCouponInflationSwapHelper(quote(5.0), lag, y5, UK, BDC, DC, rpi, LINEAR)));
        check.assertNoDifference();
    }

    @Test
    public void zeroCurvesMatchCppWhenQuotesMove() {
        final JSONObject cpp = object("zero_curves");
        final Pillar.Choice maturity = Pillar.Choice.MaturityDate;
        final Seasonality seasonality = seasonality();
        playZero(cpp, "flat", Linear.class, FLAT, LAST, null, 1e-14);
        playZero(cpp, "linear", Linear.class, LINEAR, LAST, null, 1e-14);
        playZero(cpp, "linear_maturity", Linear.class, LINEAR, maturity, null, 1e-14);
        playZero(cpp, "flat_coarse", Linear.class, FLAT, LAST, null, 1e-3);
        playZero(cpp, "linear_coarse", Linear.class, LINEAR, LAST, null, 1e-3);
        playZero(cpp, "cubic", Cubic.class, FLAT, LAST, null, 1e-14);
        playZero(cpp, "cubic_coarse", Cubic.class, LINEAR, LAST, null, 1e-3);
        playZero(cpp, "seasonal", Linear.class, FLAT, LAST, seasonality, 1e-14);
        check.assertNoDifference();
    }

    @Test
    public void yoyCurvesMatchCppWhenQuotesMove() {
        final JSONObject cpp = object("yoy_curves");
        playYoY(cpp, "flat", Linear.class, FLAT, null, 1e-12);
        playYoY(cpp, "linear", Linear.class, LINEAR, null, 1e-12);
        playYoY(cpp, "flat_coarse", Linear.class, FLAT, null, 1e-3);
        playYoY(cpp, "linear_coarse", Linear.class, LINEAR, null, 1e-3);
        playYoY(cpp, "cubic", Cubic.class, FLAT, null, 1e-12);
        playYoY(cpp, "seasonal", Linear.class, FLAT, seasonality(), 1e-12);
        check.assertNoDifference();
    }

    @Test
    public void baseDateFunctionIsAskedAtEveryCalculation() {
        final JSONObject cpp = object("base_date_function");
        final List<SimpleQuote> quotes = new ArrayList<>();
        final Date[] first = { base };
        final PiecewiseZeroInflationCurve<Linear> curve = new PiecewiseZeroInflationCurve<>(Linear.class, today,
                () -> first[0], Frequency.Monthly, DC, zeroHelpers(quotes, FLAT, LAST));
        zeroState("first", cpp.getJSONObject("first"), curve);
        first[0] = new Date(1, Month.June, 2007);
        zeroState("not recalculated", cpp.getJSONObject("not_recalculated"), curve);
        quotes.get(4).setValue(0.0325);
        zeroState("recalculated", cpp.getJSONObject("recalculated"), curve);
        check.assertNoDifference();
    }

    @Test
    public void expiredHelpersAreSkipped() {
        final JSONObject cpp = object("expired");
        final Date start = new Date(1, Month.September, 2006);
        final List<ZeroCouponInflationSwapHelper> expired = List.of(
                new ZeroCouponInflationSwapHelper(quote(0.04), lag, start, new Date(1, Month.October, 2007), UK, BDC,
                        DC, rpi, FLAT),
                new ZeroCouponInflationSwapHelper(quote(0.05), lag, start, new Date(1, Month.September, 2007), UK,
                        BDC, DC, rpi, FLAT));
        final List<ZeroCouponInflationSwapHelper> helpers = zeroHelpers(new ArrayList<>(), FLAT, LAST);
        helpers.addAll(expired);
        zeroState("some", cpp, new PiecewiseZeroInflationCurve<>(Linear.class, today, base, Frequency.Monthly, DC,
                helpers));
        check.error("all", cpp.get("all_expired"), () -> new PiecewiseZeroInflationCurve<>(Linear.class, today, base,
                Frequency.Monthly, DC, expired).dates());
        check.assertNoDifference();
    }

    private void helper(final JSONObject cpp, final String name, final ZeroCouponInflationSwapHelper helper) {
        helper.setTermStructure(zeroCurve());
        values(name, cpp.getJSONObject(name), helper);
    }

    private void values(final String name, final JSONObject cpp, final ZeroCouponInflationSwapHelper helper) {
        dates(name, cpp, helper);
        final ZeroCouponInflationSwap swap = helper.swap();
        final IndexedCashFlow flow = (IndexedCashFlow) swap.inflationLeg().get(0);
        check.date(name + " start date", cpp.get("start_date"), swap::startDate);
        check.date(name + " swap maturity", cpp.get("swap_maturity"), swap::maturityDate);
        check.date(name + " fixed payment", cpp.get("fixed_payment"), () -> swap.fixedLeg().get(0).date());
        check.date(name + " inflation payment", cpp.get("inflation_payment"), flow::date);
        check.date(name + " base date", cpp.get("base_date"), flow::baseDate);
        check.date(name + " fixing date", cpp.get("fixing_date"), flow::fixingDate);
        check.value(name + " fixed npv", cpp.get("fixed_npv"), swap::fixedLegNPV);
        check.value(name + " inflation npv", cpp.get("inflation_npv"), swap::inflationLegNPV);
    }

    private void dates(final String name, final JSONObject cpp, final BootstrapHelper<?> helper) {
        check.date(name + " earliest date", cpp.get("earliest_date"), helper::earliestDate);
        check.date(name + " latest date", cpp.get("latest_date"), helper::latestDate);
        check.date(name + " latest relevant date", cpp.get("latest_relevant_date"), helper::latestRelevantDate);
        check.date(name + " maturity date", cpp.get("maturity_date"), helper::maturityDate);
        check.date(name + " pillar date", cpp.get("pillar_date"), helper::pillarDate);
        check.value(name + " implied quote", cpp.get("implied_quote"), helper::impliedQuote);
    }

    private void refused(final String name, final JSONObject cpp, final List<ZeroCouponInflationSwapHelper> helpers) {
        failure(name, cpp.getString(name), () -> new PiecewiseZeroInflationCurve<>(Linear.class, today, base,
                Frequency.Monthly, DC, helpers).data());
    }

    private void failure(final String what, final String cpp, final Runnable refused) {
        check.error(what, cpp, refused);
    }

    private <I extends Interpolator> void playZero(final JSONObject cpp, final String name, final Class<I> with,
            final CPI.InterpolationType interpolation, final Pillar.Choice pillar, final Seasonality seasonality,
            final double accuracy) {
        final List<SimpleQuote> quotes = new ArrayList<>();
        final List<ZeroCouponInflationSwapHelper> helpers = zeroHelpers(quotes, interpolation, pillar);
        final PiecewiseZeroInflationCurve<I> curve = new PiecewiseZeroInflationCurve<>(with, today, base,
                Frequency.Monthly, DC, helpers, seasonality, accuracy);
        play("zero " + name, cpp.getJSONObject(name), quotes, helpers, curve::data,
                (what, expected) -> zeroState(what, expected, curve));
    }

    private <I extends Interpolator> void playYoY(final JSONObject cpp, final String name, final Class<I> with,
            final CPI.InterpolationType interpolation, final Seasonality seasonality, final double accuracy) {
        final List<SimpleQuote> quotes = new ArrayList<>();
        final List<YearOnYearInflationSwapHelper> helpers = new ArrayList<>();
        final YoYInflationIndex index = new YoYInflationIndex(rpi);
        final double[] rates = numbers("quote_rates");
        final Date[] maturities = dates("quote_dates");
        for (int i = 0; i < rates.length; i++) {
            quotes.add(new SimpleQuote(rates[i]));
            helpers.add(yoyHelpers.track(new YearOnYearInflationSwapHelper(new Handle<Quote>(quotes.get(i)),
                    new Period(2, TimeUnit.Months), maturities[i], UK, BDC, DC, index, interpolation, nominal)));
        }
        final PiecewiseYoYInflationCurve<I> curve = new PiecewiseYoYInflationCurve<>(with, today, base, rates[0],
                Frequency.Monthly, DC, helpers, seasonality, accuracy);
        play("yoy " + name, cpp.getJSONObject(name), quotes, helpers, curve::data,
                (what, expected) -> state(what, expected, curve.baseDate(), curve.dates(), curve.times(),
                        curve.data(), curve.maxDate(), d -> curve.yoyRate(d, false)));
    }

    private interface Look {
        void at(String what, JSONObject cpp);
    }

    /** The moves of the quotes that the probe makes. */
    private void play(final String name, final JSONObject cpp, final List<SimpleQuote> quotes,
            final List<? extends BootstrapHelper<?>> helpers, final Supplier<double[]> data, final Look look) {
        for (final String step : new String[] { "first", "small_move", "large_move", "back" }) {
            switch (step) {
            case "small_move":
                quotes.get(4).setValue(0.0325);
                break;
            case "large_move":
                quotes.get(0).setValue(0.12);
                quotes.get(6).setValue(0.045);
                break;
            case "back":
                quotes.get(0).setValue(0.0293);
                quotes.get(4).setValue(0.03);
                quotes.get(6).setValue(0.03175);
                break;
            default:
                break;
            }
            final JSONObject expected = cpp.getJSONObject(step);
            final String what = name + " " + step;
            if (expected.has("error")) {
                failure(what, expected.getString("error"), data::get);
                continue;
            }
            look.at(what, expected);
            check.values(what + " implied quotes", expected.get("implied_quotes"),
                    () -> helpers.stream().mapToDouble(BootstrapHelper::impliedQuote).toArray());
        }
    }

    private void zeroState(final String what, final JSONObject cpp, final PiecewiseZeroInflationCurve<?> curve) {
        state(what, cpp, curve.baseDate(), curve.dates(), curve.times(), curve.data(), curve.maxDate(),
                d -> curve.zeroRate(d, false));
    }

    private void state(final String what, final JSONObject cpp, final Date baseDate, final Date[] dates,
            final double[] times, final double[] data, final Date maxDate, final ToDoubleFunction<Date> rate) {
        check.date(what + " base date", cpp.get("base_date"), () -> baseDate);
        check.dates(what + " dates", cpp.get("dates"), () -> Arrays.asList(dates));
        check.values(what + " times", cpp.get("times"), () -> times);
        check.values(what + " data", cpp.get("data"), () -> data);
        check.date(what + " max date", cpp.get("max_date"), () -> maxDate);
        check.values(what + " rates", cpp.get("rates"), () -> Arrays.stream(readDates).mapToDouble(rate).toArray());
    }

    private List<ZeroCouponInflationSwapHelper> zeroHelpers(final List<SimpleQuote> quotes,
            final CPI.InterpolationType interpolation, final Pillar.Choice pillar) {
        final double[] rates = numbers("quote_rates");
        final Date[] maturities = dates("quote_dates");
        final List<ZeroCouponInflationSwapHelper> helpers = new ArrayList<>();
        for (int i = 0; i < rates.length; i++) {
            quotes.add(new SimpleQuote(rates[i]));
            helpers.add(new ZeroCouponInflationSwapHelper(new Handle<Quote>(quotes.get(i)), lag, maturities[i], UK,
                    BDC, DC, rpi, interpolation, pillar, new Date()));
        }
        return helpers;
    }

    private ZeroCouponInflationSwapHelper zero(final Date maturity, final CPI.InterpolationType interpolation,
            final Date start, final Pillar.Choice pillar, final Date customPillar, final Period observationLag) {
        if (start.isNull()) {
            return new ZeroCouponInflationSwapHelper(quote(0.03), observationLag, maturity, UK, BDC, DC, rpi,
                    interpolation, pillar, customPillar);
        }
        return new ZeroCouponInflationSwapHelper(quote(0.03), observationLag, start, maturity, UK, BDC, DC, rpi,
                interpolation, pillar, customPillar);
    }

    private Seasonality seasonality() {
        return new MultiplicativePriceSeasonality(new Date(1, Month.January, 2007), Frequency.Monthly,
                numbers("seasonality_factors"));
    }

    private ZeroInflationTermStructure zeroCurve() {
        return new InterpolatedZeroInflationCurve<>(Linear.class, today, dates("curve_dates"), numbers("curve_rates"),
                Frequency.Monthly, DC);
    }

    private YoYInflationTermStructure yoyCurve() {
        return new InterpolatedYoYInflationCurve<>(Linear.class, today, dates("curve_dates"), numbers("curve_rates"),
                Frequency.Monthly, DC);
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static JSONObject object(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static double[] numbers(final String name) {
        final JSONArray values = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        final double[] numbers = new double[values.length()];
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = values.getDouble(i);
        }
        return numbers;
    }

    private static Date[] dates(final String name) {
        return Arrays.stream(numbers(name)).mapToObj(d -> new Date((long) d)).toArray(Date[]::new);
    }
}
