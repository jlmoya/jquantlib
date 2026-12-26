/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CPILeg;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.MarketQuotedOptionPricer;
import org.jquantlib.cashflow.MultipleResetsCoupon;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RangeAccrualFloatersCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.TimeBasket;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.DateCopies;
import org.jquantlib.testsuite.util.DateCopies.Given;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

/** Coupons, legs and baskets own their dates, as in C++ where a date is a value. */
public class CashFlowDatesTest {

    private Handle<YieldTermStructure> curve;
    private IborIndex euribor;
    private Estr estr;

    @Before
    public void setUp() {
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        curve = new Handle<YieldTermStructure>(new FlatForward(today.clone(), 0.02, new Actual365Fixed()));
        euribor = new Euribor6M(curve);
        estr = new Estr(curve);
    }

    private static Schedule schedule(final Given given) {
        return new Schedule(List.of(given.day(12), given.day(103), given.day(194)));
    }

    @Test
    public void coupons() {
        final DateCopies copies = new DateCopies();
        copies.check("FixedRateCoupon", given -> new FixedRateCoupon(given.day(200), 100.0, 0.02, new Actual360(),
                given.day(12), given.day(194), given.day(10), given.day(195), given.day(190)));
        copies.check("IborCoupon", given -> {
            final IborCoupon coupon = new IborCoupon(given.day(200), 100.0, given.day(12), given.day(194), 2, euribor);
            coupon.setPricer(new BlackIborCouponPricer());
            return coupon;
        });
        copies.check("OvernightIndexedCoupon", given -> new OvernightIndexedCoupon(given.day(200), 100.0,
                given.day(12), given.day(194), estr, 1.0, 0.0, given.day(12), given.day(194), new Actual360(), false,
                RateAveraging.Type.Compound, 2, 0, false, false, given.day(19), given.day(187)));
        copies.check("MultipleResetsCoupon",
                given -> new MultipleResetsCoupon(given.day(200), 100.0, schedule(given), 0, euribor));
        copies.check("RangeAccrualFloatersCoupon", given -> new RangeAccrualFloatersCoupon(given.day(200), 100.0,
                euribor, given.day(12), given.day(194), 2, new Actual360(), 1.0, 0.0, given.day(12), given.day(194),
                schedule(given), 0.01, 0.03));
        copies.assertAllOwned();
    }

    @Test
    public void legs() {
        final DateCopies copies = new DateCopies();
        copies.check("CPILeg", given -> new CPILeg(schedule(new Given()), new UKRPI(), 250.0,
                new Period(3, TimeUnit.Months)).withBaseDate(given.day(-90)));
        copies.check("OvernightLeg",
                given -> new OvernightLeg(schedule(new Given()), estr)
                        .withPaymentDates(List.of(given.day(105), given.day(196))));
        copies.assertAllOwned();
    }

    @Test
    public void optionPricer() {
        final DateCopies copies = new DateCopies();
        copies.check("MarketQuotedOptionPricer", given -> new MarketQuotedOptionPricer(0.02, given.day(365),
                new Period(10, TimeUnit.Years), new ConstantSwaptionVolatility(0, new Target(),
                        BusinessDayConvention.ModifiedFollowing, 0.2, new Actual365Fixed())));
        copies.assertAllOwned();
    }

    @Test
    public void basketEntriesProtectKeysAndKeepValuesLive() {
        final Given given = new Given();
        final TimeBasket basket = new TimeBasket(List.of(given.day(0), given.day(1)), List.of(1.0, 2.0));
        final var first = basket.entries().iterator().next();
        final var last = basket.reverseEntries().iterator().next();
        first.getKey().addAssign(10);
        last.getKey().subAssign(10);
        assertEquals(given.day(0), first.getKey());
        assertEquals(given.day(1), last.getKey());
        assertEquals(1.0, first.setValue(3.0), 0.0);
        assertEquals(2.0, last.setValue(4.0), 0.0);
        assertEquals(3.0, basket.get(given.day(0)), 0.0);
        assertEquals(4.0, basket.get(given.day(1)), 0.0);
        basket.set(given.day(1), 5.0);
        assertEquals(5.0, last.getValue(), 0.0);
    }

    @Test
    public void timeBasket() {
        final Date d = new Given().day(0);
        final TimeBasket basket = new TimeBasket(List.of(d), List.of(1.0));
        d.addAssign(1);
        basket.set(d, 2.0);
        d.addAssign(1);
        assertEquals(2, basket.size());
        assertEquals(1.0, basket.get(new Given().day(0)), 0.0);
        assertEquals(2.0, basket.get(new Given().day(1)), 0.0);

        final TimeBasket rebinned = basket.rebin(List.of(d));
        d.addAssign(1);
        assertEquals(3.0, rebinned.get(new Given().day(2)), 0.0);
    }
}
