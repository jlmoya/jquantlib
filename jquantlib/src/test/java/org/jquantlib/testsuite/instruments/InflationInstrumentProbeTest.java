/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.YoYInflationCouponPricer;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.InflationIndex;
import org.jquantlib.indexes.UKRegion;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.instruments.CPICapFloor;
import org.jquantlib.instruments.CPISwap;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.YoYInflationCapFloor;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONObject;
import org.junit.Test;

public class InflationInstrumentProbeTest {

    private final Date today = new Date(13, Month.August, 2007);
    private final Date maturity = new Date(13, Month.August, 2012);
    private final Date[] dates = {new Date(1, Month.May, 2007), new Date(13, Month.August, 2008),
            new Date(13, Month.August, 2009), new Date(13, Month.August, 2010), maturity, new Date(13, Month.August, 2017)};
    private final UnitedKingdom calendar = new UnitedKingdom();
    private final BusinessDayConvention roll = BusinessDayConvention.ModifiedFollowing;
    private final DayCounter dc = new ActualActual(ActualActual.Convention.ISDA);
    private final Period lag = new Period(3, TimeUnit.Months);
    private final Period availability = new Period(2, TimeUnit.Months);
    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void capFloorAndSwap() {
        try (final SavedSettings saved = new SavedSettings()) {
            new Settings().setEvaluationDate(today);
            final ReferenceReader ref = ReferenceReader.load("instruments/inflation_cap_floor");
            for (final String name : ref.caseNames()) {
                final JSONObject in = ref.getCase(name).inputs();
                final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
                if (name.startsWith("inflcf_")) {
                    yearOnYear(in, cpp);
                } else if (name.startsWith("cpicf_")) {
                    cpiOption(in, cpp);
                } else if (name.equals("cpiswap_5y_payer_AsIndex")) {
                    swap(in, cpp);
                } else {
                    throw new AssertionError(name);
                }
            }
            check.assertNoDifference();
        }
    }

    private Schedule schedule(final Date start, final Date end, final Frequency frequency) {
        return new Schedule(start, end, new Period(frequency), calendar, BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Forward, false);
    }

    private static void seed(final InflationIndex index, double level, final double growth) {
        final Date start = new Date(1, Month.January, 2005);
        for (int i = 0; i < 31; ++i) {
            index.addFixing(start.add(new Period(i, TimeUnit.Months)), level);
            level *= growth;
        }
    }

    private void yearOnYear(final JSONObject in, final JSONObject cpp) {
        final YoYInflationTermStructure curve = new InterpolatedYoYInflationCurve<>(Linear.class, today, dates,
                new double[]{0.025, 0.027, 0.029, 0.031, 0.034, 0.036}, Frequency.Monthly, dc);
        curve.enableExtrapolation();
        final YoYInflationIndex index = new YoYInflationIndex("YY_RPI", new UKRegion(), false,
                Frequency.Monthly, availability, new Europe.GBPCurrency(), new Handle<>(curve));
        try {
            seed(index, 0.025, 1.0);
            final Schedule schedule = schedule(today, maturity, Frequency.Annual);
            final Leg leg = new Leg();
            for (int i = 1; i < schedule.size(); ++i) {
                final Date start = schedule.at(i - 1);
                final Date end = schedule.at(i);
                final YoYInflationCoupon coupon = new YoYInflationCoupon(calendar.adjust(end, roll),
                        in.getDouble("nominal"), start, end, 0, index, lag, CPI.InterpolationType.AsIndex,
                        dc, 1.0, 0.0, start, end);
                coupon.setPricer(new YoYInflationCouponPricer());
                leg.add(coupon);
            }
            final InflationCapFloor.Type type = InflationCapFloor.Type.valueOf(in.getString("type"));
            // The probe records the cap strike in all three inputs and constructs the floor at 2%.
            final List<Double> cap = List.of(in.getDouble("strike"));
            final List<Double> floor = List.of(0.02);
            final YoYInflationCapFloor option = switch (type) {
                case Cap -> new YoYInflationCapFloor(type, leg, cap);
                case Floor -> new YoYInflationCapFloor(type, leg, floor);
                case Collar -> new YoYInflationCapFloor(type, leg, cap, floor);
            };
            check.date("start", cpp.get("startDate_serial"), option::startDate);
            check.date("maturity", cpp.get("maturityDate_serial"), option::maturityDate);
            assertEquals(cpp.getInt("numCoupons"), option.yoyLeg().size());
            if (cpp.has("capRates")) {
                check.values("caps", cpp.get("capRates"),
                        () -> option.capRates().stream().mapToDouble(Double::doubleValue).toArray());
            }
            if (cpp.has("floorRates")) {
                check.values("floors", cpp.get("floorRates"),
                        () -> option.floorRates().stream().mapToDouble(Double::doubleValue).toArray());
            }
            for (int i = 0; i < leg.size(); ++i) {
                final YoYInflationCoupon c = (YoYInflationCoupon) option.yoyLeg().get(i);
                check.date("pay " + i, cpp.getJSONArray("payDates").get(i), c::date);
                check.date("start " + i, cpp.getJSONArray("startDates").get(i), c::accrualStartDate);
                check.date("fixing " + i, cpp.getJSONArray("fixingDates").get(i), c::fixingDate);
                check.value("accrual " + i, cpp.getJSONArray("accrualTimes").get(i), c::accrualPeriod);
            }
        } finally {
            index.clearFixings();
        }
    }

