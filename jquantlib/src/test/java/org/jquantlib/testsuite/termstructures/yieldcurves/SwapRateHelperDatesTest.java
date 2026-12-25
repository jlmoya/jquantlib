/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.GBPLibor;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The dates of a {@link SwapRateHelper} against C++, for every evaluation date in 2026 and 2027. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/swap_rate_helper_dates_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class SwapRateHelperDatesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/swap_rate_helper_dates");

    private final String name;

    public SwapRateHelperDatesTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static IborIndex index(final String index) {
        return switch (index) {
            case "Euribor6M" -> new Euribor6M();
            case "USDLibor3M" -> new USDLibor(new Period(3, TimeUnit.Months));
            case "GBPLibor6M" -> new GBPLibor(new Period(6, TimeUnit.Months));
            default -> throw new IllegalArgumentException(index);
        };
    }

    private static Calendar calendar(final String calendar) {
        return switch (calendar) {
            case "TARGET" -> new Target();
            case "USGovernmentBond" -> new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
            case "UKExchange" -> new UnitedKingdom(UnitedKingdom.Market.Exchange);
            default -> throw new IllegalArgumentException(calendar);
        };
    }

    @After
    public void restoreParCoupons() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        if (in.getBoolean("par")) {
            IborCoupon.Settings.getInstance().createAtParCoupons();
        } else {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
        final Calendar calendar = calendar(in.getString("calendar"));
        final Period tenor = new Period(in.getInt("years"), TimeUnit.Years);

        final JSONArray rows = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray("rows");
        for (int i = 0; i < rows.length(); i++) {
            final String row = rows.getString(i);
            final Date today = new Date(Long.parseLong(row.substring(0, row.indexOf(' '))));
            new Settings().setEvaluationDate(today);
            final IborIndex index = index(in.getString("index"));
            final SwapRateHelper helper = new SwapRateHelper(0.03, tenor, calendar, Frequency.Annual,
                    BusinessDayConvention.ModifiedFollowing, new Thirty360(Thirty360.Convention.BondBasis), index);
            assertEquals("evaluation date " + today + ", " + in.getString("columns"), row,
                    today.serialNumber() + " " + helper.earliestDate().serialNumber() + " "
                            + helper.maturityDate().serialNumber() + " "
                            + helper.latestRelevantDate().serialNumber() + " "
                            + helper.pillarDate().serialNumber());
            // otherwise the next date change would rebuild every helper made so far
            new Settings().evaluationDate().deleteObservers();
        }
    }
}
