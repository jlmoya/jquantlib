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

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeUnit;

import static org.jquantlib.util.DataFormatters.number;

public abstract class IborCouponPricer extends FloatingRateCouponPricer {

    protected IborCoupon coupon_;
    protected IborIndex index_;
    protected Date fixingDate_;
    protected double gearing_;
    protected double spread_;
    protected double accrualPeriod_;
    protected Date fixingValueDate_;
    protected Date fixingMaturityDate_;
    protected double spanningTime_;
    protected double spanningTimeIndexMaturity_;

    private Handle< OptionletVolatilityStructure > capletVol_;
    private final boolean useIndexedCoupon_;

    public IborCouponPricer(final Handle< OptionletVolatilityStructure > capletVol) {
        this(capletVol, null);
    }

    public IborCouponPricer() {
        this(new Handle< OptionletVolatilityStructure >());
    }

    /**
     * @param useIndexedCoupon whether the coupons forecast the index over its own tenor rather than over the coupon's
     *                         period; {@code null} takes what {@link IborCoupon.Settings} says now
     */
    public IborCouponPricer(final Handle< OptionletVolatilityStructure > capletVol, final Boolean useIndexedCoupon) {
        this.capletVol_ = capletVol;
        this.useIndexedCoupon_ = useIndexedCoupon != null
                ? useIndexedCoupon : !IborCoupon.Settings.getInstance().usingAtParCoupons();
        this.capletVol_.addObserver(this);
    }

    public boolean useIndexedCoupon() {
        return useIndexedCoupon_;
    }

    public Handle< OptionletVolatilityStructure > capletVolatility() {
        return capletVol_;
    }

    public void setCapletVolatility(final Handle< OptionletVolatilityStructure > capletVol) {
        this.capletVol_.deleteObserver(this);
        this.capletVol_ = capletVol;
        this.capletVol_.addObserver(this);
        update();
    }

    public void setCapletVolatility() {
        setCapletVolatility(new Handle< OptionletVolatilityStructure >());
    }

    @Override
    public void initialize(final FloatingRateCoupon coupon) {
        if ( !(coupon instanceof final IborCoupon iborCoupon) ) {
            throw new LibraryException("IborCouponPricer: expected IborCoupon");
        }
        coupon_ = iborCoupon;
        initializeCachedData(coupon_);

        index_ = coupon_.iborIndex();
        gearing_ = coupon_.gearing();
        spread_ = coupon_.spread();
        accrualPeriod_ = coupon_.accrualPeriod();
        QL.require(accrualPeriod_ != 0.0, "null accrual period");

        fixingDate_ = coupon_.fixingDate();
        fixingValueDate_ = coupon_.fixingValueDate_;
        fixingMaturityDate_ = coupon_.fixingMaturityDate_;
        spanningTime_ = coupon_.spanningTime_;
        spanningTimeIndexMaturity_ = coupon_.spanningTimeIndexMaturity_;
    }

    /** Gives the coupon the dates and times of its fixing, which depend on {@link #useIndexedCoupon()}. */
    void initializeCachedData(final IborCoupon coupon) {
        if ( coupon.cachedDataIsInitialized_ ) {
            return;
        }
        final IborIndex index = coupon.iborIndex();
        final Calendar calendar = index.fixingCalendar();
        coupon.fixingValueDate_ = calendar.advance(coupon.fixingDate(), index.fixingDays(), TimeUnit.Days);
        coupon.fixingMaturityDate_ = index.maturityDate(coupon.fixingValueDate_);

        if ( useIndexedCoupon_ || coupon.isInArrears() ) {
            coupon.fixingEndDate_ = coupon.fixingMaturityDate_;
        } else { // par coupon approximation
            final Date nextFixingDate =
                    calendar.advance(coupon.accrualEndDate(), -coupon.fixingDays(), TimeUnit.Days);
            // make sure the estimation period contains at least one day
            coupon.fixingEndDate_ = Date.max(calendar.advance(nextFixingDate, index.fixingDays(), TimeUnit.Days),
                    coupon.fixingValueDate_.add(1));
        }

        coupon.spanningTime_ = index.dayCounter().yearFraction(coupon.fixingValueDate_, coupon.fixingEndDate_);
        if ( !(coupon.spanningTime_ > 0.0) ) {
            throw new LibraryException("\n cannot calculate forward rate between " + coupon.fixingValueDate_ + " and "
                    + coupon.fixingEndDate_ + ":\n non positive time (" + number(coupon.spanningTime_) + ") using "
                    + index.dayCounter().name() + " daycounter");
        }
        coupon.spanningTimeIndexMaturity_ =
                index.dayCounter().yearFraction(coupon.fixingValueDate_, coupon.fixingMaturityDate_);

        coupon.cachedDataIsInitialized_ = true;
    }

    @Override
    public void update() {
        notifyObservers();
    }
}
