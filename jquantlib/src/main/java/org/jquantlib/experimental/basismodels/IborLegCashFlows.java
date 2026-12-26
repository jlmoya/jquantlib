/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2018 Sebastian Schlenkrich

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

/*! \file swaptioncfs.hpp/.cpp
    \brief translate swaption into deterministic fixed and float cash flows
*/

package org.jquantlib.experimental.basismodels;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

/**
 * An ibor leg as deterministic cash flows: the notional at the start of the first coupon that starts at the reference
 * date of the discount curve or later, a spread over the discount curve for each coupon, and the notional back at the
 * end.
 *
 * <p>C++ parity: v1.44.1 ql/experimental/basismodels/swaptioncfs.{hpp,cpp}.
 */
public class IborLegCashFlows {

    /** Today: times are in Act/365 (Fixed) from here. */
    protected Date refDate_;
    protected final Leg floatLeg_ = new Leg();
    protected final List< Double > floatTimes_ = new ArrayList<>();
    protected final List< Double > floatWeights_ = new ArrayList<>();

    /** Without any cash flow. */
    public IborLegCashFlows() {
    }

    public IborLegCashFlows(final Leg iborLeg, final Handle< YieldTermStructure > discountCurve) {
        this(iborLeg, discountCurve, true);
    }

    /**
     * @param contTenorSpread whether the spread is {@code (1 + Delta L_ibor) / (1 + Delta L_ois) - 1}, paid at the
     *                        start of the coupon, or the difference of both rates, paid with the coupon
     */
    public IborLegCashFlows(final Leg iborLeg, final Handle< YieldTermStructure > discountCurve,
            final boolean contTenorSpread) {
        refDate_ = discountCurve.currentLink().referenceDate();
        // we need to find the first coupon for initial payment
        int floatIdx = 0;
        while ( floatIdx + 1 < iborLeg.size() && refDate_.gt(((Coupon) iborLeg.get(floatIdx)).accrualStartDate()) ) {
            floatIdx++;
        }
        final Coupon firstFloatCoupon = (Coupon) iborLeg.get(floatIdx);
        // otherwise there is no floating coupon left
        if ( refDate_.le(firstFloatCoupon.accrualStartDate()) ) {
            floatLeg_.add(new SimpleCashFlow(firstFloatCoupon.nominal(), firstFloatCoupon.accrualStartDate()));
            for ( int k = floatIdx; k < iborLeg.size(); k++ ) {
                if ( !(iborLeg.get(k) instanceof final Coupon coupon) ) {
                    throw new LibraryException("FloatingLeg CashFlow is no Coupon.");
                }
                final Date startDate = coupon.accrualStartDate();
                final Date endDate = coupon.accrualEndDate();
                final double liborForwardRate = coupon.rate();
                final double discForwardRate = (discountCurve.currentLink().discount(startDate)
                        / discountCurve.currentLink().discount(endDate) - 1.0) / coupon.accrualPeriod();
                final double spread;
                final Date payDate;
                if ( contTenorSpread ) {
                    // Db = (1 + Delta L^libor) / (1 + Delta L^ois), spread (Db - 1) paid at startDate
                    spread = ((1.0 + coupon.accrualPeriod() * liborForwardRate) / (1.0
                            + coupon.accrualPeriod() * discForwardRate) - 1.0) / coupon.accrualPeriod();
                    payDate = startDate;
                } else {
                    // spread L^libor - L^ois
                    spread = liborForwardRate - discForwardRate;
                    payDate = coupon.date();
                }
                floatLeg_.add(new FixedRateCoupon(payDate, coupon.nominal(), spread, coupon.dayCounter(), startDate,
                        endDate));
            }
            // finally, add the notional at the last date
            final Coupon lastFloatCoupon = (Coupon) iborLeg.last();
            floatLeg_.add(new SimpleCashFlow(-1.0 * lastFloatCoupon.nominal(), lastFloatCoupon.accrualEndDate()));
        }
        final DayCounter dc = new Actual365Fixed();
        for ( final CashFlow cf : floatLeg_ ) {
            floatTimes_.add(dc.yearFraction(refDate_, cf.date()));
            floatWeights_.add(cf.amount());
        }
    }

    public Leg floatLeg() {
        return floatLeg_;
    }

    public List< Double > floatTimes() {
        return floatTimes_;
    }

    public List< Double > floatWeights() {
        return floatWeights_;
    }
}
