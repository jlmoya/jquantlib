/*
 Copyright (C) 2009 Ueli Hofstetter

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

/*
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2007 Cristina Duminuco

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.cashflow;

import org.jquantlib.QL;
// NOTE: qualify org.jquantlib.Settings explicitly to avoid name clash
// with the nested IborCoupon.Settings class (Phase 2x A.3).
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 *
 * @author Zahid Hussain
 *
 */
public class IborCoupon extends FloatingRateCoupon {

    private final IborIndex iborIndex_;
    private final Date fixingDate_;
    // set by the pricer, which knows whether the coupon is at par
    boolean cachedDataIsInitialized_;
    Date fixingValueDate_;
    Date fixingEndDate_;
    Date fixingMaturityDate_;
    double spanningTime_;
    double spanningTimeIndexMaturity_;

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index) {
        // gearing default constructor
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, 1.0);
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing) {
        // spread default constructor
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, 0.0);
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing, final double spread) {
        // refperiodStart, refperiod end default constructor
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, spread, new Date(), new Date());
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing, final double spread,
            final Date refPeriodStart, final Date refPeriodEnd) {
        // default daycounter constructor
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, spread, refPeriodStart, refPeriodEnd,
                new DayCounter());
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing, final double spread,
            final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter) {
        // default inArrears constructor
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, spread, refPeriodStart, refPeriodEnd,
                dayCounter, false);
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing, final double spread,
            final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter,
            final boolean isInArrears) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, spread, refPeriodStart,
                refPeriodEnd, dayCounter, isInArrears, new Date());
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing, final double spread,
            final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter,
            final boolean isInArrears, final Date exCouponDate) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, spread, refPeriodStart,
                refPeriodEnd, dayCounter, isInArrears, exCouponDate, BusinessDayConvention.Preceding);
    }

    public IborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final IborIndex index, final double gearing, final double spread,
            final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter,
            final boolean isInArrears, final Date exCouponDate, final BusinessDayConvention fixingConvention) {
        super(paymentDate, nominal, startDate, endDate, fixingDays, index, gearing, spread, refPeriodStart,
                refPeriodEnd, dayCounter, isInArrears, exCouponDate, fixingConvention);
        this.iborIndex_ = index;
        this.fixingDate_ = super.fixingDate();
    }

    public IborIndex iborIndex() {
        return iborIndex_;
    }

    @Override
    public Date fixingDate() {
        return fixingDate_.clone();
    }

    @Override
    public void setPricer(final FloatingRateCouponPricer pricer) {
        cachedDataIsInitialized_ = false;
        super.setPricer(pricer);
    }

    private void initializeCachedData() {
        if ( !(pricer_ instanceof final IborCouponPricer p) ) {
            throw new LibraryException("IborCoupon: pricer not set or not derived from IborCouponPricer");
        }
        p.initializeCachedData(this);
    }

    /**
     * Mirror of C++ {@code IborCoupon::hasFixed() const} (ql/cashflows/iborcoupon.cpp:93-108, v1.42.1).
     *
     * <p>Returns {@code true} iff the coupon's fixing date is strictly
     * before today, OR is equal to today AND either {@link org.jquantlib.Settings#isEnforcesTodaysHistoricFixings()} is
     * set, OR a historical fixing has already been stored for today.
     *
     * <p>Phase 5e.5b-CFC-d-111.
     */
    public boolean hasFixed() {
        final Date today = new org.jquantlib.Settings().evaluationDate();
        final Date fixingDate = fixingDate();
        if ( fixingDate.gt(today) ) {
            return false;
        }
        if ( fixingDate.lt(today) ) {
            return true;
        }
        // fixingDate == today
        if ( new org.jquantlib.Settings().isEnforcesTodaysHistoricFixings() ) {
            return true;
        }
        return index_.hasHistoricalFixing(fixingDate);
    }

    @Override
    public double indexFixing() {
        initializeCachedData();
        if ( hasFixed() ) {
            final double pastFixing = index_.pastFixing(fixingDate_);
            QL.require(pastFixing != Constants.NULL_REAL,
                    "Missing " + index_.name() + " fixing for " + fixingDate_);
            return pastFixing;
        }
        return iborIndex_.forecastFixing(fixingValueDate_, fixingEndDate_, spanningTime_);
    }

    /** Start of the deposit period underlying the index fixing. It needs an {@link IborCouponPricer}. */
    public Date fixingValueDate() {
        initializeCachedData();
        return fixingValueDate_.clone();
    }

    /** End of the deposit period underlying the index fixing. It needs an {@link IborCouponPricer}. */
    public Date fixingMaturityDate() {
        initializeCachedData();
        return fixingMaturityDate_.clone();
    }

    /**
     * End of the deposit period underlying the coupon fixing. For par coupons this can differ from
     * {@link #fixingMaturityDate()}: it is the value date of the fixing that follows the accrual end. It needs an
     * {@link IborCouponPricer}.
     */
    public Date fixingEndDate() {
        initializeCachedData();
        return fixingEndDate_.clone();
    }

    /** Period underlying the coupon fixing, as a year fraction. It needs an {@link IborCouponPricer}. */
    public /*@Time*/ double spanningTime() {
        initializeCachedData();
        return spanningTime_;
    }

    /** Period underlying the index fixing, as a year fraction. It needs an {@link IborCouponPricer}. */
    public /*@Time*/ double spanningTimeIndexMaturity() {
        initializeCachedData();
        return spanningTimeIndexMaturity_;
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< IborCoupon > v = (pv != null) ? pv.visitor(IborCoupon.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

    //
    // nested Settings class — mirrors C++ IborCoupon::Settings singleton
    // (cashflows/iborcoupon.hpp:110-133)
    //

    /**
     * Per-session settings for the {@link IborCoupon} class. Mirrors the C++ {@code IborCoupon::Settings} singleton.
     *
     * <p>The C++ default depends on the compile-time flag
     * {@code QL_USE_INDEXED_COUPON}. v1.42.1 ships with that flag NOT set, so {@code usingAtParCoupons_ = true} by
     * default. The value itself lives in {@link org.jquantlib.Settings#isUseIndexedCoupon()}.
     */
    public static final class Settings {

        private static volatile Settings instance = null;

        private Settings() {
        }

        public static Settings getInstance() {
            if ( instance == null ) {
                synchronized ( Settings.class ) {
                    if ( instance == null ) {
                        instance = new Settings();
                    }
                }
            }
            return instance;
        }

        /**
         * When called, IborCoupons are created as par coupons instead of indexed coupons. Mirrors C++
         * {@code IborCoupon::Settings::createAtParCoupons()}.
         */
        public void createAtParCoupons() {
            new org.jquantlib.Settings().setUseIndexedCoupon(false);
        }

        /**
         * When called, IborCoupons are created as indexed coupons instead of par coupons. Mirrors C++
         * {@code IborCoupon::Settings::createIndexedCoupons()}.
         */
        public void createIndexedCoupons() {
            new org.jquantlib.Settings().setUseIndexedCoupon(true);
        }

        /**
         * If true, IborCoupons are created as par coupons; otherwise indexed. The default (matching v1.42.1 without
         * QL_USE_INDEXED_COUPON) is {@code true}.
         *
         * <p>Mirrors C++
         * {@code IborCoupon::Settings::usingAtParCoupons() const}.
         */
        public boolean usingAtParCoupons() {
            return !new org.jquantlib.Settings().isUseIndexedCoupon();
        }
    }

}