    private void cpiOption(final JSONObject in, final JSONObject cpp) {
        final ZeroInflationIndex index = new ZeroInflationIndex("Z_RPI", new UKRegion(), false,
                Frequency.Monthly, availability, new Europe.GBPCurrency());
        try {
            seed(index, 100.0, 1.002);
            final Option.Type type = in.getString("type").equals("Cap") ? Option.Type.Call : Option.Type.Put;
            final CPICapFloor option = new CPICapFloor(type, in.getDouble("nominal"), today,
                    in.getDouble("baseCPI"), maturity, calendar, roll, calendar, roll, in.getDouble("strike"),
                    index, lag, CPI.InterpolationType.AsIndex);
            check.same("type", cpp.get("option_type"), () -> option.type().name());
            check.same("lag", cpp.get("observationLag_months"), () -> option.observationLag().length());
            check.date("fixing", cpp.get("fixingDate_serial"), option::fixingDate);
            check.date("payment", cpp.get("payDate_serial"), option::payDate);
            check.value("nominal", cpp.get("nominal"), option::nominal);
            check.value("strike", cpp.get("strike"), option::strike);
        } finally {
            index.clearFixings();
        }
    }

    private void swap(final JSONObject in, final JSONObject cpp) {
        // The C++ probe passes synthetic index levels directly as rates to the zero curve.
        final ZeroInflationTermStructure zero = new InterpolatedZeroInflationCurve<>(Linear.class, today, dates,
                new double[]{100, 102, 104, 106, 110, 120}, Frequency.Monthly, dc);
        zero.enableExtrapolation();
        final ZeroInflationIndex index = new ZeroInflationIndex("Z_RPI2", new UKRegion(), false,
                Frequency.Monthly, availability, new Europe.GBPCurrency(), new Handle<>(zero));
        try {
            seed(index, 100.0, 1.002);
            final Handle<YieldTermStructure> discount = new Handle<YieldTermStructure>(new FlatForward(today, 0.05, dc));
            final Date start = new Date(15, Month.December, 2007);
            final Date end = new Date(15, Month.December, 2012);
            final CPISwap swap = new CPISwap(CPISwap.Type.Payer, in.getDouble("nominal"), false,
                    in.getDouble("spread"), dc, schedule(start, end, Frequency.Semiannual), roll, 2,
                    new Euribor6M(discount), in.getDouble("fixedRate"), in.getDouble("baseCPI"), dc,
                    schedule(start, end, Frequency.Annual), roll, lag, index, CPI.InterpolationType.AsIndex);
            swap.setPricingEngine(new DiscountingSwapEngine(discount));
            check.value("NPV", cpp.get("npv"), swap::NPV);
            check.value("fair rate", cpp.get("fairRate"), swap::fairRate);
            check.value("fair spread", cpp.get("fairSpread"), swap::fairSpread);
            check.value("fixed leg", cpp.get("fixedLegNPV"), swap::fixedLegNPV);
            check.value("float leg", cpp.get("floatLegNPV"), swap::floatLegNPV);
            check.value("fixed BPS", cpp.get("fixedLegBPS"), () -> swap.legBPS(0));
            check.value("float BPS", cpp.get("floatLegBPS"), () -> swap.legBPS(1));
            check.same("fixed size", cpp.get("numFixedFlows"), () -> swap.cpiLeg().size());
            check.same("float size", cpp.get("numFloatFlows"), () -> swap.floatLeg().size());
        } finally {
            index.clearFixings();
        }
    }
}
