/*
 Copyright (C) 2008 Srinivas Hasti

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
 Copyright (C) 2003, 2004, 2005, 2006, 2007, 2008 StatPro Italia srl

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

package org.jquantlib.indexes;

import org.jquantlib.QL;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Base class for Inter-Bank-Offered-Rate indexes (e.g. %Libor, etc.)
 *
 * @author Srinivas Hasti
 * @author Zahid Hussain
 */
public class IborIndex extends InterestRateIndex {

    private final BusinessDayConvention convention;
    private final Handle< YieldTermStructure > termStructure;
    private final boolean endOfMonth;

    public IborIndex(final String familyName, final Period tenor, final /*@Natural*/ int fixingDays,
            final Currency currency, final Calendar fixingCalendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter, final Handle< YieldTermStructure > h) {
        super(familyName, tenor, fixingDays, currency, fixingCalendar, dayCounter);

        this.convention = convention;
        this.termStructure = h;
        this.endOfMonth = endOfMonth;
        if ( termStructure != null ) {
            termStructure.addObserver(this);
        }
    }

    public IborIndex(final String familyName, final Period tenor, final /*@Natural*/ int fixingDays,
            final Currency currency, final Calendar fixingCalendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter) {
        this(familyName, tenor, fixingDays, currency, fixingCalendar, convention, endOfMonth, dayCounter,
                new Handle< YieldTermStructure >());
    }

    /**
     * This is the fixing established by ECB. Use eurliborConvention if you're interested in the London rate fixed by
     * the BBA.
     */
    protected static BusinessDayConvention euriborConvention(final Period p) {
        switch ( p.units() ) {
        case Days:
        case Weeks:
            return BusinessDayConvention.Following;
        case Months:
        case Years:
            return BusinessDayConvention.ModifiedFollowing;
        default:
            throw new LibraryException("invalid time units");
        }
    }

    //
    // protected methods
    //

    /**
     * This is the London fixing by BBA. Use euriborConvention if you're interested in the rate fixed by the ECB.
     */
    protected static BusinessDayConvention eurliborConvention(final Period p) {
        switch ( p.units() ) {
        case Days:
        case Weeks:
            return BusinessDayConvention.Following;
        case Months:
        case Years:
            return BusinessDayConvention.ModifiedFollowing;
        default:
            throw new LibraryException("invalid time units");
        }
    }

    /**
     * This is the fixing established by ECB. Use eurliborEOM if you're interested in the London rate fixed by the BBA.
     */
    protected static boolean euriborEOM(final Period p) {
        switch ( p.units() ) {
        case Days:
        case Weeks:
            return false;
        case Months:
        case Years:
            return true;
        default:
            throw new LibraryException("invalid time units");
        }
    }

    /**
     * This is the London fixing by BBA. Use euriborConvention if you're interested in the rate fixed by the ECB.
     */
    protected static boolean eurliborEOM(final Period p) {
        switch ( p.units() ) {
        case Days:
        case Weeks:
            return false;
        case Months:
        case Years:
            return true;
        default:
            throw new LibraryException("invalid time units");
        }
    }

    protected static BusinessDayConvention liborConvention(final Period p) {
        switch ( p.units() ) {
        case Days:
        case Weeks:
            return BusinessDayConvention.Following;
        case Months:
        case Years:
            return BusinessDayConvention.ModifiedFollowing;
        default:
            throw new LibraryException("invalid time units");
        }
    }

    protected static boolean liborEOM(final Period p) {
        switch ( p.units() ) {
        case Days:
        case Weeks:
            return false;
        case Months:
        case Years:
            return true;
        default:
            throw new LibraryException("invalid time units");
        }
    }

    public Handle< IborIndex > clone(final Handle< YieldTermStructure > h) {
        final IborIndex clone = new IborIndex(this.familyName(), this.tenor(), this.fixingDays(), this.currency(),
                this.fixingCalendar(), this.businessDayConvention(), this.endOfMonth(), this.dayCounter(), h);
        return new Handle< IborIndex >(clone);
    }

    //
    // public methods
    //

    public BusinessDayConvention businessDayConvention() {
        return convention;
    }

    public boolean endOfMonth() {
        return endOfMonth;
    }

    //
    // overrides InterestRateIndex
    //

    @Override
    protected double forecastFixing(final Date fixingDate) {
        final Date d1 = valueDate(fixingDate);
        final Date d2 = maturityDate(d1);
        final double t = dayCounter().yearFraction(d1, d2);
        if ( !(t > 0.0) ) {
            throw new LibraryException("\n cannot calculate forward rate between " + d1 + " and " + d2
                    + ":\n non positive time (" + number(t) + ") using " + dayCounter().name() + " daycounter");
        }
        return forecastFixing(d1, d2, t);
    }

    /** The forward rate from {@code valueDate} to {@code endDate}, which are {@code t} apart. */
    public double forecastFixing(final Date valueDate, final Date endDate, final double t) {
        QL.require(!termStructure.empty(), "null term structure set to this instance of " + name());
        final double disc1 = termStructure.currentLink().discount(valueDate);
        final double disc2 = termStructure.currentLink().discount(endDate);
        return (disc1 / disc2 - 1.0) / t;
    }

    /** The curve used to forecast fixings. */
    public Handle< YieldTermStructure > forwardingTermStructure() {
        return termStructure;
    }

    @Override
    public Handle< YieldTermStructure > termStructure() {
        return termStructure;
    }

    @Override
    public Date maturityDate(final Date valueDate) {
        return fixingCalendar().advance(valueDate, tenor, convention, endOfMonth);
    }

}
