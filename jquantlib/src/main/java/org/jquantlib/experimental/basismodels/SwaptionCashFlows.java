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

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

/**
 * A swaption as deterministic cash flows: those of its swap, and the times of its exercise dates in the future.
 *
 * <p>C++ parity: v1.44.1 ql/experimental/basismodels/swaptioncfs.{hpp,cpp}.
 */
public class SwaptionCashFlows extends SwapCashFlows {

    protected Swaption swaption_;
    protected final List< Double > exerciseTimes_ = new ArrayList<>();

    /** Without any cash flow. */
    public SwaptionCashFlows() {
    }

    public SwaptionCashFlows(final Swaption swaption, final Handle< YieldTermStructure > discountCurve) {
        this(swaption, discountCurve, true);
    }

    /** @see IborLegCashFlows#IborLegCashFlows(org.jquantlib.cashflow.Leg, Handle, boolean) */
    public SwaptionCashFlows(final Swaption swaption, final Handle< YieldTermStructure > discountCurve,
            final boolean contTenorSpread) {
        super(swaption.underlying(), discountCurve, contTenorSpread);
        swaption_ = swaption;
        final DayCounter dc = new Actual365Fixed();
        for ( final Date d : swaption.exercise().dates() ) {
            // consider only future exercise dates
            if ( d.gt(refDate_) ) {
                exerciseTimes_.add(dc.yearFraction(refDate_, d));
            }
        }
    }

    public Swaption swaption() {
        return swaption_;
    }

    public List< Double > exerciseTimes() {
        return exerciseTimes_;
    }
}
