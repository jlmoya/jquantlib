/*
 Copyright (C) 2008 Srinivas Hasti
 Copyright (C) 2010 Neel Sheyal
 This source code is release under the BSD License.
 
 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 
 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Fixed-coupon bond helper for curve bootstrap.
 * <p>
 * WARNING: This class assumes that the reference date does not change between calls of setTermStructure()
 *
 * @author Srinivas Hasti
 * @author Neel Sheyal
 * @category instruments
 */
public class FixedRateBondHelper extends BondHelper {

    //
    // public constructors: the ones with fewer arguments use the default values of C++
    //

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, BusinessDayConvention.Following);
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, 100.0);
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption,
                new Date());
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption, issueDate,
                new Calendar());
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate, final Calendar paymentCalendar) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption, issueDate,
                paymentCalendar, new Period());
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption, issueDate,
                paymentCalendar, exCouponPeriod, new Calendar());
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption, issueDate,
                paymentCalendar, exCouponPeriod, exCouponCalendar, BusinessDayConvention.Unadjusted);
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption, issueDate,
                paymentCalendar, exCouponPeriod, exCouponCalendar, exCouponConvention, false);
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth) {
        this(price, settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention, redemption, issueDate,
                paymentCalendar, exCouponPeriod, exCouponCalendar, exCouponConvention, exCouponEndOfMonth,
                Bond.Price.Type.Clean);
    }

    public FixedRateBondHelper(final Handle< Quote > price, final /* Natural */ int settlementDays,
            final /* Real */ double faceAmount, final Schedule schedule, final /* Rate */ double[] coupons,
            final DayCounter dayCounter, final BusinessDayConvention paymentConvention,
            final /* Real */ double redemption, final Date issueDate, final Calendar paymentCalendar,
            final Period exCouponPeriod, final Calendar exCouponCalendar,
            final BusinessDayConvention exCouponConvention, final boolean exCouponEndOfMonth,
            final Bond.Price.Type priceType) {
        super(price, new FixedRateBond(settlementDays, faceAmount, schedule, coupons, dayCounter, paymentConvention,
                redemption, issueDate, paymentCalendar, exCouponPeriod, exCouponCalendar, exCouponConvention,
                exCouponEndOfMonth), priceType);
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< FixedRateBondHelper > v = (pv != null) ? pv.visitor(FixedRateBondHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

}
