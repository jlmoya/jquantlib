/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.inflation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.indexes.inflation.YYUKRPI;
import org.jquantlib.instruments.YearOnYearInflationSwap;

import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.PiecewiseYoYInflationCurve;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.util.ObservableSettings;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** {@link YearOnYearInflationSwapHelper}: its dates, its swap, its implied quote and the curves built from it. */
public class YearOnYearInflationSwapHelperReferenceTest {

    private final YoYHelperFixture yoyHelpers = new YoYHelperFixture();

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/ts_yoyswaphelper");
    private static final DayCounter THIRTY_360 = new Thirty360(Thirty360.Convention.BondBasis);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Date today = new Date(13, Month.August, 2007);
    private final Date y5 = new Date(13, Month.August, 2012);
    private final ReferenceCheck check = new ReferenceCheck();
    private YoYInflationIndex ratio;
    private YoYInflationIndex quoted;
    private Handle<YieldTermStructure> nominal;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        final ZeroInflationIndex rpi = new UKRPI();
        quoted = new YYUKRPI();
        final double[] levels = numbers("fixing_levels");
        final double[] rates = numbers("fixing_rates");
        for (int i = 0; i < levels.length; i++) {
            final Date d = new Date(1, Month.January, 2005).add(new Period(i, TimeUnit.Months));
            rpi.addFixing(d, levels[i]);
            quoted.addFixing(d, rates[i]);
        }
        ratio = new YoYInflationIndex(rpi);
        nominal = new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class,
                dates("nominal_dates"), numbers("nominal_rates"), new Actual365Fixed()));
    }

    @After
    public void restore() {
        yoyHelpers.close();
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void datesSwapsAndImpliedQuotesMatchCpp() {
        final YoYInflationTermStructure curve = curve();
        final JSONObject cases = (JSONObject) REFERENCE.getCase("helpers").expectedRaw();
        final Map<String, Setup> setups = setups();
        check.same("cases", cases.length(), setups::size);
        for (final String name : setups.keySet()) {
            final YearOnYearInflationSwapHelper helper = setups.get(name).helper(0.03);
            helper.setTermStructure(curve);
            compare(name, cases.getJSONObject(name), helper);
        }
        check.assertNoDifference();
    }

    @Test
    public void onlyAHelperWithoutStartDateFollowsTheEvaluationDate() {
        final YoYInflationTermStructure curve = curve();
        final JSONObject cases = (JSONObject) REFERENCE.getCase("evaluation_date").expectedRaw();
        final YearOnYearInflationSwapHelper relative = new Setup(y5).helper(0.03);
        final YearOnYearInflationSwapHelper fixed = new Setup(y5).start(today.clone()).helper(0.03);
        relative.setTermStructure(curve);
        fixed.setTermStructure(curve);
        for (final Date d : new Date[] { today, new Date(17, Month.September, 2007) }) {
            new Settings().setEvaluationDate(d);
            compare("relative_" + d.serialNumber(), cases.getJSONObject("relative_" + d.serialNumber()), relative);
            compare("fixed_" + d.serialNumber(), cases.getJSONObject("fixed_" + d.serialNumber()), fixed);
        }
        check.assertNoDifference();
    }

    @Test
    public void refusesWhatCppRefuses() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("errors").expectedRaw();
        final Setup linear = new Setup(y5).interpolation(CPI.InterpolationType.Linear);
        linear.pillar = Pillar.Choice.CustomDate;
        linear.customPillar = new Date(31, Month.May, 2012);
        check.error("too early", cpp.get("custom_pillar_too_early"), () -> linear.helper(0.03));
        linear.customPillar = new Date(2, Month.July, 2012);
        check.error("too late", cpp.get("custom_pillar_too_late"), () -> linear.helper(0.03));

        final Setup shortLag = new Setup(y5);
        shortLag.lag = new Period(1, TimeUnit.Months);
        check.same("short lag, flat", JSONObject.NULL.equals(cpp.get("lag_short_but_flat")),
                () -> shortLag.helper(0.03) != null);
        shortLag.interpolation = CPI.InterpolationType.Linear;
        check.error("short lag, linear", cpp.get("lag_too_short"), () -> shortLag.helper(0.03));

        check.error("no curve", cpp.get("no_curve"), () -> new Setup(y5).helper(0.03).impliedQuote());
        check.error("null curve", cpp.get("null_curve"), () -> new Setup(y5).helper(0.03).setTermStructure(null));

        // Exercise the schedule refusal directly, without the wrappers added by date and index notifications.
        final YearOnYearInflationSwapHelper relative = new Setup(y5).helper(0.03);
        final String message = cpp.getString("evaluation_date_after_maturity");
        ObservableSettings.instance().disableUpdates(false);
        try {
            new Settings().setEvaluationDate(new Date(14, Month.August, 2012));
            check.error("moved after the maturity", message.substring(message.indexOf("effective")), relative::update);
        } finally {
            ObservableSettings.instance().enableUpdates();
            new Settings().setEvaluationDate(today.clone());
        }
        check.assertNoDifference();
    }

    @Test
    public void bootstrapsTheCurvesOfCpp() {
        final Date base = new Date(1, Month.July, 2007);
        final Date[] maturities = dates("maturities");
        final double[] quotes = numbers("quotes");
        final Date[] readDates = dates("read_dates");
        final JSONObject cases = (JSONObject) REFERENCE.getCase("curves").expectedRaw();
        for (final String name : cases.keySet()) {
            final JSONObject cpp = cases.getJSONObject(name);
            final List<YearOnYearInflationSwapHelper> helpers = new ArrayList<>();
            for (int i = 0; i < maturities.length; i++) {
                final Setup setup = new Setup(maturities[i]);
                setup.index = name.startsWith("quoted") ? quoted : ratio;
                setup.interpolation = name.endsWith("linear") ? CPI.InterpolationType.Linear
                        : CPI.InterpolationType.Flat;
                setup.nominal = name.equals("nominal_0") ? flat(0.0) : name.equals("nominal_10") ? flat(0.10)
                        : nominal;
                helpers.add(setup.helper(quotes[i]));
            }
            final PiecewiseYoYInflationCurve<Linear> curve = new PiecewiseYoYInflationCurve<>(Linear.class, today,
                    base, quotes[0], Frequency.Monthly, THIRTY_360, helpers);
            check.dates(name + " dates", cpp.get("dates"), () -> Arrays.asList(curve.dates()));
            check.values(name + " data", cpp.get("data"), curve::data);
            check.values(name + " yoy rates", cpp.get("yoy_rates"),
                    () -> Arrays.stream(readDates).mapToDouble(d -> curve.yoyRate(d, false)).toArray());
            check.values(name + " implied quotes", cpp.get("implied_quotes"),
                    () -> helpers.stream().mapToDouble(YearOnYearInflationSwapHelper::impliedQuote).toArray());
            check.date(name + " max date", cpp.get("max_date"), curve::maxDate);
        }
        check.assertNoDifference();
    }

    private void compare(final String name, final JSONObject cpp, final YearOnYearInflationSwapHelper helper) {
        check.date(name + " earliest date", cpp.get("earliest_date"), helper::earliestDate);
        check.date(name + " latest date", cpp.get("latest_date"), helper::latestDate);
        check.date(name + " latest relevant date", cpp.get("latest_relevant_date"), helper::latestRelevantDate);
        check.date(name + " maturity date", cpp.get("maturity_date"), helper::maturityDate);
        check.date(name + " pillar date", cpp.get("pillar_date"), helper::pillarDate);
        check.value(name + " implied quote", cpp.get("implied_quote"), helper::impliedQuote);
        final YearOnYearInflationSwap swap = helper.swap();
        check.value(name + " swap npv", cpp.get("swap_npv"), swap::NPV);
        check.value(name + " fixed leg bps", cpp.get("fixed_leg_bps"), () -> swap.legBPS(0));
        check.value(name + " yoy leg bps", cpp.get("yoy_leg_bps"), () -> swap.legBPS(1));
        check.value(name + " yoy leg npv", cpp.get("yoy_leg_npv"), swap::yoyLegNPV);
        rows(name + " fixed leg", cpp.getJSONArray("fixed_leg"), swap.fixedLeg());
        rows(name + " yoy leg", cpp.getJSONArray("yoy_leg"), swap.yoyLeg());
    }

    private void rows(final String what, final JSONArray cpp, final Leg leg) {
        check.same(what + " size", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(cpp.length(), leg.size()); i++) {
            final CashFlow flow = leg.get(i);
            final double[] row = coupon((Coupon) flow);
            check.values(what + " " + i, cpp.get(i), () -> row);
        }
    }

    private static double[] coupon(final Coupon c) {
        final double[] row = { c.date().serialNumber(), c.accrualStartDate().serialNumber(),
                c.accrualEndDate().serialNumber(), c.accrualPeriod(), 0.0, 0.0 };
        if (!(c instanceof YoYInflationCoupon)) {
            return Arrays.copyOf(row, 4);
        }
        row[4] = ((YoYInflationCoupon) c).fixingDate().serialNumber();
        row[5] = c.rate();
        return row;
    }

    private Map<String, Setup> setups() {
        final CPI.InterpolationType linear = CPI.InterpolationType.Linear;
        final Date y10 = new Date(13, Month.August, 2017);
        final Date late = new Date(25, Month.August, 2012);
        final Date stub = new Date(13, Month.February, 2011);
        final Map<String, Setup> all = new LinkedHashMap<>();
        all.put("ratio_1y", new Setup(new Date(13, Month.August, 2008)));
        all.put("ratio_5y", new Setup(y5));
        all.put("ratio_9y_saturday", new Setup(new Date(13, Month.August, 2016)));
        all.put("ratio_5y_linear", new Setup(y5).interpolation(linear));
        all.put("quoted_5y", new Setup(y5).index(quoted));
        all.put("quoted_30y_linear",
                new Setup(new Date(13, Month.August, 2037)).index(quoted).interpolation(linear));
        all.put("nominal_0", new Setup(y10).nominal(flat(0.0)));
        all.put("nominal_10", new Setup(y10).nominal(flat(0.10)));
        all.put("stub", new Setup(stub));
        all.put("stub_isma", new Setup(stub));
        all.get("stub_isma").dayCounter = new ActualActual(ActualActual.Convention.ISMA);
        all.put("forward_start",
                new Setup(new Date(13, Month.November, 2012)).start(new Date(13, Month.November, 2007)));
        all.put("past_start",
                new Setup(new Date(1, Month.September, 2009)).start(new Date(1, Month.September, 2006)));
        all.put("past_start_quoted_linear", new Setup(new Date(20, Month.August, 2009)).index(quoted)
                .interpolation(linear).start(new Date(20, Month.August, 2006)));
        all.put("as_index", new Setup(y5).interpolation(CPI.InterpolationType.AsIndex));
        all.put("linear_late", new Setup(late).interpolation(linear));
        all.put("linear_late_start_early", new Setup(late).interpolation(linear).start(today.clone()));
        all.put("linear_early_start_late",
                new Setup(y5).interpolation(linear).start(new Date(25, Month.August, 2007)));
        all.put("linear_maturity_pillar", new Setup(y5).interpolation(linear));
        all.get("linear_maturity_pillar").pillar = Pillar.Choice.MaturityDate;
        all.put("linear_custom_pillar", new Setup(y5).interpolation(linear));
        all.get("linear_custom_pillar").pillar = Pillar.Choice.CustomDate;
        all.get("linear_custom_pillar").customPillar = new Date(20, Month.June, 2012);
        all.put("flat_custom_pillar_ignored", new Setup(y5));
        all.get("flat_custom_pillar_ignored").pillar = Pillar.Choice.CustomDate;
        all.get("flat_custom_pillar_ignored").customPillar = new Date(20, Month.June, 2002);
        return all;
    }

    /** The arguments of one helper; those of the 5-year case unless changed. */
    private final class Setup {
        private final Date maturity;
        private YoYInflationIndex index = ratio;
        private CPI.InterpolationType interpolation = CPI.InterpolationType.Flat;
        private Handle<YieldTermStructure> nominal = YearOnYearInflationSwapHelperReferenceTest.this.nominal;
        private Date start = new Date();
        private DayCounter dayCounter = THIRTY_360;
        private Pillar.Choice pillar = Pillar.Choice.LastRelevantDate;
        private Date customPillar = new Date();
        private Period lag = new Period(2, TimeUnit.Months);

        private Setup(final Date maturity) {
            this.maturity = maturity;
        }

        private Setup index(final YoYInflationIndex x) {
            index = x;
            return this;
        }

        private Setup interpolation(final CPI.InterpolationType x) {
            interpolation = x;
            return this;
        }

        private Setup nominal(final Handle<YieldTermStructure> x) {
            nominal = x;
            return this;
        }

        private Setup start(final Date x) {
            start = x;
            return this;
        }

        private YearOnYearInflationSwapHelper helper(final double quote) {
            final Handle<Quote> q = new Handle<>(new SimpleQuote(quote));
            if (start.isNull()) {
                return yoyHelpers.track(new YearOnYearInflationSwapHelper(q, lag, maturity, new UnitedKingdom(),
                        BusinessDayConvention.ModifiedFollowing, dayCounter, index, interpolation, nominal, pillar,
                        customPillar));
            }
            return yoyHelpers.track(new YearOnYearInflationSwapHelper(q, lag, start, maturity, new UnitedKingdom(),
                    BusinessDayConvention.ModifiedFollowing, dayCounter, index, interpolation, nominal, pillar,
                    customPillar));
        }
    }

    private YoYInflationTermStructure curve() {
        return new InterpolatedYoYInflationCurve<>(Linear.class, today, dates("curve_dates"), numbers("curve_rates"),
                Frequency.Monthly, THIRTY_360);
    }

    private Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(today, rate, new Actual365Fixed()));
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
