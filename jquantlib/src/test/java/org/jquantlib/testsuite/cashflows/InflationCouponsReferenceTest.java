/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BachelierYoYInflationCouponPricer;
import org.jquantlib.cashflow.BlackYoYInflationCouponPricer;
import org.jquantlib.cashflow.CPICashFlow;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CPICouponPricer;
import org.jquantlib.cashflow.CPILeg;
import org.jquantlib.cashflow.CappedFlooredYoYInflationCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.InflationCoupon;
import org.jquantlib.cashflow.InflationCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.cashflow.UnitDisplacedBlackYoYInflationCouponPricer;
import org.jquantlib.cashflow.YoYInflationCoupon;
import org.jquantlib.cashflow.YoYInflationCouponPricer;
import org.jquantlib.cashflow.ZeroInflationCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.indexes.inflation.YYEUHICP;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.volatilities.inflation.CPIVolatilitySurface;
import org.jquantlib.termstructures.volatilities.inflation.ConstantCPIVolatility;
import org.jquantlib.termstructures.volatility.inflation.ConstantYoYOptionletVolatility;
import org.jquantlib.termstructures.volatility.inflation.YoYOptionletVolatilitySurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Whom inflation cash flows and their pricers tell about a change, the caplets and floorlets of the pricers, the dates
 * of a CPI leg, and what they refuse, against C++.
 *
 * <p>Reference: {@code migration-harness/cpp/probes/cashflows/inflation_coupons_probe.cpp}.
 */
