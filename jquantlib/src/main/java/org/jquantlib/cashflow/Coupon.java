/*
 Copyright (C) 2009 Ueli Hofstetter
 Copyright (C) 2009 Daniel Kong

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

package org.jquantlib.cashflow;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.time.Date;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Coupon accruing over a fixed period
 * <p>
 * This class implements part of the CashFlow interface but it is still abstract and provides derived classes with
 * methods for accrual period calculations.
 *
 * @author Ueli Hofstetter
 * @author Daniel Kong
 */
public abstract class Coupon extends CashFlow {

    //
    // protected fields
    //

    protected double nominal;
    protected Date paymentDate_;
    protected Date accrualStartDate_;
    protected Date accrualEndDate_;
    protected Date refPeriodStart_;
    protected Date refPeriodEnd_;
    /**
     * Mirror of C++ {@code Coupon::exCouponDate_} (ql/cashflows/coupon.hpp:93). Null/default-construed {@link Date} =
     * "no ex-coupon date". Phase 5e.5b-CFC-d-93.
     */
    protected Date exCouponDate_;

    //
    // public constructors
    //

    public Coupon(final Date paymentDate, final double nominal, final Date accrualStartDate,
            final Date accrualEndDate) {
        this(paymentDate, nominal, accrualStartDate, accrualEndDate, new Date(), new Date(), new Date());
    }

    public Coupon(final Date paymentDate, final double nominal, final Date accrualStartDate, final Date accrualEndDate,
            final Date refPeriodStart, final Date refPeriodEnd) {
        this(paymentDate, nominal, accrualStartDate, accrualEndDate, refPeriodStart, refPeriodEnd, new Date());
    }

    /**
     * Mirror of C++
     * {@code Coupon::Coupon(paymentDate, nominal, accrualStartDate, accrualEndDate, refPeriodStart, refPeriodEnd,
     * exCouponDate)} (ql/cashflows/coupon.cpp:27-42). Phase 5e.5b-CFC-d-93.
     */
    public Coupon(final Date paymentDate, final double nominal, final Date accrualStartDate, final Date accrualEndDate,
            final Date refPeriodStart, final Date refPeriodEnd, final Date exCouponDate) {
        this.nominal = nominal;
        this.paymentDate_ = paymentDate.clone();
        this.accrualStartDate_ = accrualStartDate.clone();
        this.accrualEndDate_ = accrualEndDate.clone();
        this.refPeriodStart_ = (refPeriodStart.isNull() ? accrualStartDate : refPeriodStart).clone();
        this.refPeriodEnd_ = (refPeriodEnd.isNull() ? accrualEndDate : refPeriodEnd).clone();
        this.exCouponDate_ = exCouponDate == null ? new Date() : exCouponDate.clone();
    }

    //
    // public abstract methods
    //

    public abstract /*Rate*/ double rate();

    public abstract DayCounter dayCounter();

    public abstract double accruedAmount(final Date date);

    //
    // public methods
    //

    public double nominal() {
        return nominal;
    }

    public Date accrualStartDate() {
        return accrualStartDate_.clone();
    }

    public Date accrualEndDate() {
        return accrualEndDate_.clone();
    }

    public Date referencePeriodStart() {
        return refPeriodStart_.clone();
    }

    public Date referencePeriodEnd() {
        return refPeriodEnd_.clone();
    }

    public double accrualPeriod() {
        return dayCounter().yearFraction(accrualStartDate_, accrualEndDate_, refPeriodStart_, refPeriodEnd_);
    }

    public long accrualDays() {
        return dayCounter().dayCount(accrualStartDate_, accrualEndDate_);
    }

    /**
     * Accrual period from the accrual start date to {@code d}, or (negative) from {@code d} to the accrual end date when
     * the coupon is trading ex-coupon on {@code d}.
     * <p>
     * Mirror of C++ {@code Coupon::accruedPeriod(const Date&)} (ql/cashflows/coupon.cpp:57-70).
     */
    public double accruedPeriod(final Date d) {
        if ( d.le(accrualStartDate_) || d.gt(paymentDate_) ) {
            return 0.0;
        } else if ( tradingExCoupon(d) ) {
            return -dayCounter().yearFraction(d, Date.max(d, accrualEndDate_), refPeriodStart_, refPeriodEnd_);
        } else {
            return dayCounter().yearFraction(accrualStartDate_, Date.min(d, accrualEndDate_), refPeriodStart_,
                    refPeriodEnd_);
        }
    }

    /**
     * Accrued days up to {@code d}. Mirror of C++ {@code Coupon::accruedDays(const Date&)}
     * (ql/cashflows/coupon.cpp:72-79).
     */
    public long accruedDays(final Date d) {
        if ( d.le(accrualStartDate_) || d.gt(paymentDate_) ) {
            return 0;
        }
        return dayCounter().dayCount(accrualStartDate_, Date.min(d, accrualEndDate_));
    }

    /**
     * Mirror of C++ {@code Coupon::exCouponDate()} (ql/cashflows/coupon.hpp:57). Overrides
     * {@link CashFlow#exCouponDate()} to return the configured ex-coupon date. Returns a default-construed (null)
     * {@link Date} when no ex-coupon date is set. Phase 5e.5b-CFC-d-93.
     */
    @Override
    public Date exCouponDate() {
        return exCouponDate_.clone();
    }

    //
    // implements Event
    //

    @Override
    public Date date() {
        return paymentDate_.clone();
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< Coupon > v = (pv != null) ? pv.visitor(Coupon.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

}
