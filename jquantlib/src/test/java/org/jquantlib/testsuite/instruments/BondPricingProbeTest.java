/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.stream.IntStream;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.callablebonds.BlackCallableZeroCouponBondEngine;
import org.jquantlib.experimental.callablebonds.CallableZeroCouponBond;
import org.jquantlib.instruments.BondForward;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.bonds.AmortizingFixedRateBond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class BondPricingProbeTest {

    private final SavedSettings saved = new SavedSettings();

    @After
    public void restore() {
        saved.close();
    }

    @Test
    public void amortization() {
        final ReferenceReader ref = ReferenceReader.load("instruments/amortizing_fixed_rate_bond");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Period tenor = new Period(in.getInt("tenor_years"), TimeUnit.Years);
            final Frequency frequency = Frequency.valueOf(in.getString("frequency"));
            final Schedule schedule = AmortizingFixedRateBond.sinkingSchedule(new Settings().evaluationDate().clone(),
                    tenor, frequency, new NullCalendar());
            final double rate = in.getDouble("rate");
            final double[] notionals = AmortizingFixedRateBond.sinkingNotionals(tenor, frequency, rate,
                    in.getDouble("initialNotional"));
            final AmortizingFixedRateBond bond = new AmortizingFixedRateBond(in.getInt("settlementDays"),
                    notionals, schedule, new double[]{rate}, new ActualActual(ActualActual.Convention.ISMA));
            final Leg leg = bond.cashflows();
            assertEquals(name, 2 * cpp.getInt("nPairs"), leg.size());
            check.values(name + " notionals", cpp.get("firstFiveNotionals"), () -> Arrays.copyOf(notionals, 5));
            check.values(name + " coupons", cpp.get("firstFiveCoupons"),
                    () -> IntStream.range(0, 5).mapToDouble(i -> leg.get(2 * i).amount()).toArray());
            check.values(name + " principal", cpp.get("firstFivePrincipals"),
                    () -> IntStream.range(0, 5).mapToDouble(i -> leg.get(2 * i + 1).amount()).toArray());
        }
        check.assertNoDifference();
    }

    @Test
    public void forward() {
        final ReferenceReader ref = ReferenceReader.load("instruments/bond_forward");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final Date today = new Date(in.getLong("today_serial"));
            new Settings().setEvaluationDate(today);
            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                    new FlatForward(today, in.getDouble("flatRate"), new Actual365Fixed()));
            final Date delivery = new Date(in.getLong("delivery_serial"));
            final Target calendar = new Target();
            final BusinessDayConvention roll = BusinessDayConvention.Following;
            final Schedule schedule = new Schedule(new Date(in.getLong("issue_serial")),
                    new Date(in.getLong("maturity_serial")), new Period(Frequency.Annual), calendar,
                    roll, roll, DateGeneration.Rule.Backward, false);
            final ActualActual dc = new ActualActual(ActualActual.Convention.ISDA);
            final int days = in.getInt("settlementDays");
            final FixedRateBond bond = new FixedRateBond(days, in.getDouble("faceAmount"), schedule,
                    new double[]{in.getDouble("coupon")}, dc, roll, 100.0);
            bond.setPricingEngine(new DiscountingBondEngine(curve));
            final BondForward forward = new BondForward(today, delivery, Position.Long, in.getDouble("strike"),
                    days, dc, calendar, roll, bond, curve, curve);
            check.value("bond", cpp.get("bondNPV"), bond::NPV);
            check.value("dirty", cpp.get("bondDirtyPrice"), bond::dirtyPrice);
            check.value("accrued", cpp.get("accruedAtDelivery"), () -> bond.accruedAmount(delivery));
            check.value("spot", cpp.get("spotValue"), forward::spotValue);
            check.value("income", cpp.get("spotIncome"), () -> forward.spotIncome(curve));
            check.value("forward value", cpp.get("forwardValue"), forward::forwardValue);
            check.value("forward price", cpp.get("forwardPrice"), forward::forwardPrice);
            check.value("clean", cpp.get("cleanForwardPrice"), forward::cleanForwardPrice);
            check.value("futures", cpp.get("impliedFuturesPrice"),
                    () -> forward.cleanForwardPrice() / in.getDouble("conversionFactor"));
        }
        check.assertNoDifference();
    }

    @Test
    public void callableZero() {
        final ReferenceReader ref = ReferenceReader.load("instruments/callable_bond_black_engine");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            new Settings().setEvaluationDate(new Date(in.getLong("today_serial")));
            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(new FlatForward(
                    new Date(in.getLong("settlement_serial")), in.getDouble("flatRate"), new Actual365Fixed()));
            final CallabilitySchedule calls = new CallabilitySchedule();
            calls.add(new Callability(new Callability.Price(100.0, Callability.Price.Type.Clean),
                    Callability.Type.Call, new Date(in.getLong("callDate_serial"))));
            final CallableZeroCouponBond bond = new CallableZeroCouponBond(in.getInt("settlementDays"),
                    in.getDouble("faceAmount"), new Target(), new Date(in.getLong("maturityDate_serial")),
                    new Thirty360(Thirty360.Convention.BondBasis), BusinessDayConvention.ModifiedFollowing,
                    in.getDouble("redemption"), new Date(in.getLong("issueDate_serial")), calls);
            bond.setPricingEngine(new BlackCallableZeroCouponBondEngine(
                    new Handle<Quote>(new SimpleQuote(in.getDouble("vol"))), curve));
            check.date("settlement", in.get("bond_settlement_serial"), bond::settlementDate);
            check.value("NPV", cpp.get("bond_NPV"), bond::NPV);
            check.value("settlement value", cpp.get("bond_settlementValue"), bond::settlementValue);
            check.value("clean price", cpp.get("cleanPrice"), bond::cleanPrice);
            check.value("dirty price", cpp.get("dirtyPrice"), bond::dirtyPrice);
        }
        check.assertNoDifference();
    }
}
