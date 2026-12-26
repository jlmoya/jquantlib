/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.termstructures;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Dates, implied quotes and bootstrapped curves of the three cross-currency rate helpers against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/termstructures/cross_currency_rate_helpers_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CrossCurrencyRateHelpersReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/termstructures/cross_currency_rate_helpers");

    private static final DayCounter DAY_COUNTER = new Actual365Fixed();
    private static final Date TODAY = new Date(28, Month.January, 2026);

    private final String name;
    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();

    public CrossCurrencyRateHelpersReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Frequency frequency(final JSONObject in, final String key) {
        final String text = in.getString(key);
        return text.equals("unset") ? null : Frequency.valueOf(Integer.parseInt(text));
    }

    private static RateHelper helper(final JSONObject in, final int months, final double quote,
            final Handle<YieldTermStructure> baseForecast, final Handle<YieldTermStructure> quoteForecast,
            final Handle<YieldTermStructure> collateral) {
        final Handle<Quote> q = new Handle<Quote>(new SimpleQuote(quote));
        final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final Period tenor = new Period(months, TimeUnit.Months);
        final boolean overnight = in.getBoolean("overnight");
        final IborIndex base = overnight ? new Eonia(baseForecast) : new Euribor3M(baseForecast);
        final IborIndex other = overnight ? new Sofr(quoteForecast)
                : new USDLibor(new Period(3, TimeUnit.Months), quoteForecast);
        final boolean endOfMonth = in.getBoolean("end_of_month");
        final boolean collateralOnBase = in.getBoolean("collateral_on_base");
        final boolean basisOnBase = in.getBoolean("basis_on_base");
        final Frequency baseFrequency = frequency(in, "frequency");
        final Frequency quoteFrequency = frequency(in, "quote_frequency");
        final int lag = in.getInt("lag");
        return switch (in.getString("kind")) {
            case "const_basis" -> new ConstNotionalCrossCurrencyBasisSwapRateHelper(q, tenor, 2, calendar,
                    BusinessDayConvention.ModifiedFollowing, endOfMonth, base, other, collateral, collateralOnBase,
                    basisOnBase, baseFrequency, lag, quoteFrequency);
            case "mtm_basis" -> new MtMCrossCurrencyBasisSwapRateHelper(q, tenor, 2, calendar,
                    BusinessDayConvention.ModifiedFollowing, endOfMonth, base, other, collateral, collateralOnBase,
                    basisOnBase, in.getBoolean("base_resettable"), baseFrequency, lag, quoteFrequency);
            case "fixed_float" -> new ConstNotionalCrossCurrencySwapRateHelper(q, tenor, 2, calendar,
                    BusinessDayConvention.Following, endOfMonth, Frequency.Semiannual,
                    new Thirty360(Thirty360.Convention.BondBasis), base, collateral, collateralOnBase, lag, null,
                    baseFrequency);
            default -> throw new IllegalArgumentException(in.getString("kind"));
        };
    }

    private static YieldTermStructure curve(final double... rates) {
        final Date[] dates = { TODAY, TODAY.add(new Period(3, TimeUnit.Years)),
                TODAY.add(new Period(40, TimeUnit.Years)) };
        return new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, DAY_COUNTER);
    }

    private static Handle<YieldTermStructure> baseForecast() {
        return new Handle<YieldTermStructure>(curve(0.010, 0.025, 0.040));
    }

    private static Handle<YieldTermStructure> quoteForecast() {
        return new Handle<YieldTermStructure>(curve(0.030, 0.035, 0.045));
    }

    private static Handle<YieldTermStructure> collateral() {
        return new Handle<YieldTermStructure>(curve(0.028, 0.033, 0.042));
    }

    private static YieldTermStructure solved() {
        return curve(0.012, 0.030, 0.043);
    }

    private static String dates(final RateHelper helper) {
        return helper.earliestDate().serialNumber() + " " + helper.maturityDate().serialNumber() + " "
                + helper.latestRelevantDate().serialNumber() + " " + helper.pillarDate().serialNumber() + " "
                + helper.latestDate().serialNumber();
    }

    private static void assertClose(final String what, final double expected, final double actual) {
        assertEquals(what, expected, actual, 1.0e-12 * Math.abs(expected));
    }

    @After
    public void restoreGlobals() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
        new Settings().evaluationDate().deleteObservers();
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (!in.getBoolean("par")) {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
        if (!name.startsWith("dates/")) {
            new Settings().setEvaluationDate(TODAY);
        }
        switch (name.substring(0, name.indexOf('/'))) {
            case "dates" -> checkDates(in, expected.getJSONArray("rows"));
            case "quote" -> checkQuote(in, expected.getDouble("implied_quote"));
            case "curve" -> checkCurve(in, expected.getJSONArray("points"));
            case "observed" -> checkObserved(in, expected);
            case "error" -> checkError(in, expected);
            default -> throw new IllegalArgumentException(name);
        }
    }

    private static void checkDates(final JSONObject in, final JSONArray rows) {
        for (int i = 0; i < rows.length(); i++) {
            final String row = rows.getString(i);
            final Date today = new Date(Long.parseLong(row.substring(0, row.indexOf(' '))));
            new Settings().setEvaluationDate(today);
            final Handle<YieldTermStructure> flat =
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.02, DAY_COUNTER));
            final RateHelper helper = helper(in, in.getInt("months"), 0.0, flat, flat, flat);
            assertEquals("evaluation date " + today
                    + ": evaluationDate earliestDate maturityDate latestRelevantDate pillarDate latestDate", row,
                    today.serialNumber() + " " + dates(helper));
            // otherwise the next date change would rebuild every helper made so far
            new Settings().evaluationDate().deleteObservers();
        }
    }

    private static void checkQuote(final JSONObject in, final double expected) {
        final RateHelper helper =
                helper(in, in.getInt("months"), 0.0, baseForecast(), quoteForecast(), collateral());
        helper.setTermStructure(solved());
        assertClose("implied quote", expected, helper.impliedQuote());
    }

    private static void checkCurve(final JSONObject in, final JSONArray points) {
        final boolean fixedFloat = in.getString("kind").equals("fixed_float");
        final int[] months = { 12, 24, 60, 120, 240 };
        final RateHelper[] helpers = new RateHelper[months.length];
        double quote = fixedFloat ? 0.025 : -0.00145;
        for (int i = 0; i < months.length; i++) {
            helpers[i] = helper(in, months[i], quote, baseForecast(), quoteForecast(), collateral());
            quote += fixedFloat ? 0.002 : -0.0003;
        }
        final YieldTermStructure curve = new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, TODAY, helpers, DAY_COUNTER);
        for (int i = 0; i < months.length; i++) {
            final JSONObject point = points.getJSONObject(i);
            assertEquals("pillar " + i, point.getLong("date"), helpers[i].pillarDate().serialNumber());
            assertClose("discount at pillar " + i, point.getDouble("discount"),
                    curve.discount(helpers[i].pillarDate()));
            assertClose("discount at maturity " + i, point.getDouble("maturity_discount"),
                    curve.discount(helpers[i].maturityDate()));
        }
    }

    private static void checkObserved(final JSONObject in, final JSONObject expected) {
        final RelinkableHandle<YieldTermStructure> relinkable = new RelinkableHandle<YieldTermStructure>();
        final YieldTermStructure collateral = collateral().currentLink();
        final RateHelper helper =
                helper(in, in.getInt("months"), 0.0, baseForecast(), quoteForecast(), relinkable);
        assertEquals("dates", expected.getString("dates"), dates(helper));
        final Flag flag = new Flag();
        helper.addObserver(flag);
        relinkable.linkTo(collateral);
        assertEquals("notified when linked", expected.getBoolean("notified_when_linked"), flag.isUp());
        helper.setTermStructure(solved());
        assertClose("first quote", expected.getDouble("first_quote"), helper.impliedQuote());
        flag.lower();
        relinkable.linkTo(baseForecast().currentLink());
        assertEquals("notified when relinked", expected.getBoolean("notified_when_relinked"), flag.isUp());
        assertClose("second quote", expected.getDouble("second_quote"), helper.impliedQuote());
        new Settings().setEvaluationDate(TODAY.add(40));
        assertEquals("dates 40 days later", expected.getString("dates_40_days_later"), dates(helper));
    }

    private static void checkError(final JSONObject in, final JSONObject expected) {
        final LibraryException e = assertThrows(LibraryException.class, () -> {
            final RateHelper helper = helper(in, in.getInt("months"), 0.0, baseForecast(), quoteForecast(),
                    expected.getBoolean("with_collateral") ? collateral() : new Handle<YieldTermStructure>());
            if (expected.getBoolean("with_curve")) {
                helper.setTermStructure(solved());
            }
            helper.impliedQuote();
        });
        assertEquals(expected.getString("message"), e.getMessage());
    }
}
