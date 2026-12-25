/*
 Copyright (C) 2008 Richard Gomes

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
Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
Copyright (C) 2003, 2004 StatPro Italia srl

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.TermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.Target;

/**
 * Zero-yield term structure
 * <p>
 * This abstract class acts as an adapter to YieldTermStructure allowing the programmer to implement only the
 * <tt>zeroYieldImpl(Time, bool)</tt> method in derived classes. Discount and forward are calculated from zero yields.
 * <p>
 * Rates are assumed to be annual continuous compounding.
 *
 * @author Richard Gomes
 * @see TermStructure documentation for issues regarding constructors.
 */
public abstract class ZeroYieldStructure extends AbstractYieldTermStructure {

    //
    // public constructors
    //

    /**
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure() {
        this(new Actual365Fixed());
    }

    /**
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final DayCounter dc) {
        super(dc);
    }

    // ---

    /**
     * @param refDate
     * @param cal
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final Date refDate, final Calendar cal) {
        this(refDate, cal, new Actual365Fixed());
    }

    /**
     * @param refDate
     * @param cal
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final Date refDate, final DayCounter dc) {
        this(refDate, new Target(), dc); // default calendar matches C++ ZeroYieldStructure ctor
    }

    /**
     * @param refDate
     * @param cal
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final Date refDate) {
        this(refDate, new Target(), new Actual365Fixed()); // default calendar matches C++ ZeroYieldStructure ctor
    }

    /**
     * @param refDate
     * @param cal
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final Date refDate, final Calendar cal, final DayCounter dc) {
        super(refDate, cal, dc);
    }

    // ---

    /**
     * @param settlementDays
     * @param cal
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final int settlementDays, final Calendar cal) {
        this(settlementDays, cal, new Actual365Fixed());
    }

    /**
     * @param settlementDays
     * @param cal
     * @param dc
     * @see TermStructure documentation for issues regarding constructors.
     */
    public ZeroYieldStructure(final int settlementDays, final Calendar cal, final DayCounter dc) {
        super(settlementDays, cal, dc);
    }

    public ZeroYieldStructure(final Date refDate, final Calendar cal, final DayCounter dc,
            final Handle< Quote >[] jumps, final Date[] jumpDates) {
        super(refDate, cal, dc, jumps, jumpDates);
    }

    public ZeroYieldStructure(final int settlementDays, final Calendar cal, final DayCounter dc,
            final Handle< Quote >[] jumps, final Date[] jumpDates) {
        super(settlementDays, cal, dc, jumps, jumpDates);
    }

    //
    // protected methods
    //

    /**
     * Returns the discount factor for the given date calculating it from the zero yield.
     */
    @Override
    protected /*@DiscountFactor*/ double discountImpl(/*@Time*/ final double t) /* @ReadOnly */ {
        /*@Rate*/
        final double r = zeroYieldImpl(t);
        return Math.exp(-r * t);
    }

    //
    // abstract methods
    //

    protected abstract /*@Rate*/ double zeroYieldImpl(/*@Time*/ double t) /* @ReadOnly */;

}
