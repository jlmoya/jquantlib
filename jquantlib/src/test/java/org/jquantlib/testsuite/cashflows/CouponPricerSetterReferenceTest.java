/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.ArithmeticAveragedOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CappedFlooredCmsCoupon;
import org.jquantlib.cashflow.CappedFlooredCoupon;
import org.jquantlib.cashflow.CappedFlooredIborCoupon;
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
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.coupons.CappedFlooredCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.DigitalCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.LognormalCmsSpreadPricer;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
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
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Which pricer {@link CashFlows#setCouponPricer} accepts for which kind of coupon, against C++. Reference:
 * {@code migration-harness/cpp/probes/cashflows/coupon_pricer_setter_probe.cpp}.
 */
public class CouponPricerSetterReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("cashflows/coupon_pricer_setter");
    private static final Date TODAY = new Date(15, Month.January, 2024);
    private static final Date START = new Date(15, Month.July, 2024);
    private static final Date END = new Date(15, Month.January, 2025);
    private static final double NONE = Constants.NULL_REAL;

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final DayCounter dc = new Actual360();
    private final Map<String, CashFlow> coupons = new HashMap<>();
    private final Map<String, FloatingRateCouponPricer> pricers = new HashMap<>();
    private Handle<YieldTermStructure> curve;
    private IborIndex ibor;
    private SwapIndex cms;
    private SwapSpreadIndex spread;

    private IborCoupon iborCoupon() {
        return new IborCoupon(END, 100.0, START, END, 2, ibor);
    }

    private CmsCoupon cmsCoupon() {
        return new CmsCoupon(END, 100.0, START, END, 2, cms);
    }

    private CmsSpreadCoupon spreadCoupon() {
        return new CmsSpreadCoupon(END, 100.0, START, END, 2, spread);
    }

    private OvernightIndexedCoupon overnight(final RateAveraging.Type averaging) {
        return new OvernightIndexedCoupon(END, 100.0, START, END, new Eonia(curve), 1.0, 0.0, new Date(), new Date(),
                new DayCounter(), false, averaging, Constants.NULL_NATURAL, 0, false, false);
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, dc));
        ibor = new Euribor(new Period(6, TimeUnit.Months), curve);
        cms = new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve);
        spread = new SwapSpreadIndex("spread", cms, new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), curve));
        final Schedule resets = new Schedule(START, END, new Period(3, TimeUnit.Months), new Target(),
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);

        coupons.put("cashflow", new SimpleCashFlow(1.0, END));
        coupons.put("fixed", new FixedRateCoupon(END, 100.0, 0.02, dc, START, END, START, END));
        coupons.put("ibor", iborCoupon());
        coupons.put("ibor_capped",
                new CappedFlooredIborCoupon(END, 100.0, START, END, 2, ibor, 1.0, 0.0, 0.04, NONE));
        coupons.put("ibor_capped_direct", new CappedFlooredCoupon(iborCoupon(), 0.04, NONE));
        coupons.put("ibor_digital", new DigitalIborCoupon(iborCoupon()));
        coupons.put("cms", cmsCoupon());
        coupons.put("cms_capped", new CappedFlooredCmsCoupon(END, 100.0, START, END, 2, cms, 1.0, 0.0, 0.04, NONE));
        coupons.put("cms_capped_direct", new CappedFlooredCoupon(cmsCoupon(), 0.04, NONE));
        coupons.put("cms_digital", new DigitalCmsCoupon(cmsCoupon()));
        coupons.put("spread", spreadCoupon());
        coupons.put("spread_capped", new CappedFlooredCmsSpreadCoupon(END, 100.0, START, END, 2, spread, 1.0, 0.0,
                0.04, NONE, new Date(), new Date(), new DayCounter(), false));
        coupons.put("spread_capped_direct", new CappedFlooredCoupon(spreadCoupon(), 0.04, NONE));
        coupons.put("spread_digital", new DigitalCmsSpreadCoupon(spreadCoupon()));
        coupons.put("range_accrual", new RangeAccrualFloatersCoupon(END, 100.0, ibor, START, END, 2, dc, 1.0, 0.0,
                START, END, resets, 0.01, 0.05));
        coupons.put("multiple_resets", new MultipleResetsCoupon(END, 100.0, resets, 2,
                new Euribor(new Period(3, TimeUnit.Months), curve), 1.0, 0.0, 0.0, new Date(), new Date(),
                new DayCounter()));
        coupons.put("overnight", overnight(RateAveraging.Type.Compound));
        coupons.put("overnight_averaged", overnight(RateAveraging.Type.Simple));

        final CmsCouponPricer cmsPricer = new AnalyticHaganPricer(
                new Handle<SwaptionVolatilityStructure>(new ConstantSwaptionVolatility(TODAY, new Target(),
                        BusinessDayConvention.Following, 0.20, dc)),
                GFunctionFactory.YieldCurveModel.Standard, new Handle<Quote>(new SimpleQuote(0.01)));
        final FlatSmileSection smile = new FlatSmileSection(END, 0.20, dc, TODAY);
        pricers.put("ibor", new BlackIborCouponPricer());
        pricers.put("cms", cmsPricer);
        pricers.put("spread",
                new LognormalCmsSpreadPricer(cmsPricer, new Handle<Quote>(new SimpleQuote(0.5)), curve));
        pricers.put("range_accrual", new RangeAccrualPricerByBgm(0.5, smile, smile, false, false));
        pricers.put("multiple_resets", new CompoundingMultipleResetsPricer());
        pricers.put("overnight", new CompoundingOvernightIndexedCouponPricer());
        pricers.put("overnight_averaged", new ArithmeticAveragedOvernightIndexedCouponPricer());
    }

    @After
    public void restore() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void onlyTheRightPricerIsAccepted() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : REFERENCE.caseNames()) {
            if (name.equals("first_matching")) {
                continue;
            }
            final JSONObject errors = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            assertEquals(pricers.keySet(), errors.keySet());
            for (final String pricer : errors.keySet()) {
                final Leg leg = new Leg();
                leg.add(coupons.get(name));
                final Runnable set = () -> CashFlows.setCouponPricer(leg, pricers.get(pricer));
                final String what = name + " with pricer " + pricer;
                if (errors.getString(pricer).isEmpty()) {
                    check.same(what, true, () -> {
                        set.run();
                        return !(leg.get(0) instanceof FloatingRateCoupon)
                                || ((FloatingRateCoupon) leg.get(0)).pricer() == pricers.get(pricer);
                    });
                } else {
                    check.error(what, errors.get(pricer), set);
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void eachCouponTakesTheFirstPricerThatFits() {
        final Leg leg = new Leg();
        leg.add(coupons.get("cashflow"));
        leg.add(iborCoupon());
        leg.add(overnight(RateAveraging.Type.Simple));
        leg.add(cmsCoupon());
        CashFlows.setCouponPricers(leg, pricers.get("overnight"), pricers.get("overnight_averaged"),
                pricers.get("ibor"));
        final JSONArray taken = (JSONArray) REFERENCE.getCase("first_matching").expectedRaw();
        for (int i = 1; i < leg.size(); ++i) {
            final FloatingRateCouponPricer pricer = ((FloatingRateCoupon) leg.get(i)).pricer();
            assertEquals("cash flow " + i, taken.getString(i - 1).isEmpty() ? null : pricers.get(taken.getString(i - 1)),
                    pricer);
        }
    }
}
