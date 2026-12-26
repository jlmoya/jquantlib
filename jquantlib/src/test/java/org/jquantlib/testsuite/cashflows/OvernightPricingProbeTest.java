/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.jquantlib.testsuite.util.CppComparison.numbers;
import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackAveragingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackCompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class OvernightPricingProbeTest {

    private final SavedSettings saved = new SavedSettings();

    @After
    public void restore() {
        saved.close();
    }

    private static Date date(final JSONObject row, final String key) {
        return new Date(row.getJSONObject(key).getLong("serial"));
    }

    private static Handle<OptionletVolatilityStructure> volatility(final Date today, final double vol) {
        return new Handle<OptionletVolatilityStructure>(new ConstantOptionletVolatility(
                today, new Target(), BusinessDayConvention.Following, vol, new Actual360()));
    }

    @Test
    public void blackCaplets() {
        final ReferenceReader ref = ReferenceReader.load("cashflows/black_overnight_indexed_coupon_pricer");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = date(in, "today");
            new Settings().setEvaluationDate(today);
            final Date end = date(in, "end");
            final Sofr sofr = new Sofr(new Handle<YieldTermStructure>(
                    new FlatForward(today, in.getDouble("flatRate"), new Actual360())));
            final RateAveraging.Type averaging = RateAveraging.Type.valueOf(in.getString("averaging"));
            final OvernightIndexedCoupon base = new OvernightIndexedCoupon(end, 1_000_000.0, date(in, "start"),
                    end, sofr, 1.0, 0.0, new Date(), new Date(), new Actual360(), false, averaging,
                    Constants.NULL_NATURAL, 0, false, false);
            final Handle<OptionletVolatilityStructure> vol = volatility(today, in.getDouble("vol"));
            final CappedFlooredOvernightIndexedCoupon coupon = new CappedFlooredOvernightIndexedCoupon(
                    base, in.getDouble("cap"), Constants.NULL_REAL);
            if (averaging == RateAveraging.Type.Compound) {
                base.setPricer(new CompoundingOvernightIndexedCouponPricer());
                coupon.setPricer(new BlackCompoundingOvernightIndexedCouponPricer(vol));
            } else {
                base.setPricer(new ArithmeticAveragedOvernightIndexedCouponPricer());
                coupon.setPricer(new BlackAveragingOvernightIndexedCouponPricer(vol));
            }
            final List<Date> dates = base.fixingDates();
            assertEquals(cpp.getInt("fixingDates_size"), dates.size());
            assertEquals(date(cpp, "fixingDates_front"), dates.get(0));
            assertEquals(date(cpp, "fixingDates_back"), dates.get(dates.size() - 1));
            check.value(name + " vanilla", cpp.get("vanillaRate"), base::rate);
            check.value(name + " capped", cpp.get("cappedCoupon_rate"), coupon::rate);
            check.value(name + " premium", cpp.get("blackPremium"), () -> base.rate() - coupon.rate());
        }
        check.assertNoDifference();
    }

    @Test
    public void lockout() {
        checkLeg(ReferenceReader.load("cashflows/oiscoupon_lockout_legnpv"));
    }

    @Test
    public void capsAndFloors() {
        checkLeg(ReferenceReader.load("cashflows/overnight_leg_caps_floors"));
    }

    private static void checkLeg(final ReferenceReader ref) {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = date(in, "today");
            new Settings().setEvaluationDate(today);
            final Actual360 dc = new Actual360();
            final Date[] dates = {today, new Date(30, Month.July, 2025), new Date(29, Month.August, 2025),
                    new Date(30, Month.September, 2025), new Date(30, Month.December, 2025),
                    new Date(30, Month.March, 2026), new Date(30, Month.June, 2026)};
            final double[] rates = {0.0434, 0.0436, 0.0431, 0.0413, 0.0390, 0.0370, 0.0348};
            final YieldTermStructure forecast = new InterpolatedZeroCurve<>(Cubic.class, dates, rates, dc,
                    new UnitedStates(UnitedStates.Market.SOFR), new Cubic());
            forecast.enableExtrapolation();
            final Sofr sofr = new Sofr(new Handle<YieldTermStructure>(forecast));
            final Schedule schedule = new Schedule(new Date(1, Month.July, 2025), new Date(1, Month.July, 2026),
                    new Period(3, TimeUnit.Months), new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
                    BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                    DateGeneration.Rule.Forward, false);
            try {
                addFixings(sofr);
                final OvernightLeg builder = new OvernightLeg(schedule, sofr).withNotionals(in.getDouble("notional"))
                        .withPaymentDayCounter(dc).withAveragingMethod(RateAveraging.Type.valueOf(in.getString("averaging")));
                if (in.has("caps")) {
                    builder.withCaps(Arrays.stream(numbers(in.getJSONArray("caps"))).boxed().toList())
                            .withFloors(Arrays.stream(numbers(in.getJSONArray("floors"))).boxed().toList())
                            .withCouponPricer(new BlackCompoundingOvernightIndexedCouponPricer(
                                    volatility(today, in.getDouble("vol"))));
                } else {
                    builder.withLockoutDays(in.getInt("lockoutDays")).withObservationShift(in.getBoolean("observationShift"))
                            .withTelescopicValueDates(in.getBoolean("telescopicValueDates"));
                }
                final Leg leg = builder.leg();
                final FlatForward discount = new FlatForward(today, in.getDouble("discountFlat"), dc);
                check.value(name, cpp.get("npv"), () -> CashFlows.npv(leg, discount));
                final JSONArray rows = cpp.getJSONArray("coupons");
                assertEquals(rows.length(), leg.size());
                for (int i = 0; i < leg.size(); i++) {
                    checkCoupon(check, rows.getJSONObject(i), (Coupon) leg.get(i), discount, forecast);
                }
            } finally {
                sofr.clearFixings();
            }
        }
        check.assertNoDifference();
    }

    private static void checkCoupon(final ReferenceCheck check, final JSONObject row, final Coupon coupon,
            final YieldTermStructure discount, final YieldTermStructure forecast) {
        final String label = "coupon " + row.getInt("index");
        final OvernightIndexedCoupon base;
        if (row.has("cappedRate")) {
            final CappedFlooredOvernightIndexedCoupon capped = (CappedFlooredOvernightIndexedCoupon) coupon;
            base = capped.underlying();
            check.value(label + " capped", row.get("cappedRate"), capped::rate);
            check.value(label + " vanilla", row.get("vanillaRate"), base::rate);
            check.value(label + " cap", row.get("cap"), capped::cap);
            check.value(label + " floor", row.get("floor"), capped::floor);
            final JSONArray periods = row.getJSONArray("subPeriods");
            final double[] dt = base.dt();
            assertEquals(periods.length(), dt.length);
            for (int i = 0; i < periods.length(); ++i) {
                final JSONObject p = periods.getJSONObject(i);
                final int k = i;
                assertEquals(date(p, "fixingDate"), base.fixingDates().get(i));
                assertEquals(date(p, "interestDate"), base.interestDates().get(i));
                assertEquals(date(p, "valueDate"), base.valueDates().get(i));
                check.value(label + " dt " + i, p.get("dt"), () -> dt[k]);
                check.value(label + " discount " + i, p.get("discountValueDate"),
                        () -> forecast.discount(base.valueDates().get(k)));
                check.value(label + " next discount " + i, p.get("discountValueDateNext"),
                        () -> forecast.discount(base.valueDates().get(k + 1)));
            }
        } else {
            base = (OvernightIndexedCoupon) coupon;
            check.value(label + " rate", row.get("rate"), base::rate);
        }
        assertEquals(date(row, "paymentDate"), coupon.date());
        assertEquals(row.getInt("fixingDates_size"), base.fixingDates().size());
        assertEquals(date(row, "fixingDates_first"), base.fixingDates().get(0));
        assertEquals(date(row, "fixingDates_last"), base.fixingDates().get(base.fixingDates().size() - 1));
        check.value(label + " accrual", row.get("accrualPeriod"), coupon::accrualPeriod);
        check.value(label + " amount", row.get("amount"), coupon::amount);
        check.value(label + " discount", row.get("discount"), () -> discount.discount(coupon.date()));
        check.value(label + " contribution", row.get("contribution"), () -> coupon.amount() * discount.discount(coupon.date()));
    }

    private static void addFixings(final Sofr sofr) {
        final Date[] pastDates = new Date[]{
                new Date( 2, Month.June, 2025), new Date( 3, Month.June, 2025),
                new Date( 4, Month.June, 2025), new Date( 5, Month.June, 2025),
                new Date( 6, Month.June, 2025), new Date( 9, Month.June, 2025),
                new Date(10, Month.June, 2025), new Date(11, Month.June, 2025),
                new Date(12, Month.June, 2025), new Date(13, Month.June, 2025),
                new Date(16, Month.June, 2025), new Date(17, Month.June, 2025),
                new Date(18, Month.June, 2025), new Date(20, Month.June, 2025),
                new Date(23, Month.June, 2025), new Date(24, Month.June, 2025),
                new Date(25, Month.June, 2025), new Date(26, Month.June, 2025),
                new Date(27, Month.June, 2025), new Date(30, Month.June, 2025),
                new Date( 1, Month.July, 2025), new Date( 2, Month.July, 2025),
                new Date( 3, Month.July, 2025), new Date( 7, Month.July, 2025),
                new Date( 8, Month.July, 2025), new Date( 9, Month.July, 2025),
                new Date(10, Month.July, 2025), new Date(11, Month.July, 2025),
                new Date(14, Month.July, 2025), new Date(15, Month.July, 2025),
                new Date(16, Month.July, 2025), new Date(17, Month.July, 2025),
                new Date(18, Month.July, 2025), new Date(21, Month.July, 2025),
                new Date(22, Month.July, 2025), new Date(23, Month.July, 2025),
                new Date(24, Month.July, 2025), new Date(25, Month.July, 2025),
                new Date(28, Month.July, 2025), new Date(29, Month.July, 2025),
                new Date(30, Month.July, 2025), new Date(31, Month.July, 2025),
                new Date( 1, Month.August, 2025)
        };
        final double[] pastRates = new double[]{
                0.0435, 0.0432, 0.0428, 0.0429, 0.0429, 0.0429, 0.0428, 0.0428,
                0.0428, 0.0428, 0.0432, 0.0431, 0.0428, 0.0429, 0.0429, 0.0430,
                0.0436, 0.0440, 0.0439, 0.0445, 0.0444, 0.0440, 0.0435, 0.0433,
                0.0434, 0.0432, 0.0431, 0.0431, 0.0433, 0.0437, 0.0434, 0.0434,
                0.0430, 0.0428, 0.0428, 0.0428, 0.0430, 0.0436, 0.0436, 0.0436,
                0.0432, 0.0439, 0.0434
        };
        for (int i = 0; i < pastDates.length; ++i) {
            sofr.addFixing(pastDates[i], pastRates[i]);
        }
    }
}
