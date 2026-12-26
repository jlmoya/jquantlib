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
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */

package org.jquantlib.experimental.coupons;

import org.jquantlib.QL;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.util.DataFormatters;

/**
 * Class for swap-rate spread indices.
 * <p>
 * Spread index defined as {@latex$ I = g_1 \cdot S_1 + g_2 \cdot S_2 } where {@latex$ S_1 } and {@latex$ S_2 } are two
 * underlying {@link SwapIndex} instances, and {@latex$ g_1, g_2 } are gearings (defaulting to {@code +1.0} and
 * {@code -1.0} so that the spread {@latex$ I = S_1 - S_2 }).
 * <p>
 * Port of C++ QuantLib v1.43 {@code ql/experimental/coupons/swapspreadindex.hpp/cpp}.
 *
 * @author Peter Caspers (C++ original)
 */
public class SwapSpreadIndex extends InterestRateIndex {

    private final SwapIndex swapIndex1_;
    private final SwapIndex swapIndex2_;
    private final double gearing1_;
    private final double gearing2_;
    private final String name_;

    //
    // public constructors
    //

    /** Default constructor: gearings = +1, -1 so I = S1 - S2. */
    public SwapSpreadIndex(final String familyName, final SwapIndex swapIndex1, final SwapIndex swapIndex2) {
        this(familyName, swapIndex1, swapIndex2, 1.0, -1.0);
    }

    public SwapSpreadIndex(final String familyName, final SwapIndex swapIndex1, final SwapIndex swapIndex2,
            final double gearing1) {
        this(familyName, swapIndex1, swapIndex2, gearing1, -1.0);
    }

    public SwapSpreadIndex(final String familyName, final SwapIndex swapIndex1, final SwapIndex swapIndex2,
            final double gearing1, final double gearing2) {
        // the tenor does not make sense, but there must be one
        super(familyName, swapIndex1.tenor(), swapIndex1.fixingDays(), swapIndex1.currency(),
                swapIndex1.fixingCalendar(), swapIndex1.dayCounter());
        this.swapIndex1_ = swapIndex1;
        this.swapIndex2_ = swapIndex2;
        this.gearing1_ = gearing1;
        this.gearing2_ = gearing2;

        this.swapIndex1_.addObserver(this);
        this.swapIndex2_.addObserver(this);

        this.name_ = swapIndex1.name() + "(" + DataFormatters.fixed(gearing1, 4) + ") + " + swapIndex2.name() + "("
                + DataFormatters.fixed(gearing2, 4) + ")";

        QL.require(swapIndex1.fixingDays() == swapIndex2.fixingDays(), "index1 fixing days (" + swapIndex1.fixingDays()
                + ")must be equal to index2 fixing days (" + swapIndex2.fixingDays() + ")");
        QL.require(Calendar.eq(swapIndex1.fixingCalendar(), swapIndex2.fixingCalendar()),
                "index1 fixingCalendar (" + swapIndex1.fixingCalendar().name()
                        + ")must be equal to index2 fixingCalendar (" + swapIndex2.fixingCalendar().name() + ")");
        QL.require(swapIndex1.currency().equals(swapIndex2.currency()), "index1 currency (" + swapIndex1.currency()
                + ")must be equal to index2 currency (" + swapIndex2.currency() + ")");
        QL.require(swapIndex1.dayCounter().equals(swapIndex2.dayCounter()), "index1 dayCounter ("
                + swapIndex1.dayCounter() + ")must be equal to index2 dayCounter (" + swapIndex2.dayCounter() + ")");
        QL.require(swapIndex1.fixedLegTenor().equals(swapIndex2.fixedLegTenor()), "index1 fixedLegTenor ("
                + swapIndex1.fixedLegTenor() + ")must be equal to index2 fixedLegTenor ("
                + swapIndex2.fixedLegTenor());
        QL.require(swapIndex1.fixedLegConvention() == swapIndex2.fixedLegConvention(), "index1 fixedLegConvention ("
                + swapIndex1.fixedLegConvention() + ")must be equal to index2 fixedLegConvention ("
                + swapIndex2.fixedLegConvention());
    }

    //
    // overrides InterestRateIndex
    //

    /** The names of both indexes with their gearings; as in C++ the base class does not know it when it is built. */
    @Override
    public String name() {
        return name_ == null ? super.name() : name_;
    }

    /** There is no single maturity date: the two swap indexes may have different ones. */
    @Override
    public Date maturityDate(final Date valueDate) {
        throw new LibraryException("SwapSpreadIndex does not provide a single maturity date");
    }

    /** This also handles the case when one of the indexes has a historic fixing on the evaluation date. */
    @Override
    protected double forecastFixing(final Date fixingDate) {
        return gearing1_ * swapIndex1_.fixing(fixingDate, false) + gearing2_ * swapIndex2_.fixing(fixingDate, false);
    }

    /** {@link Constants#NULL_REAL}, which means that the fixing of the spread is missing, if one of both is missing. */
    @Override
    public double pastFixing(final Date fixingDate) {
        final double f1 = swapIndex1_.pastFixing(fixingDate);
        final double f2 = swapIndex2_.pastFixing(fixingDate);
        if ( f1 == Constants.NULL_REAL || f2 == Constants.NULL_REAL ) {
            return Constants.NULL_REAL;
        }
        return gearing1_ * f1 + gearing2_ * f2;
    }

    /** The fixings are those of the two swap indexes. */
    @Override
    public boolean allowsNativeFixings() {
        return false;
    }

    /** C++ has no such method here; there are the two curves of the swap indexes. */
    @Override
    public Handle< YieldTermStructure > termStructure() {
        throw new LibraryException("SwapSpreadIndex does not provide a single termStructure");
    }

    //
    // public inspectors
    //

    public SwapIndex swapIndex1() {
        return swapIndex1_;
    }

    public SwapIndex swapIndex2() {
        return swapIndex2_;
    }

    public double gearing1() {
        return gearing1_;
    }

    public double gearing2() {
        return gearing2_;
    }
}
