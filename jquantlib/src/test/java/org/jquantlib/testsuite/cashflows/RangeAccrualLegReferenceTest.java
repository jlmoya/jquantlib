package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.cashflow.RangeAccrualFloatersCoupon;
import org.jquantlib.cashflow.RangeAccrualLeg;
import org.jquantlib.cashflow.RangeAccrualPricerByBgm;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The coupons of legs made with {@link RangeAccrualLeg}. Reference:
 * {@code migration-harness/cpp/probes/cashflows/rangeaccrual_leg_probe.cpp}, which leaves out the null cash flows that a
 * leg of C++ begins with.
 */
public class RangeAccrualLegReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Period MONTH = new Period(1, TimeUnit.Months);
    private static final Period HALF_YEAR = new Period(6, TimeUnit.Months);

    private final ReferenceCheck check = new ReferenceCheck();
    private final ReferenceReader reference = ReferenceReader.load("cashflows/rangeaccrual_leg");
    private IborIndex index;
    private Schedule irregular;
    private Schedule regular;
    private Schedule unadjusted;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        index = new Euribor6M(new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed())));
        // a short first and a short last period
        irregular = new MakeSchedule().from(new Date(18, Month.November, 2015)).to(new Date(20, Month.October, 2017))
                .withFirstDate(new Date(18, Month.March, 2016)).withNextToLastDate(new Date(18, Month.September, 2017))
                .withTenor(HALF_YEAR).withCalendar(new Target())
                .withConvention(BusinessDayConvention.ModifiedFollowing).forwards().schedule();
        regular = year(BusinessDayConvention.ModifiedFollowing);
        // two dates of this one are on a weekend
        unadjusted = year(BusinessDayConvention.Unadjusted);
    }

    private static Schedule year(final BusinessDayConvention convention) {
        return new MakeSchedule().from(new Date(18, Month.March, 2016)).to(new Date(18, Month.March, 2017))
                .withTenor(HALF_YEAR).withCalendar(new Target()).withConvention(convention).schedule();
    }

    private void compare(final String name, final RangeAccrualLeg maker) {
        final Leg leg = maker.Leg();
        final SmileSection smile = new FlatSmileSection(new Date(16, Month.September, 2016), 0.25,
                new Actual365Fixed(), TODAY, 0.025);
        PricerSetter.setCouponPricer(leg, new RangeAccrualPricerByBgm(0.9, smile, smile, false, false));
        final JSONArray cpp = (JSONArray) reference.getCase(name).expectedRaw();
        assertEquals(name, cpp.length(), leg.size());
        for (int i = 0; i < leg.size(); ++i) {
            final String what = name + " " + i + ", ";
            final JSONObject e = cpp.getJSONObject(i);
            final Coupon c = (Coupon) leg.get(i);
            check.date(what + "date", e.get("date"), c::date);
            check.value(what + "nominal", e.get("nominal"), c::nominal);
            check.date(what + "start", e.get("start"), c::accrualStartDate);
            check.date(what + "end", e.get("end"), c::accrualEndDate);
            check.date(what + "reference start", e.get("reference start"), c::referencePeriodStart);
            check.date(what + "reference end", e.get("reference end"), c::referencePeriodEnd);
            check.value(what + "period", e.get("period"), c::accrualPeriod);
            if (e.get("rate") instanceof String) {
                check.error(what + "rate", e.get("rate"), c::rate);
                check.error(what + "amount", e.get("amount"), c::amount);
            } else {
                check.value(what + "rate", e.get("rate"), c::rate);
                check.value(what + "amount", e.get("amount"), c::amount);
            }
            check.same(what + "has a range", e.has("range"), () -> c instanceof RangeAccrualFloatersCoupon);
            if (e.has("range") && c instanceof final RangeAccrualFloatersCoupon r) {
                compare(what, e.getJSONObject("range"), r);
            }
        }
        check.assertNoDifference();
    }

    private void compare(final String what, final JSONObject cpp, final RangeAccrualFloatersCoupon r) {
        check.value(what + "gearing", cpp.get("gearing"), r::gearing);
        check.value(what + "spread", cpp.get("spread"), r::spread);
        check.same(what + "fixing days", cpp.get("fixing days"), r::fixingDays);
        check.date(what + "fixing date", cpp.get("fixing date"), r::fixingDate);
        check.value(what + "lower", cpp.get("lower"), r::lowerTrigger);
        if (cpp.isNull("upper")) {
            check.same(what + "upper", Constants.NULL_RATE, r::upperTrigger);
        } else {
            check.value(what + "upper", cpp.get("upper"), r::upperTrigger);
        }
        check.value(what + "start time", cpp.get("start time"), r::startTime);
        check.value(what + "end time", cpp.get("end time"), r::endTime);
        check.dates(what + "observation dates", cpp.get("observation dates"), r::observationDates);
        check.values(what + "observation times", cpp.get("observation times"),
                () -> r.observationTimes().stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** Values for each period, the last one for the periods that have none; the second coupon is a fixed one. */
    @Test
    public void vectors() {
        compare("vectors", new RangeAccrualLeg(irregular, index).withNotionals(List.of(100.0, 200.0, 300.0))
                .withPaymentDayCounter(new Actual360()).withPaymentAdjustment(BusinessDayConvention.Preceding)
                .withFixingDays(List.of(2, 3)).withGearings(List.of(1.0, 0.0, 0.5))
                .withSpreads(List.of(0.0, 0.035, 0.001)).withLowerTriggers(List.of(0.01, 0.015, 0.02))
                .withUpperTriggers(List.of(0.03, 0.035, 0.04, 0.045)).withObservationTenor(MONTH)
                .withObservationConvention(BusinessDayConvention.Following));
    }

    @Test
    public void scalars() {
        compare("scalars", new RangeAccrualLeg(regular, index).withNotionals(100.0)
                .withPaymentDayCounter(new Actual360()).withFixingDays(1).withGearings(0.8).withSpreads(0.002)
                .withLowerTriggers(0.02).withUpperTriggers(0.04)
                .withObservationTenor(new Period(2, TimeUnit.Weeks)));
    }

    @Test
    public void fixedCoupons() {
        compare("fixed coupons", new RangeAccrualLeg(unadjusted, index).withNotionals(100.0)
                .withPaymentDayCounter(new Actual360()).withPaymentAdjustment(BusinessDayConvention.Preceding)
                .withGearings(0.0).withSpreads(0.03));
    }

    @Test
    public void noUpperTrigger() {
        compare("no upper trigger", new RangeAccrualLeg(regular, index).withNotionals(100.0)
                .withPaymentDayCounter(new Actual360()).withLowerTriggers(0.02).withObservationTenor(MONTH));
    }

    private RangeAccrualLeg leg(final Schedule schedule) {
        return new RangeAccrualLeg(schedule, index).withNotionals(100.0).withPaymentDayCounter(new Actual360())
                .withLowerTriggers(0.02).withUpperTriggers(0.04).withObservationTenor(MONTH);
    }

    @Test
    public void refused() {
        final JSONObject cpp = (JSONObject) reference.getCase("refused").expectedRaw();
        final List<Double> three = List.of(1.0, 1.0, 1.0);
        check.error("no notional", cpp.get("no notional"), () -> new RangeAccrualLeg(regular, index).Leg());
        check.error("notionals", cpp.get("notionals"), () -> leg(regular).withNotionals(three).Leg());
        check.error("fixing days", cpp.get("fixing days"), () -> leg(regular).withFixingDays(List.of(2, 2, 2)).Leg());
        check.error("gearings", cpp.get("gearings"), () -> leg(regular).withGearings(three).Leg());
        check.error("spreads", cpp.get("spreads"), () -> leg(regular).withSpreads(three).Leg());
        check.error("lower triggers", cpp.get("lower triggers"), () -> leg(regular).withLowerTriggers(three).Leg());
        check.error("upper triggers", cpp.get("upper triggers"), () -> leg(regular).withUpperTriggers(three).Leg());
        check.error("unadjusted", cpp.get("unadjusted"), () -> leg(unadjusted).Leg());
        check.error("no lower trigger", cpp.get("no lower trigger"),
                () -> new RangeAccrualLeg(regular, index).withNotionals(100.0).withPaymentDayCounter(new Actual360())
                        .withUpperTriggers(0.04).withObservationTenor(MONTH).Leg());
        check.error("no day counter", cpp.get("no day counter"),
                () -> new RangeAccrualLeg(regular, index).withNotionals(100.0).withLowerTriggers(0.02)
                        .withUpperTriggers(0.04).withObservationTenor(MONTH).Leg());
        // without a tenor there is nothing between the start and the end
        check.same("no observation tenor", cpp.get("no observation tenor"), () -> {
            new RangeAccrualLeg(regular, index).withNotionals(100.0).withPaymentDayCounter(new Actual360())
                    .withLowerTriggers(0.02).withUpperTriggers(0.04).Leg();
            return "no error";
        });
        check.assertNoDifference();
    }
}
