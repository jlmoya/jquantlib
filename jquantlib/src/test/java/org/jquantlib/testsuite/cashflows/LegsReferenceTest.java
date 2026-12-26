package org.jquantlib.testsuite.cashflows;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CPICashFlow;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CPILeg;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CappedFlooredIborCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CmsLeg;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.DigitalIborCoupon;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Fixed, Ibor, CMS and CPI legs with all dates of their coupons, against C++ (cashflows/legs_probe.cpp). */
public class LegsReferenceTest {

    private static final double NONE = Constants.NULL_REAL;

    private final ReferenceReader reference = ReferenceReader.load("cashflows/legs");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Calendar target = new Target();
    private final Calendar uk = new UnitedKingdom();
    private final Handle<YieldTermStructure> curve;
    private final IborIndex euribor;
    private final SwapIndex swap;
    private final ZeroInflationIndex rpi = new UKRPI();

    public LegsReferenceTest() {
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        euribor = new Euribor6M(curve);
        euribor.addFixing(new Date(15, Month.September, 2015), 0.025, true);
        swap = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
    }

    private JSONObject cpp(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private static Period days(final int n) {
        return new Period(n, TimeUnit.Days);
    }

    private static Array values(final double... x) {
        return new Array(x);
    }

    private static String dates(final CashFlow flow) {
        String row = String.valueOf(flow.date().serialNumber());
        if (flow instanceof final Coupon c) {
            row += " " + c.accrualStartDate().serialNumber() + " " + c.accrualEndDate().serialNumber() + " "
                    + c.referencePeriodStart().serialNumber() + " " + c.referencePeriodEnd().serialNumber() + " "
                    + c.exCouponDate().serialNumber() + " " + c.dayCounter().name();
        }
        if (flow instanceof final FloatingRateCoupon c) {
            row += " " + c.fixingDate().serialNumber();
        }
        return row;
    }

    private void dates(final String name, final Leg leg) {
        final JSONArray expected = cpp(name).getJSONArray("dates");
        check.same(name + ", size", expected.length(), leg::size);
        for (int i = 0; i < Math.min(leg.size(), expected.length()); ++i) {
            final CashFlow flow = leg.get(i);
            check.same(name + " " + i, expected.get(i), () -> dates(flow));
        }
    }

    private void amounts(final String name, final String what, final Leg leg) {
        check.values(name + ", " + what, cpp(name).get(what),
                () -> leg.stream().mapToDouble(CashFlow::amount).toArray());
    }

    private void legs(final String name, final Schedule schedule) {
        final InterestRate[] rates = {
                new InterestRate(0.04, new Thirty360(Thirty360.Convention.BondBasis), Compounding.Compounded,
                        Frequency.Semiannual),
                new InterestRate(0.05, new Actual365Fixed(), Compounding.Compounded, Frequency.Quarterly)};
        final Leg fixed = new FixedRateLeg(schedule)
                .withNotionals(new double[] {100.0, 200.0})
                .withCouponRates(rates)
                .withFirstPeriodDayCounter(new ActualActual(ActualActual.Convention.ISMA))
                .withLastPeriodDayCounter(new Actual360())
                .withPaymentLag(2)
                .withPaymentCalendar(uk)
                .withPaymentAdjustment(BusinessDayConvention.Preceding)
                .withExCouponPeriod(days(7), target, BusinessDayConvention.Preceding, false)
                .Leg();
        dates("fixed, " + name, fixed);
        amounts("fixed, " + name, "amounts", fixed);
        check.values("fixed, accrued", cpp("fixed, " + name).get("accrued"), () -> fixed.stream()
                .mapToDouble(c -> ((Coupon) c).accruedAmount(new Date(16, Month.February, 2016))).toArray());

        final Leg simple = new FixedRateLeg(schedule).withNotionals(100.0)
                .withCouponRates(new double[] {0.04, 0.05}, new Actual360()).Leg();
        final Leg annual = new FixedRateLeg(schedule).withNotionals(100.0)
                .withCouponRates(0.04, new Actual360(), Compounding.Compounded, Frequency.Annual).Leg();
        dates("fixed from rates, " + name, simple);
        amounts("fixed from rates, " + name, "simple", simple);
        amounts("fixed from rates, " + name, "annual", annual);

        final Leg ibor = new IborLeg(schedule, euribor)
                .withNotionals(values(100.0, 200.0))
                .withPaymentDayCounter(new Actual365Fixed())
                .withFixingDays(3)
                .withGearings(values(1.0, 0.0, 1.5))
                .withSpreads(values(0.001, 0.02))
                .withPaymentLag(2)
                .withPaymentCalendar(uk)
                .withPaymentAdjustment(BusinessDayConvention.ModifiedFollowing)
                .withExCouponPeriod(new Period(1, TimeUnit.Months), new Calendar(), BusinessDayConvention.Unadjusted,
                        true)
                .withFixingConvention(BusinessDayConvention.Following)
                .Leg();
        dates("ibor, " + name, ibor);
        amounts("ibor, " + name, "amounts", ibor);

        final Leg zero = new IborLeg(schedule, euribor)
                .withNotionals(100.0)
                .withPaymentDayCounter(new Thirty360(Thirty360.Convention.BondBasis))
                .withZeroPayments()
                .withExCouponPeriod(days(5), target, BusinessDayConvention.Preceding)
                .Leg();
        dates("ibor paid at the end, " + name, zero);
        amounts("ibor paid at the end, " + name, "amounts", zero);

        dates("ibor in arrears, " + name, new IborLeg(schedule, euribor)
                .withNotionals(100.0)
                .withFixingDays(200)
                .withCaps(0.05)
                .withFloors(values(0.01, NONE))
                .inArrears()
                .withExCouponPeriod(days(10), uk, BusinessDayConvention.Following)
                .withFixingConvention(BusinessDayConvention.ModifiedFollowing)
                .Leg());

        dates("cms, " + name, new CmsLeg(schedule, swap)
                .withNotionals(100.0)
                .withFixingDays(20)
                .withCaps(values(0.05, NONE))
                .withFixingConvention(BusinessDayConvention.Following)
                .withExCouponPeriod(days(3), new Calendar(), BusinessDayConvention.Preceding, false)
                .Leg());

        dates("cpi, " + name, new CPILeg(schedule, rpi, 250.0, new Period(3, TimeUnit.Months))
                .withNotionals(100.0)
                .withFixedRates(new double[] {0.01, 0.0, 0.02})
                .withFloors(new double[] {NONE})
                .withPaymentCalendar(uk)
                .withPaymentAdjustment(BusinessDayConvention.Following)
                .withObservationInterpolation(CPI.InterpolationType.Flat)
                .withExCouponPeriod(days(6), uk, BusinessDayConvention.Preceding, false)
                .Leg());
    }

    private Schedule regular() {
        return new MakeSchedule()
                .from(new Date(18, Month.September, 2015))
                .to(new Date(18, Month.September, 2018))
                .withTenor(new Period(6, TimeUnit.Months))
                .withCalendar(target)
                .withConvention(BusinessDayConvention.ModifiedFollowing)
                .schedule();
    }

    @Test
    public void legs() {
        legs("stubs", new MakeSchedule()
                .from(new Date(17, Month.November, 2015))
                .to(new Date(28, Month.June, 2018))
                .withFirstDate(new Date(28, Month.February, 2016))
                .withNextToLastDate(new Date(31, Month.August, 2017))
                .withTenor(new Period(6, TimeUnit.Months))
                .withCalendar(target)
                .withConvention(BusinessDayConvention.ModifiedFollowing)
                .endOfMonth()
                .schedule());
        legs("regular", regular());
        legs("bare", new Schedule(List.of(new Date(18, Month.September, 2015), new Date(7, Month.January, 2016),
                new Date(2, Month.November, 2016), new Date(1, Month.May, 2017)), target));
        check.assertNoDifference();
    }

    @Test
    public void defaultInterpolationOfCpiLeg() {
        final Leg leg = cpiLeg(250.0).withNotionals(100.0).withFixedRates(0.01).Leg();
        check.values("interpolation", reference.getCase("cpi, default interpolation").expectedRaw(),
                () -> leg.stream().mapToDouble(flow -> (flow instanceof final CPICoupon c
                        ? c.observationInterpolation()
                        : ((CPICashFlow) flow).interpolation()).ordinal()).toArray());
        check.assertNoDifference();
    }

    @Test
    public void capsAndFloors() {
        final Date start = new Date(18, Month.September, 2016);
        final Date end = new Date(18, Month.March, 2017);
        final Date ex = new Date(10, Month.March, 2017);
        int number = 0;
        for (final double gearing : new double[] {1.5, -2.0}) {
            for (final double[] level : new double[][] {{0.05, 0.01}, {0.05, NONE}, {NONE, 0.01}, {NONE, NONE}}) {
                final CappedFlooredCoupon c = new CappedFlooredIborCoupon(end, 100.0, start, end, 2, euribor, gearing,
                        0.001, level[0], level[1], new Date(), new Date(), new Actual360(), false, ex,
                        BusinessDayConvention.Following);
                final JSONObject cpp = cpp("capped").getJSONObject(String.valueOf(++number));
                final String what = "coupon " + number;
                check.same(what + ", capped", cpp.get("capped"), c::isCapped);
                check.same(what + ", floored", cpp.get("floored"), c::isFloored);
                check.same(what + ", cap", cpp.get("cap missing"), () -> c.cap() == NONE);
                check.same(what + ", floor", cpp.get("floor missing"), () -> c.floor() == NONE);
                check.same(what + ", effective cap", cpp.get("effective cap missing"), () -> c.effectiveCap() == NONE);
                check.same(what + ", effective floor", cpp.get("effective floor missing"),
                        () -> c.effectiveFloor() == NONE);
                check.values(what + ", levels", cpp.get("levels"), () -> new double[] {
                        c.isCapped() ? c.effectiveCap() : 0.0, c.isFloored() ? c.effectiveFloor() : 0.0});
                check.dates(what + ", dates", cpp.get("dates"), () -> Arrays.asList(c.exCouponDate(), c.fixingDate()));
            }
        }
        final IborCoupon underlying = new IborCoupon(end, 100.0, start, end, 2, euribor, 1.0, 0.0, new Date(),
                new Date(), new Actual360(), false, ex, BusinessDayConvention.Following);
        final DigitalIborCoupon digital = new DigitalIborCoupon(underlying, 0.03, Position.Long, false, NONE, NONE,
                Position.Long, false, NONE, null, false);
        check.dates("digital", cpp("digital").get("dates"),
                () -> Arrays.asList(digital.exCouponDate(), digital.fixingDate(), underlying.fixingDate()));
        check.assertNoDifference();
    }

    private void refused(final String name, final Runnable what) {
        check.error(name, cpp("refused").get(name), what);
    }

    private IborLeg leg() {
        return new IborLeg(regular(), euribor).withNotionals(1.0);
    }

    private CPILeg cpiLeg(final double baseCPI) {
        return new CPILeg(regular(), rpi, baseCPI, new Period(3, TimeUnit.Months));
    }

    @Test
    public void refused() {
        final Array many = new Array(20).fill(0.1);
        final Date start = new Date(18, Month.September, 2016);
        final Date end = new Date(18, Month.March, 2017);
        refused("fixed without rates", () -> new FixedRateLeg(regular()).withNotionals(1.0).Leg());
        refused("fixed without notionals", () -> new FixedRateLeg(regular()).withCouponRates(0.1, new Actual360()).Leg());
        refused("no notionals", () -> new IborLeg(regular(), euribor).Leg());
        refused("nominals", () -> leg().withNotionals(many).Leg());
        refused("gearings", () -> leg().withGearings(many).Leg());
        refused("spreads", () -> leg().withSpreads(many).Leg());
        refused("caps", () -> leg().withCaps(many).Leg());
        refused("floors", () -> leg().withFloors(many).Leg());
        refused("zero in arrears", () -> leg().inArrears().withZeroPayments().Leg());
        refused("cap below floor", () -> leg().withCaps(0.01).withFloors(0.025).Leg());
        refused("cms cap below floor",
                () -> new CmsLeg(regular(), swap).withNotionals(1.0).withCaps(0.01).withFloors(0.02).Leg());
        refused("ibor without index", () -> new IborLeg(regular(), null));
        refused("cms without index", () -> new CmsLeg(regular(), null));
        refused("coupon without index", () -> new IborCoupon(end, 100.0, start, end, 2, null));
        refused("no gearing", () -> new IborCoupon(end, 100.0, start, end, 2, euribor, 0.0));
        refused("cpi without notionals", () -> cpiLeg(250.0).Leg());
        refused("cpi without rates", () -> cpiLeg(250.0).withNotionals(1.0).Leg());
        refused("cpi with caps", () -> cpiLeg(250.0).withNotionals(1.0).withFixedRates(0.01).withCaps(0.1).Leg());
        refused("cpi, base zero", () -> cpiLeg(0.0).withNotionals(1.0).withFixedRates(0.01).Leg());
        check.assertNoDifference();
    }
}
