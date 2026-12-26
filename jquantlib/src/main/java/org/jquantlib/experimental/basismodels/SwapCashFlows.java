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
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;

/**
 * A swap as deterministic cash flows: those of its ibor leg, and the coupons of its fixed leg that start at the
 * reference date of the discount curve or later.
 *
 * <p>C++ parity: v1.44.1 ql/experimental/basismodels/swaptioncfs.{hpp,cpp}.
 */
public class SwapCashFlows extends IborLegCashFlows {

    protected final Leg fixedLeg_ = new Leg();
    protected final List< Double > fixedTimes_ = new ArrayList<>();
    protected final List< Double > fixedWeights_ = new ArrayList<>();
    protected final List< Double > annuityWeights_ = new ArrayList<>();

    /** Without any cash flow. */
    public SwapCashFlows() {
    }

    public SwapCashFlows(final FixedVsFloatingSwap swap, final Handle< YieldTermStructure > discountCurve) {
        this(swap, discountCurve, true);
    }

    /** @see IborLegCashFlows#IborLegCashFlows(Leg, Handle, boolean) */
    public SwapCashFlows(final FixedVsFloatingSwap swap, final Handle< YieldTermStructure > discountCurve,
            final boolean contTenorSpread) {
        super(swap.floatingLeg(), discountCurve, contTenorSpread);
        final DayCounter dc = new Actual365Fixed();
        for ( final CashFlow cf : swap.fixedLeg() ) {
            final Coupon coupon = (Coupon) cf;
            if ( coupon.accrualStartDate().ge(refDate_) ) {
                fixedLeg_.add(cf);
                fixedTimes_.add(dc.yearFraction(refDate_, cf.date()));
                fixedWeights_.add(cf.amount());
                annuityWeights_.add(coupon.nominal() * coupon.accrualPeriod());
            }
        }
    }

    public Leg fixedLeg() {
        return fixedLeg_;
    }

    public List< Double > fixedTimes() {
        return fixedTimes_;
    }

    public List< Double > fixedWeights() {
        return fixedWeights_;
    }

    public List< Double > annuityWeights() {
        return annuityWeights_;
    }
}
