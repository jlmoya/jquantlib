/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.DateParser;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class CachedLegProbeTest {

    private final SavedSettings saved = new SavedSettings();

    @After
    public void restore() {
        saved.close();
    }

    @Test
    public void capAndFloor() {
        final ReferenceReader ref = ReferenceReader.load("instruments/capfloor_cached_value");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = DateParser.parseISO(in.getString("today"));
            new Settings().setEvaluationDate(today);
            final Target calendar = new Target();
            final Date start = calendar.advance(today, in.getInt("settlementDays"), TimeUnit.Days);
            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                    new FlatForward(start, in.getDouble("flatRate"), new Actual360()));
            final Euribor6M index = new Euribor6M(curve);
            final BusinessDayConvention roll = BusinessDayConvention.ModifiedFollowing;
            final Date end = calendar.advance(start, new Period(in.getInt("length"), TimeUnit.Years), roll);
            final Schedule floating = new Schedule(start, end, new Period(Frequency.Semiannual), calendar,
                    roll, roll, DateGeneration.Rule.Forward, false);
            final Leg leg = new IborLeg(floating, index).withNotionals(in.getDouble("nominal"))
                    .withPaymentDayCounter(index.dayCounter()).withPaymentAdjustment(roll)
                    .withFixingDays(in.getInt("indexFixingDays")).Leg();
            final BlackCapFloorEngine engine = new BlackCapFloorEngine(curve, in.getDouble("volatility"));
            final CapFloor cap = new CapFloor(CapFloor.Type.Cap, leg, List.of(in.getDouble("capStrike")));
            final CapFloor floor = new CapFloor(CapFloor.Type.Floor, leg, List.of(in.getDouble("floorStrike")));
            cap.setPricingEngine(engine);
            floor.setPricingEngine(engine);
            check.value("cap", cpp.get("capNPV"), cap::NPV);
            check.value("floor", cpp.get("floorNPV"), floor::NPV);
            checkLeg(check, cpp.getJSONArray("floatingLeg"), leg, curve.currentLink());
        }
        check.assertNoDifference();
    }

    @Test
    public void swap() {
        final ReferenceReader ref = ReferenceReader.load("instruments/swap_cached_value");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = DateParser.parseISO(in.getString("today"));
            new Settings().setEvaluationDate(today);
            final Target calendar = new Target();
            final Date start = calendar.advance(today, in.getInt("settlementDays"), TimeUnit.Days);
            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                    new FlatForward(start, 0.05, new Actual365Fixed()));
            final Euribor6M index = new Euribor6M(curve);
            final BusinessDayConvention roll = BusinessDayConvention.ModifiedFollowing;
            final Date end = calendar.advance(start, new Period(in.getInt("length"), TimeUnit.Years), roll);
            final Schedule floating = new Schedule(start, end, new Period(Frequency.Semiannual), calendar,
                    roll, roll, DateGeneration.Rule.Forward, false);
            final Schedule fixed = new Schedule(start, end, new Period(Frequency.Annual), calendar,
                    BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Forward, false);
            final VanillaSwap swap = new VanillaSwap(VanillaSwap.Type.Payer, in.getDouble("nominal"), fixed,
                    in.getDouble("fixedRate"), new Thirty360(Thirty360.Convention.BondBasis), floating, index,
                    in.getDouble("floatingSpread"), index.dayCounter());
            swap.setPricingEngine(new DiscountingSwapEngine(curve));
            check.value("NPV", cpp.get("npv"), swap::NPV);
            check.value("fair rate", cpp.get("fairRate"), swap::fairRate);
            check.value("fair spread", cpp.get("fairSpread"), swap::fairSpread);
            check.value("fixed", cpp.get("fixedLegNPV"), swap::fixedLegNPV);
            check.value("floating", cpp.get("floatingLegNPV"), swap::floatingLegNPV);
            checkLeg(check, cpp.getJSONArray("fixedLeg"), swap.fixedLeg(), curve.currentLink());
            checkLeg(check, cpp.getJSONArray("floatingLeg"), swap.floatingLeg(), curve.currentLink());
        }
        check.assertNoDifference();
    }

    private static void checkLeg(final ReferenceCheck check, final JSONArray rows, final Leg leg,
            final YieldTermStructure curve) {
        assertEquals(rows.length(), leg.size());
        for (int i = 0; i < leg.size(); ++i) {
            final Coupon c = (Coupon) leg.get(i);
            final JSONObject row = rows.getJSONObject(i);
            assertEquals(DateParser.parseISO(row.getString("accrualStart")), c.accrualStartDate());
            assertEquals(DateParser.parseISO(row.getString("accrualEnd")), c.accrualEndDate());
            assertEquals(DateParser.parseISO(row.getString("paymentDate")), c.date());
            check.same("days " + i, row.get("accrualDays"), c::accrualDays);
            check.value("nominal " + i, row.get("nominal"), c::nominal);
            check.value("rate " + i, row.get("rate"), c::rate);
            check.value("amount " + i, row.get("amount"), c::amount);
            check.value("discount " + i, row.get("discount"), () -> curve.discount(c.date()));
            if (row.has("indexFixing")) {
                final FloatingRateCoupon floating = (FloatingRateCoupon) c;
                assertEquals(DateParser.parseISO(row.getString("fixingDate")), floating.fixingDate());
                check.value("fixing " + i, row.get("indexFixing"), floating::indexFixing);
                check.value("spread " + i, row.get("spread"), floating::spread);
                check.value("gearing " + i, row.get("gearing"), floating::gearing);
            }
            if (row.has("accrualTime")) {
                check.value("accrual " + i, row.get("accrualTime"), c::accrualPeriod);
            }
        }
    }
}
