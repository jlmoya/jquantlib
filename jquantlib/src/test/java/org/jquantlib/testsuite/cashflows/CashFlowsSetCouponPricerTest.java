/*
 Copyright (C) 2026 JQuantLib migration contributors.

 Tests for the setCouponPricer and setCouponPricers functions of
 ql/cashflows/couponpricer.{hpp,cpp}.
*/
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.AverageBMACoupon;
import org.jquantlib.cashflow.BlackAveragingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.BlackCompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.CappedFlooredCmsCoupon;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CappedFlooredIborCoupon;
import org.jquantlib.cashflow.CappedFlooredOvernightIndexedCoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.CmsCouponPricer;
import org.jquantlib.cashflow.CompoundingMultipleResetsPricer;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.DigitalCmsCoupon;
import org.jquantlib.cashflow.DigitalIborCoupon;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RangeAccrualFloatersCoupon;
import org.jquantlib.cashflow.RangeAccrualPricerByBgm;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.Redemption;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.coupons.CappedFlooredCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.DigitalCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.LognormalCmsSpreadPricer;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Tests for {@link CashFlows#setCouponPricer} and {@link CashFlows#setCouponPricers}.
 */
public class CashFlowsSetCouponPricerTest {

    private static final double NOMINAL = 100.0;
    private static final double CAP = 0.06;
    private static final double FLOOR = 0.02;

    private final Date today = new Date(24, Month.April, 2007);
    private final Date start = new Date(24, Month.April, 2008);
    private final Date end = new Date(24, Month.April, 2009);
    private final Handle<YieldTermStructure> curve =
            new Handle<YieldTermStructure>(new FlatForward(today, 0.05, new Actual365Fixed()));
    private final IborIndex euribor = new Euribor6M(curve);
    private final SwapIndex swap10 = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
    private final SwapIndex swap2 = new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), curve);
    private final SwapSpreadIndex spreadIndex = new SwapSpreadIndex("CMS10Y-2Y", swap10, swap2);

    /** Every kind of coupon takes the pricers that C++ accepts for it and refuses the others. */
    @Test
    public void testAcceptedPricers() {
        new Settings().setEvaluationDate(today);
        final ReferenceReader reference = ReferenceReader.load("cashflows/pricer_setter");
        final Map<String, FloatingRateCouponPricer> pricers = pricers();
        for (final Map.Entry<String, CashFlow> flow : cashFlows().entrySet()) {
            final JSONArray accepted = ((JSONObject) reference.getCase(flow.getKey()).expectedRaw())
                    .getJSONArray("accepted");
            int i = 0;
            for (final Map.Entry<String, FloatingRateCouponPricer> pricer : pricers.entrySet()) {
                final Leg leg = new Leg();
                leg.add(flow.getValue());
                String actual;
                try {
                    CashFlows.setCouponPricer(leg, pricer.getValue());
                    actual = "yes";
                    if (flow.getValue() instanceof final FloatingRateCoupon coupon) {
                        assertSame(flow.getKey(), pricer.getValue(), coupon.pricer());
                    }
                } catch (final LibraryException e) {
                    actual = "no";
                }
                assertEquals(flow.getKey() + " with " + pricer.getKey(), accepted.getString(i++), actual);
            }
        }
    }

    /** With pricers of several kinds a coupon takes the first one that fits, and keeps its own if none does. */
    @Test
    public void testFirstMatchingPricer() {
        new Settings().setEvaluationDate(today);
        final Map<String, FloatingRateCouponPricer> pricers = pricers();
        final Leg leg = new Leg();
        leg.addAll(Arrays.asList(ibor(), cms(), cmsSpread(), overnight(RateAveraging.Type.Compound)));
        pricers.put("own", ((FloatingRateCoupon) leg.get(3)).pricer());

        CashFlows.setCouponPricers(leg, pricers.get("blackIbor"), pricers.get("analyticHagan"),
                pricers.get("lognormalCmsSpread"));

        final JSONArray used = ((JSONObject) ReferenceReader.load("cashflows/pricer_setter").getCase("firstMatching")
                .expectedRaw()).getJSONArray("used");
        for (int i = 0; i < leg.size(); i++) {
            assertSame("coupon " + i, pricers.get(used.getString(i)), ((FloatingRateCoupon) leg.get(i)).pricer());
        }
    }

    private Map<String, FloatingRateCouponPricer> pricers() {
        final SwaptionVolatilityStructure swaptionVol = new ConstantSwaptionVolatility(today, new NullCalendar(),
                BusinessDayConvention.Following, 0.2, new Actual365Fixed());
        final CmsCouponPricer cmsPricer = new AnalyticHaganPricer(
                new Handle<SwaptionVolatilityStructure>(swaptionVol), GFunctionFactory.YieldCurveModel.Standard,
                new Handle<Quote>(new SimpleQuote(0.01)));
        final SmileSection smile = new FlatSmileSection(start, 0.2, new Actual365Fixed(), new Date());

        final Map<String, FloatingRateCouponPricer> pricers = new LinkedHashMap<>();
        pricers.put("blackIbor", new BlackIborCouponPricer());
        pricers.put("analyticHagan", cmsPricer);
        pricers.put("lognormalCmsSpread",
                new LognormalCmsSpreadPricer(cmsPricer, new Handle<Quote>(new SimpleQuote(0.6)), curve));
        pricers.put("compoundingOvernight", new CompoundingOvernightIndexedCouponPricer());
        pricers.put("averagingOvernight", new ArithmeticAveragedOvernightIndexedCouponPricer());
        pricers.put("blackCompoundingOvernight", new BlackCompoundingOvernightIndexedCouponPricer());
        pricers.put("blackAveragingOvernight", new BlackAveragingOvernightIndexedCouponPricer());
        pricers.put("rangeAccrualByBgm", new RangeAccrualPricerByBgm(0.5, smile, smile, false, false));
        pricers.put("compoundingResets", new CompoundingMultipleResetsPricer());
        return pricers;
    }

    private Map<String, CashFlow> cashFlows() {
        final Date none = new Date();
        final DayCounter act360 = new Actual360();
        final Map<String, CashFlow> flows = new LinkedHashMap<>();
        flows.put("redemption", new Redemption(100.0, end));
        flows.put("fixed", new FixedRateCoupon(end, NOMINAL, 0.04, act360, start, end));
        flows.put("bma", new AverageBMACoupon(end, NOMINAL, start, end, new BMAIndex(curve), 1.0, 0.0, none, none,
                new DayCounter()));
        flows.put("ibor", ibor());
        flows.put("cappedFlooredIbor",
                new CappedFlooredIborCoupon(end, NOMINAL, start, end, 2, euribor, 1.0, 0.0, CAP, FLOOR));
        flows.put("cappedFlooredOverIbor", new CappedFlooredCoupon(ibor(), CAP, FLOOR));
        flows.put("digitalIbor", new DigitalIborCoupon(ibor()));
        flows.put("cms", cms());
        flows.put("cappedFlooredCms",
                new CappedFlooredCmsCoupon(end, NOMINAL, start, end, 2, swap10, 1.0, 0.0, CAP, FLOOR));
        flows.put("cappedFlooredOverCms", new CappedFlooredCoupon(cms(), CAP, FLOOR));
        flows.put("digitalCms", new DigitalCmsCoupon(cms()));
        flows.put("cmsSpread", cmsSpread());
        flows.put("cappedFlooredCmsSpread", new CappedFlooredCmsSpreadCoupon(end, NOMINAL, start, end, 2, spreadIndex,
                1.0, 0.0, CAP, FLOOR, none, none, new DayCounter(), false));
        flows.put("cappedFlooredOverCmsSpread", new CappedFlooredCoupon(cmsSpread(), CAP, FLOOR));
        flows.put("digitalCmsSpread", new DigitalCmsSpreadCoupon(cmsSpread()));
        for (final RateAveraging.Type averaging : RateAveraging.Type.values()) {
            flows.put("overnight" + averaging, overnight(averaging));
            flows.put("cappedFlooredOvernight" + averaging,
                    new CappedFlooredOvernightIndexedCoupon(overnight(averaging), CAP, FLOOR));
        }
        flows.put("rangeAccrual", new RangeAccrualFloatersCoupon(end, NOMINAL, euribor, start, end, 2, act360, 1.0,
                0.0, none, none, schedule(1), 0.0, 0.1));
        flows.put("multipleResets", new MultipleResetsCoupon(end, NOMINAL, schedule(6), 2, euribor, 1.0, 0.0, 0.0,
                none, none, new DayCounter()));
        return flows;
    }

    private IborCoupon ibor() {
        return new IborCoupon(end, NOMINAL, start, end, 2, euribor);
    }

    private CmsCoupon cms() {
        return new CmsCoupon(end, NOMINAL, start, end, 2, swap10);
    }

    private CmsSpreadCoupon cmsSpread() {
        return new CmsSpreadCoupon(end, NOMINAL, start, end, 2, spreadIndex);
    }

    private OvernightIndexedCoupon overnight(final RateAveraging.Type averaging) {
        return new OvernightIndexedCoupon(end, NOMINAL, start, end, new Estr(curve), 1.0, 0.0, new Date(), new Date(),
                new DayCounter(), false, averaging, Constants.NULL_NATURAL, 0, false, false);
    }

    private Schedule schedule(final int months) {
        return new Schedule(start, end, new Period(months, TimeUnit.Months), new Target(),
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Forward,
                false);
    }

    @Test
    public void setCouponPricer_emptyLeg_isNoOp() {
        // Mirrors C++: setCouponPricer over empty leg loops zero times,
        // does not throw.
        final Leg leg = new Leg();
        CashFlows.setCouponPricer(leg, new BlackIborCouponPricer());
    }

    @Test
    public void setCouponPricer_nonCouponLeg_isNoOp() {
        // SimpleCashFlow is not a coupon; PricerSetter visits it but
        // SimpleCashFlowVisitor performs no work (matches C++
        // PricerSetter::visit(CashFlow&)).
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(100.0, new Date(15, org.jquantlib.time.Month.January, 2030)));
        CashFlows.setCouponPricer(leg, new BlackIborCouponPricer());
    }

    @Test(expected = Exception.class)
    public void setCouponPricers_emptyLeg_throws() {
        // Mirrors C++ setCouponPricers QL_REQUIRE(nCashFlows>0, "no cashflows").
        CashFlows.setCouponPricers(new Leg(),
                Collections.<FloatingRateCouponPricer>singletonList(new BlackIborCouponPricer()));
    }

    @Test(expected = Exception.class)
    public void setCouponPricers_morePricersThanCoupons_throws() {
        // Mirrors C++ setCouponPricers QL_REQUIRE(nCashFlows >= nPricers, ...).
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(100.0, new Date(15, org.jquantlib.time.Month.January, 2030)));
        CashFlows.setCouponPricers(leg, Arrays.<FloatingRateCouponPricer>asList(
                new BlackIborCouponPricer(),
                new BlackIborCouponPricer(),
                new BlackIborCouponPricer()));
    }

    @Test
    public void setCouponPricers_fewerPricersThanCoupons_reusesLast() {
        // Mirrors C++ behaviour: trailing coupons get pricers[size-1].
        // Here the coupons are SimpleCashFlows so no actual pricer
        // assignment happens, but the loop completes without throwing
        // (covers the i >= nPricers branch).
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(100.0, new Date(15, org.jquantlib.time.Month.January, 2030)));
        leg.add(new SimpleCashFlow(100.0, new Date(15, org.jquantlib.time.Month.January, 2031)));
        leg.add(new SimpleCashFlow(100.0, new Date(15, org.jquantlib.time.Month.January, 2032)));
        try {
            CashFlows.setCouponPricers(leg, Collections.<FloatingRateCouponPricer>singletonList(
                    new BlackIborCouponPricer()));
        } catch (final Exception e) {
            fail("trailing-coupon reuse should not throw: " + e.getMessage());
        }
    }
}