public class InflationCouponsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/inflation_coupons");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date NEXT_YEAR = new Date(16, Month.September, 2016);
    private static final Date JULY = new Date(1, Month.July, 2015);
    private static final Period LAG = new Period(3, TimeUnit.Months);
    private static final CPI.InterpolationType FLAT = CPI.InterpolationType.Flat;
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final String VOLATILITY_BEFORE = "the volatility that the pricers had before";
    private static final double[] STRIKES = {0.005, 0.015, 0.03};

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    private static final class Flag implements Observer {
        private boolean up = false;

        @Override
        public void update() {
            up = true;
        }
    }

    /** A caplet of this model shows what the pricer gives to its model. */
    private static final class Plain extends CPICouponPricer {
        private Plain(final Handle<CPIVolatilitySurface> vol, final Handle<YieldTermStructure> nominal) {
            super(vol, nominal);
        }

        @Override
        protected double optionletPriceImp(final Option.Type type, final double strike, final double forward,
                final double stdDev) {
            return type.toInteger() * (forward - strike) + 100.0 * stdDev;
        }
    }

    private static final class Market {
        private final SimpleQuote vol = new SimpleQuote(0.2);
        private final SimpleQuote otherVol = new SimpleQuote(0.3);
        private final SimpleQuote rate = new SimpleQuote(0.01);
        private final Handle<YieldTermStructure> nominal = new Handle<YieldTermStructure>(
                new FlatForward(TODAY.clone(), new Handle<Quote>(rate), new Actual365Fixed()));
        private final ZeroInflationIndex level;
        private final YoYInflationIndex quoted;

        private Market() {
            final Date[] nodes = {new Date(1, Month.June, 2015), new Date(1, Month.June, 2016),
                    new Date(1, Month.June, 2025)};
            level = new EUHICP(new Handle<ZeroInflationTermStructure>(
                    new InterpolatedZeroInflationCurve<Linear>(Linear.class, TODAY.clone(), nodes,
                            new double[] {0.01, 0.015, 0.02}, Frequency.Monthly, new Actual365Fixed())));
            quoted = new YYEUHICP(new Handle<YoYInflationTermStructure>(
                    new InterpolatedYoYInflationCurve<Linear>(Linear.class, TODAY.clone(), nodes,
                            new double[] {0.012, 0.016, 0.021}, Frequency.Monthly, new Actual365Fixed())));
            for (int i = 0; i < 24; ++i) {
                final Date d = new Date(1, Month.July, 2013).add(new Period(i, TimeUnit.Months));
                level.addFixing(d, 100.0 + 0.1 * i, true);
                quoted.addFixing(d, 0.01 + 0.0001 * i, true);
            }
        }

        private static Handle<YoYOptionletVolatilitySurface> yoyVol(final SimpleQuote v) {
            return new Handle<YoYOptionletVolatilitySurface>(new ConstantYoYOptionletVolatility(new Handle<Quote>(v), 0,
                    new Target(), FOLLOWING, new Actual365Fixed(), LAG, Frequency.Monthly, false));
        }

        private static Handle<CPIVolatilitySurface> cpiVol(final SimpleQuote v) {
            return new Handle<CPIVolatilitySurface>(new ConstantCPIVolatility(new Handle<Quote>(v), 0, new Target(),
                    FOLLOWING, new Actual365Fixed(), LAG, Frequency.Monthly, false));
        }

        private CPICoupon cpi(final int start) {
            return new CPICoupon(100.0, new Date(20, Month.September, start + 1), 1000.0,
                    new Date(16, Month.September, start), new Date(16, Month.September, start + 1), level, LAG, FLAT,
                    new Actual365Fixed(), 0.02);
        }

        private YoYInflationCoupon yoy(final int start) {
            return yoy(start, 1.0);
        }

        private YoYInflationCoupon yoy(final int start, final double gearing) {
            return new YoYInflationCoupon(new Date(20, Month.September, start + 1), 1000.0,
                    new Date(16, Month.September, start), new Date(16, Month.September, start + 1), 2, quoted, LAG,
                    FLAT, new Actual365Fixed(), gearing, 0.001);
        }

        private CappedFlooredYoYInflationCoupon capped(final int start, final double cap, final double floor,
                final double gearing) {
            return new CappedFlooredYoYInflationCoupon(new Date(20, Month.September, start + 1), 1000.0,
                    new Date(16, Month.September, start), new Date(16, Month.September, start + 1), 2, quoted, LAG,
                    FLAT, new Actual365Fixed(), gearing, 0.001, cap, floor);
        }
    }

    @Before
    public void setDate() {
        settings.setEvaluationDate(TODAY.clone());
    }

    @After
    public void restore() {
        final Market m = new Market();
        m.level.clearFixings();
        m.quoted.clearFixings();
        settings.setEvaluationDate(savedDate);
    }

    private void told(final String change, final Consumer<Market> make) {
        settings.setEvaluationDate(TODAY.clone());
        final Market m = new Market();
        final CPICouponPricer cpiPricer = new CPICouponPricer(Market.cpiVol(m.vol), m.nominal);
        final YoYInflationCouponPricer yoyPricer = new BlackYoYInflationCouponPricer(Market.yoyVol(m.vol), m.nominal);
        if (change.equals(VOLATILITY_BEFORE)) {
            cpiPricer.setCapletVolatility(Market.cpiVol(m.otherVol));
            yoyPricer.setCapletVolatility(Market.yoyVol(m.otherVol));
            // the pricers are the only ones that know the first surfaces
            System.gc();
        }
        final CPICoupon cpi = m.cpi(2015);
        final YoYInflationCoupon yoy = m.yoy(2015);
        final CappedFlooredYoYInflationCoupon capped = new CappedFlooredYoYInflationCoupon(m.yoy(2015), 0.03);
        cpi.setPricer(cpiPricer);
        yoy.setPricer(yoyPricer);
        capped.setPricer(yoyPricer);
        final CashFlow flow = new ZeroInflationCashFlow(1000.0, m.level, FLAT, TODAY, NEXT_YEAR, LAG, NEXT_YEAR);
        final CashFlow cpiFlow = new CPICashFlow(1000.0, m.level, new Date(), 100.0, NEXT_YEAR, LAG, FLAT, NEXT_YEAR);
        // what was never calculated has nothing to tell
        List.of(cpi, yoy, capped, flow, cpiFlow).forEach(CashFlow::amount);
        final Map<String, Observable> subjects = new LinkedHashMap<>();
        subjects.put("cpi coupon", cpi);
        subjects.put("yoy coupon", yoy);
        subjects.put("capped coupon", capped);
        subjects.put("zero inflation flow", flow);
        subjects.put("cpi flow", cpiFlow);
        subjects.put("cpi pricer", cpiPricer);
        subjects.put("yoy pricer", yoyPricer);
        final Map<String, Flag> flags = new LinkedHashMap<>();
        subjects.forEach((name, subject) -> {
            final Flag flag = new Flag();
            subject.addObserver(flag);
            flags.put(name, flag);
        });
        if (change.equals("another pricer")) {
            cpi.setPricer(new CPICouponPricer(m.nominal));
            yoy.setPricer(new YoYInflationCouponPricer(m.nominal));
            capped.setPricer(yoyPricer);
        } else if (change.equals("another volatility of the pricers")) {
            cpiPricer.setCapletVolatility(Market.cpiVol(m.otherVol));
            yoyPricer.setCapletVolatility(Market.yoyVol(m.otherVol));
        } else {
            make.accept(m);
        }
        final JSONObject expected = (JSONObject) REFERENCE.getCase("told: " + change).expectedRaw();
        flags.forEach((name, flag) -> check.same(change + ": " + name, expected.get(name), () -> flag.up));
    }

    @Test
    public void notificationsMatchCpp() {
        told("fixing of the level", m -> m.level.addFixing(JULY, 103.0));
        told("fixing of the rate", m -> m.quoted.addFixing(JULY, 0.013));
        told("evaluation date", m -> settings.setEvaluationDate(TODAY.add(1)));
        told("nominal curve", m -> m.rate.setValue(0.02));
        told("volatility", m -> m.vol.setValue(0.25));
        told("another pricer", m -> { });
        told("another volatility of the pricers", m -> { });
        told(VOLATILITY_BEFORE, m -> m.vol.setValue(0.25));
        check.assertNoDifference();
    }

    private void optionlets(final String name, final InflationCoupon coupon, final InflationCouponPricer pricer) {
        coupon.setPricer(pricer);
        coupon.rate();
        pricer.initialize(coupon);
        final JSONArray expected = REFERENCE.getCase("optionlets: " + name).expectedArray();
        for (int i = 0; i < STRIKES.length; ++i) {
            final double k = STRIKES[i];
            check.values(name + ", strike " + k, expected.get(i), () -> new double[] {pricer.capletRate(k),
                    pricer.floorletRate(k), pricer.capletPrice(k), pricer.floorletPrice(k)});
        }
    }

    @Test
    public void optionletsMatchCpp() {
        final Market m = new Market();
        for (final int start : new int[] {2013, 2014, 2015, 2018}) {
            optionlets("black " + start, m.yoy(start),
                    new BlackYoYInflationCouponPricer(Market.yoyVol(m.vol), m.nominal));
            optionlets("displaced " + start, m.yoy(start, -0.5),
                    new UnitDisplacedBlackYoYInflationCouponPricer(Market.yoyVol(m.vol), m.nominal));
            optionlets("bachelier " + start, m.yoy(start, 2.0),
                    new BachelierYoYInflationCouponPricer(Market.yoyVol(m.vol), m.nominal));
            optionlets("cpi " + start, m.cpi(start), new Plain(Market.cpiVol(m.vol), m.nominal));
        }
        check.assertNoDifference();
    }

    @Test
    public void cappedAndFlooredCouponsMatchCpp() {
        final Market m = new Market();
        Map.of("capped", 1.0, "capped, negative gearing", -1.0).forEach((name, gearing) -> {
            final CappedFlooredYoYInflationCoupon c = m.capped(2016, 0.017, 0.012, gearing);
            c.setPricer(new BachelierYoYInflationCouponPricer(Market.yoyVol(m.vol), m.nominal));
            check.values(name, REFERENCE.getCase(name).expectedRaw(), () -> new double[] {c.rate(), c.cap(), c.floor(),
                    c.effectiveCap(), c.effectiveFloor()});
        });
        check.assertNoDifference();
    }

    /** The periods at both ends of the schedule are not regular. */
    private static CPILeg leg(final Market m, final Period tenor) {
        final List<Date> dates = List.of(new Date(16, Month.December, 2015), NEXT_YEAR,
                new Date(18, Month.September, 2017), new Date(16, Month.February, 2018));
        return new CPILeg(new Schedule(dates, new Target(), FOLLOWING, null, tenor, null, null,
                Arrays.asList(false, true, false)), m.level, 100.0, LAG).withNotionals(1000.0).withFixedRates(0.02);
    }

    @Test
    public void legDatesMatchCpp() {
        final Market m = new Market();
        final Period year = new Period(1, TimeUnit.Years);
        final Map<String, Supplier<CPILeg>> legs = Map.of(
                "no ex-coupon period", () -> leg(m, year),
                "empty ex-coupon period", () -> leg(m, year).withExCouponPeriod(new Period(), new Target(),
                        BusinessDayConvention.Preceding),
                "ex-coupon period", () -> leg(m, year).withExCouponPeriod(new Period(5, TimeUnit.Days), new Target(),
                        BusinessDayConvention.Preceding),
                "ex-coupon months", () -> leg(m, year).withExCouponPeriod(new Period(1, TimeUnit.Months), new Target(),
                        BusinessDayConvention.Unadjusted, true));
        legs.forEach((name, leg) -> check.same(name, REFERENCE.getCase("leg: " + name).expectedArray().toString(),
                () -> {
                    final JSONArray actual = new JSONArray();
                    for (final CashFlow flow : leg.get().Leg()) {
                        if (flow instanceof final Coupon c) {
                            actual.put(new JSONArray(List.of(c.date().serialNumber(),
                                    c.referencePeriodStart().serialNumber(), c.referencePeriodEnd().serialNumber(),
                                    c.exCouponDate().serialNumber())));
                        }
                    }
                    return actual.toString();
                }));
        check.assertNoDifference();
    }

    private void refused(final String name, final Runnable what) {
        check.error(name, REFERENCE.getCase("refused: " + name).expectedString(), what);
    }

    private static void caplet(final InflationCoupon coupon, final InflationCouponPricer pricer) {
        pricer.initialize(coupon);
        pricer.capletPrice(0.02);
    }

    private static void floorlet(final InflationCoupon coupon, final InflationCouponPricer pricer) {
        pricer.initialize(coupon);
        pricer.floorletRate(0.02);
    }

    @Test
    public void refusalsMatchCpp() {
        final Market m = new Market();
        refused("coupon without pricer", () -> m.yoy(2015).rate());
        refused("no pricer", () -> m.yoy(2015).setPricer(null));
        refused("another kind of pricer", () -> m.yoy(2015).setPricer(new CPICouponPricer()));
        refused("another kind of coupon", () -> new YoYInflationCouponPricer().initialize(m.cpi(2015)));
        refused("capped coupon without pricer", () -> m.capped(2015, 0.02, 0.01, 1.0).rate());
        refused("cap below floor", () -> m.capped(2015, 0.01, 0.02, 1.0));
        refused("pricer of the leg for the coupon under a capped one", () -> {
            final CappedFlooredYoYInflationCoupon capped = new CappedFlooredYoYInflationCoupon(m.yoy(2015), 0.03);
            final Leg leg = new Leg();
            leg.add(capped);
            PricerSetter.setCouponPricer(leg, new YoYInflationCouponPricer(m.nominal));
            capped.rate();
        });
        refused("empty volatility of the yoy pricer", () -> new YoYInflationCouponPricer()
                .setCapletVolatility(new Handle<YoYOptionletVolatilitySurface>()));
        refused("empty volatility of the cpi pricer",
                () -> new CPICouponPricer().setCapletVolatility(new Handle<CPIVolatilitySurface>()));
        refused("yoy caplet without curve", () -> caplet(m.yoy(2015), new YoYInflationCouponPricer()));
        refused("yoy caplet without volatility",
                () -> caplet(m.yoy(2015), new BlackYoYInflationCouponPricer(m.nominal)));
        refused("yoy caplet without model",
                () -> floorlet(m.yoy(2015), new YoYInflationCouponPricer(Market.yoyVol(m.vol), m.nominal)));
        refused("cpi caplet without curve", () -> caplet(m.cpi(2015), new CPICouponPricer()));
        refused("cpi caplet without volatility", () -> floorlet(m.cpi(2015), new CPICouponPricer(m.nominal)));
        refused("cpi caplet without model",
                () -> floorlet(m.cpi(2015), new CPICouponPricer(Market.cpiVol(m.vol), m.nominal)));
        refused("schedule of a leg without tenor", () -> leg(m, null).Leg());
        check.assertNoDifference();
    }
}
