/*
 Copyright (C) 2026 JQuantLib migration contributors.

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
 Copyright (C) 2009, 2011 Chris Kenyon
 Copyright (C) 2022 Quaternion Risk Management Ltd

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.inflation.CPIVolatilitySurface;
import org.jquantlib.time.Date;

/**
 * Base pricer for capped/floored CPI coupons, C++'s {@code QuantLib::CPICouponPricer} (cashflows/cpicouponpricer.hpp).
 *
 * <p>This pricer can already do swaplets. Coupons that depend on a volatility need a derived class with
 * {@link #optionletPriceImp}.
 */
public class CPICouponPricer extends InflationCouponPricer {

    //
    // protected fields
    //

    protected Handle< CPIVolatilitySurface > capletVol_;
    protected Handle< YieldTermStructure > nominalTermStructure_;
    protected CPICoupon coupon_;
    protected double gearing_;
    protected double discount_;

    //
    // public constructors
    //

    public CPICouponPricer() {
        this(new Handle< YieldTermStructure >());
    }

    public CPICouponPricer(final Handle< YieldTermStructure > nominalTermStructure) {
        this(new Handle< CPIVolatilitySurface >(), nominalTermStructure);
    }

    public CPICouponPricer(final Handle< CPIVolatilitySurface > capletVol,
            final Handle< YieldTermStructure > nominalTermStructure) {
        this.capletVol_ = capletVol;
        this.nominalTermStructure_ = nominalTermStructure;
        registerWith(capletVol_);
        if ( nominalTermStructure_ != null ) {
            registerWith(nominalTermStructure_);
        }
    }

    //
    // public methods
    //

    public Handle< CPIVolatilitySurface > capletVolatility() {
        return capletVol_;
    }

    /** The former volatility is still observed, as in C++ v1.44.1 (cpicouponpricer.cpp:38-43). */
    public void setCapletVolatility(final Handle< CPIVolatilitySurface > capletVol) {
        QL.require(!capletVol.empty(), "empty capletVol handle");
        this.capletVol_ = capletVol;
        registerWith(capletVol_);
    }

    public Handle< YieldTermStructure > nominalTermStructure() {
        return nominalTermStructure_;
    }

    //
    // InflationCouponPricer interface
    //

    @Override
    public void initialize(final InflationCoupon coupon) {
        QL.require(coupon instanceof CPICoupon, "wrong coupon type for CPICouponPricer");
        this.coupon_ = (CPICoupon) coupon;
        this.gearing_ = coupon_.fixedRate();
        this.paymentDate_ = coupon_.date();

        // mirror C++: empty TS allows extracting rates but discount_ is invalid
        if ( nominalTermStructure_ == null || nominalTermStructure_.empty() ) {
            this.discount_ = Constants.NULL_REAL;
        } else {
            this.discount_ = 1.0;
            if ( paymentDate_.gt(nominalTermStructure_.currentLink().referenceDate()) ) {
                this.discount_ = nominalTermStructure_.currentLink().discount(paymentDate_);
            }
        }
    }

    @Override
    public double swapletPrice() {
        QL.require(discount_ != Constants.NULL_REAL, "no nominal term structure provided");
        return swapletRate() * coupon_.accrualPeriod() * discount_;
    }

    @Override
    public /*@Rate*/ double swapletRate() {
        return accruedRate(coupon_.accrualEndDate());
    }

    @Override
    public double capletPrice(final double effectiveCap) {
        return gearing_ * optionletPrice(Option.Type.Call, effectiveCap);
    }

    @Override
    public /*@Rate*/ double capletRate(final double effectiveCap) {
        return gearing_ * optionletRate(Option.Type.Call, effectiveCap);
    }

    @Override
    public double floorletPrice(final double effectiveFloor) {
        return gearing_ * optionletPrice(Option.Type.Put, effectiveFloor);
    }

    @Override
    public /*@Rate*/ double floorletRate(final double effectiveFloor) {
        return gearing_ * optionletRate(Option.Type.Put, effectiveFloor);
    }

    /**
     * Mirrors C++ {@code CPICouponPricer::accruedRate(Date)}. The pricer must be initialized first; the InflationCoupon
     * base class drives initialize from its {@code performCalculations}.
     */
    public /*@Rate*/ double accruedRate(final Date settlementDate) {
        return gearing_ * coupon_.indexRatio(settlementDate);
    }

    //
    // protected helpers
    //

    protected double optionletPrice(final Option.Type optionType, final double effStrike) {
        QL.require(discount_ != Constants.NULL_REAL, "no nominal term structure provided");
        return optionletRate(optionType, effStrike) * coupon_.accrualPeriod() * discount_;
    }

    protected double optionletRate(final Option.Type optionType, final double effStrike) {
        final Date fixingDate = coupon_.fixingDate();
        if ( fixingDate.le(new Settings().evaluationDate()) ) {
            // amount is determined
            final double a, b;
            if ( optionType == Option.Type.Call ) {
                a = coupon_.indexFixing();
                b = effStrike;
            } else {
                a = effStrike;
                b = coupon_.indexFixing();
            }
            return CppMath.max(a - b, 0.0);
        }
        // not yet determined, use Black/DD1/Bachelier/whatever from Impl
        QL.require(!capletVolatility().empty(), "missing optionlet volatility");
        final double stdDev = Math.sqrt(capletVolatility().currentLink().totalVariance(fixingDate, effStrike));
        return optionletPriceImp(optionType, effStrike, coupon_.indexRatio(coupon_.accrualEndDate()), stdDev);
    }

    /**
     * Derived classes usually only need to implement this. In spite of its name it returns the rate of the optionlet,
     * neither discounted nor accrued.
     */
    protected double optionletPriceImp(final Option.Type optionType, final double strike, final double forward,
            final double stdDev) {
        throw new LibraryException("you must implement this to get a vol-dependent price");
    }
}
