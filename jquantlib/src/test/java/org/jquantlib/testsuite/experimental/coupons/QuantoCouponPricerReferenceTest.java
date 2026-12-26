/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.coupons;

import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CappedFlooredIborCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.coupons.BlackIborQuantoCouponPricer;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Ibor coupons with a quanto adjustment, and the fixing given by the caller, also when it is not a number. Reference:
 * {@code migration-harness/cpp/probes/experimental/coupons/quanto_coupon_pricer_probe.cpp}.
 */
public class QuantoCouponPricerReferenceTest {

    private final Calendar target = new Target();
    private final ReferenceReader reference = ReferenceReader.load("experimental/coupons/quanto_coupon_pricer");
    private final ReferenceCheck check = new ReferenceCheck();

    private Date savedDate;
    private IborIndex index;
    private BlackIborQuantoCouponPricer pricer;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate();
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        index = new Euribor(new Period(6, TimeUnit.Months), new Handle<YieldTermStructure>(
                new FlatForward(today, 0.03, new Actual365Fixed())));
        index.addFixing(new Date(1, Month.September, 2015), 0.031);
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    private void compare(final String what, final Object cpp, final DoubleSupplier calculated) {
        if ("nan".equals(cpp)) {
            check.same(what, "NaN", () -> String.valueOf(calculated.getAsDouble()));
        } else if (cpp instanceof String) {
            check.error(what, cpp, calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    private void coupon(final JSONObject cpp, final String what, final Date start, final boolean inArrears) {
        final Date end = target.advance(start, new Period(6, TimeUnit.Months),
                BusinessDayConvention.ModifiedFollowing);
        final IborCoupon plain = new IborCoupon(end, 100.0, start, end, 2, index, 1.2, 0.001, new Date(), new Date(),
                new Actual360(), inArrears);
        final CappedFlooredIborCoupon collared = new CappedFlooredIborCoupon(end, 100.0, start, end, 2, index, 1.2,
                0.001, 0.045, 0.025, new Date(), new Date(), new Actual360(), inArrears);
        plain.setPricer(pricer);
        collared.setPricer(pricer);
        compare(what + ", rate", cpp.get(what + ", rate"), plain::rate);
        compare(what + ", collared rate", cpp.get(what + ", collared rate"), collared::rate);
        pricer.initialize(plain);
        final String name = what + ", adjusted fixing";
        compare(name, cpp.get(name), pricer::adjustedFixing);
        compare(name + " of 0.05", cpp.get(name + " of 0.05"), () -> pricer.adjustedFixing(0.05));
        compare(name + " of nan", cpp.get(name + " of nan"), () -> pricer.adjustedFixing(Double.NaN));
    }

    private void coupons(final String name, final VolatilityType type, final double volatility, final double shift) {
        final Date today = new Settings().evaluationDate();
        final SimpleQuote correlation = new SimpleQuote(0.4);
        pricer = new BlackIborQuantoCouponPricer(
                new Handle<BlackVolTermStructure>(new BlackConstantVol(today, target, 0.15, new Actual365Fixed())),
                new Handle<Quote>(correlation),
                new Handle<OptionletVolatilityStructure>(new ConstantOptionletVolatility(today, target,
                        BusinessDayConvention.Following, volatility, new Actual365Fixed(), type, shift)));
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final Date later = new Date(20, Month.September, 2017);
        coupon(cpp, "future", later, false);
        coupon(cpp, "in arrears", later, true);
        coupon(cpp, "fixed", new Date(3, Month.September, 2015), false);
        correlation.setValue(-0.3);
        coupon(cpp, "other correlation", later, false);
        check.assertNoDifference();
    }

    @Test
    public void lognormalVolatility() {
        coupons("lognormal", VolatilityType.ShiftedLognormal, 0.25, 0.0);
    }

    @Test
    public void shiftedVolatility() {
        coupons("shifted", VolatilityType.ShiftedLognormal, 0.2, 0.02);
    }

    @Test
    public void normalVolatility() {
        coupons("normal", VolatilityType.Normal, 0.008, 0.0);
    }
}
