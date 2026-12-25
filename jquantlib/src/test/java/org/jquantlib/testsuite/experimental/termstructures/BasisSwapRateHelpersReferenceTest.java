/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.termstructures;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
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
 * Dates and implied quotes of the two basis swap rate helpers against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/termstructures/basis_swap_rate_helpers_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BasisSwapRateHelpersReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/termstructures/basis_swap_rate_helpers");

    private final String name;

    public BasisSwapRateHelpersReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static RateHelper helper(final JSONObject in, final Handle<YieldTermStructure> known,
            final Handle<YieldTermStructure> discount) {
        final Handle<Quote> basis = new Handle<Quote>(new SimpleQuote(0.0010));
        final Period tenor = new Period(in.getInt("months"), TimeUnit.Months);
        final boolean endOfMonth = in.getBoolean("end_of_month");
        final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
        final Period threeMonths = new Period(3, TimeUnit.Months);
        final Period sixMonths = new Period(6, TimeUnit.Months);
        return switch (in.getString("kind")) {
            case "overnight_ibor" -> new OvernightIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention,
                    endOfMonth, new Sofr(known), new USDLibor(sixMonths), discount);
            case "ibor_ibor_base" -> new IborIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention, endOfMonth,
                    new USDLibor(threeMonths), new USDLibor(sixMonths, known), discount, true);
            case "ibor_ibor_other" -> new IborIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention,
                    endOfMonth, new USDLibor(threeMonths, known), new USDLibor(sixMonths), discount, false);
            default -> throw new IllegalArgumentException(in.getString("kind"));
        };
    }

    private static YieldTermStructure curve(final Date today, final double... rates) {
        final Date[] dates = { today, today.add(new Period(3, TimeUnit.Years)),
                today.add(new Period(40, TimeUnit.Years)) };
        return new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, new Actual365Fixed());
    }

    @After
    public void restoreParCoupons() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (expected.has("rows")) {
            checkDates(in, expected.getJSONArray("rows"));
        } else {
            checkQuote(in, expected.getDouble("implied_quote"));
        }
        new Settings().evaluationDate().deleteObservers();
    }

    private static void checkDates(final JSONObject in, final JSONArray rows) {
        for (int i = 0; i < rows.length(); i++) {
            final String row = rows.getString(i);
            final Date today = new Date(Long.parseLong(row.substring(0, row.indexOf(' '))));
            new Settings().setEvaluationDate(today);
            final Handle<YieldTermStructure> flat =
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.02, new Actual365Fixed()));
            final RateHelper helper = helper(in, flat, flat);
            assertEquals("evaluation date " + today + ", " + in.getString("columns"), row,
                    today.serialNumber() + " " + helper.earliestDate().serialNumber() + " "
                            + helper.maturityDate().serialNumber() + " "
                            + helper.latestRelevantDate().serialNumber() + " "
                            + helper.pillarDate().serialNumber() + " " + helper.latestDate().serialNumber());
            // otherwise the next date change would rebuild every helper made so far
            new Settings().evaluationDate().deleteObservers();
        }
    }

    private static void checkQuote(final JSONObject in, final double expected) {
        final Date today = new Date(28, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        if (!in.getBoolean("par")) {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
        final Handle<YieldTermStructure> known =
                new Handle<YieldTermStructure>(curve(today, 0.010, 0.025, 0.040));
        final Handle<YieldTermStructure> discount = in.getBoolean("external_discount")
                ? new Handle<YieldTermStructure>(curve(today, 0.050, 0.060, 0.070))
                : new Handle<YieldTermStructure>();
        final RateHelper helper = helper(in, known, discount);
        helper.setTermStructure(curve(today, 0.012, 0.030, 0.043));
        final double actual = helper.impliedQuote();
        assertEquals("implied quote", expected, actual, 1.0e-12 * Math.abs(expected));
    }
}
