/*
 Copyright (C) 2008 Richard Gomes
 Copyright (C) 2010 Neel Sheyal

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Futures;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;
import org.jquantlib.time.*;

/**
 * Rate helper for bootstrapping over the prices of futures on an interest rate index.
 *
 * <p>The type of the futures (IMM if none is given, as in C++ v1.44.1, ratehelpers.hpp:50-88) says which start dates
 * are accepted: a date of the International Money Market, one of the Australian Securities Exchange, or any date. The
 * price and the convexity adjustment are both numbers or both quotes.
 *
 * @author Srinivas Hasti
 * @author Neel Sheyal
 */
public class FuturesRateHelper extends RateHelper {

    private final double yearFraction;
    private final Handle< Quote > convAdj;

    //
    // a number of months from the start date
    //

    public FuturesRateHelper(final double price, final Date startDate, final int lengthInMonths,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter) {
        this(price, startDate, lengthInMonths, calendar, convention, endOfMonth, dayCounter, 0.0);
    }

    public FuturesRateHelper(final double price, final Date startDate, final int lengthInMonths,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter, final double convexityAdjustment) {
        this(price, startDate, lengthInMonths, calendar, convention, endOfMonth, dayCounter, convexityAdjustment,
                Futures.Type.IMM);
    }

    public FuturesRateHelper(final double price, final Date startDate, final int lengthInMonths,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter, final double convexityAdjustment, final Futures.Type type) {
        super(price);
        this.convAdj = new Handle< Quote >(new SimpleQuote(convexityAdjustment));
        checkStartDate(startDate, type);
        setDates(startDate, calendar.advance(startDate, new Period(lengthInMonths, TimeUnit.Months), convention,
                endOfMonth));
        this.yearFraction = yearFraction(dayCounter);
        this.convAdj.addObserver(this);
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final int lengthInMonths,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter) {
        this(price, startDate, lengthInMonths, calendar, convention, endOfMonth, dayCounter, new Handle< Quote >());
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final int lengthInMonths,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter, final Handle< Quote > convexityAdjustment) {
        this(price, startDate, lengthInMonths, calendar, convention, endOfMonth, dayCounter, convexityAdjustment,
                Futures.Type.IMM);
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final int lengthInMonths,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter, final Handle< Quote > convexityAdjustment, final Futures.Type type) {
        super(price);
        this.convAdj = convexityAdjustment;
        checkStartDate(startDate, type);
        setDates(startDate, calendar.advance(startDate, new Period(lengthInMonths, TimeUnit.Months), convention,
                endOfMonth));
        this.yearFraction = yearFraction(dayCounter);
        this.convAdj.addObserver(this);
    }

    //
    // from the start date to the end date; without the latter (null or an empty date) to the third next date of the
    // exchange, which a custom futures does not have
    //

    public FuturesRateHelper(final double price, final Date startDate, final Date endDate,
            final DayCounter dayCounter) {
        this(price, startDate, endDate, dayCounter, 0.0);
    }

    public FuturesRateHelper(final double price, final Date startDate, final Date endDate, final DayCounter dayCounter,
            final double convexityAdjustment) {
        this(price, startDate, endDate, dayCounter, convexityAdjustment, Futures.Type.IMM);
    }

    public FuturesRateHelper(final double price, final Date startDate, final Date endDate, final DayCounter dayCounter,
            final double convexityAdjustment, final Futures.Type type) {
        super(price);
        this.convAdj = new Handle< Quote >(new SimpleQuote(convexityAdjustment));
        checkStartDate(startDate, type);
        setDates(startDate, maturity(startDate, endDate, type));
        this.yearFraction = yearFraction(dayCounter);
        this.convAdj.addObserver(this);
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final Date endDate,
            final DayCounter dayCounter) {
        this(price, startDate, endDate, dayCounter, new Handle< Quote >());
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final Date endDate,
            final DayCounter dayCounter, final Handle< Quote > convexityAdjustment) {
        this(price, startDate, endDate, dayCounter, convexityAdjustment, Futures.Type.IMM);
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final Date endDate,
            final DayCounter dayCounter, final Handle< Quote > convexityAdjustment, final Futures.Type type) {
        super(price);
        this.convAdj = convexityAdjustment;
        checkStartDate(startDate, type);
        setDates(startDate, maturity(startDate, endDate, type));
        this.yearFraction = yearFraction(dayCounter);
        this.convAdj.addObserver(this);
    }

    //
    // the tenor of an index from the start date
    //

    public FuturesRateHelper(final double price, final Date startDate, final IborIndex index) {
        this(price, startDate, index, 0.0);
    }

    public FuturesRateHelper(final double price, final Date startDate, final IborIndex index,
            final double convexityAdjustment) {
        this(price, startDate, index, convexityAdjustment, Futures.Type.IMM);
    }

    public FuturesRateHelper(final double price, final Date startDate, final IborIndex index,
            final double convexityAdjustment, final Futures.Type type) {
        super(price);
        this.convAdj = new Handle< Quote >(new SimpleQuote(convexityAdjustment));
        checkStartDate(startDate, type);
        setDates(startDate, index.fixingCalendar().advance(startDate, index.tenor(), index.businessDayConvention()));
        this.yearFraction = yearFraction(index.dayCounter());
        this.convAdj.addObserver(this);
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final IborIndex index) {
        this(price, startDate, index, new Handle< Quote >());
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final IborIndex index,
            final Handle< Quote > convexityAdjustment) {
        this(price, startDate, index, convexityAdjustment, Futures.Type.IMM);
    }

    public FuturesRateHelper(final Handle< Quote > price, final Date startDate, final IborIndex index,
            final Handle< Quote > convexityAdjustment, final Futures.Type type) {
        super(price);
        this.convAdj = convexityAdjustment;
        checkStartDate(startDate, type);
        setDates(startDate, index.fixingCalendar().advance(startDate, index.tenor(), index.businessDayConvention()));
        this.yearFraction = yearFraction(index.dayCounter());
        this.convAdj.addObserver(this);
    }

    private void setDates(final Date startDate, final Date maturity) {
        earliestDate = Dates.copy(startDate);
        maturityDate = maturity;
        pillarDate = Dates.copy(maturity);
        latestDate = Dates.copy(maturity);
        latestRelevantDate = Dates.copy(maturity);
    }

    private double yearFraction(final DayCounter dayCounter) {
        return dayCounter.yearFraction(earliestDate, maturityDate, earliestDate, maturityDate);
    }

    private static Date maturity(final Date startDate, final Date endDate, final Futures.Type type) {
        final Date end = endDate == null ? new Date() : endDate.clone();
        if ( type == Futures.Type.Custom ) {
            return end;
        }
        if ( end.isNull() ) {
            Date maturity = startDate;
            for ( int i = 0; i < 3; i++ ) {
                maturity = type == Futures.Type.IMM ? IMM.nextDate(maturity, false) : ASX.nextDate(maturity, false);
            }
            return maturity;
        }
        QL.require(end.gt(startDate), "end date (" + end + ") must be greater than start date (" + startDate + ")");
        return end;
    }

    private static void checkStartDate(final Date startDate, final Futures.Type type) {
        switch (type) {
            case IMM -> QL.require(IMM.isIMMdate(startDate, false), startDate + " is not a valid IMM date");
            case ASX -> QL.require(ASX.isASXdate(startDate, false), startDate + " is not a valid ASX date");
            case Custom -> { }
        }
    }

    @Override
    public double impliedQuote() {
        QL.require(termStructure != null, "term structure not set");
        final double forwardRate =
                (termStructure.discount(earliestDate) / termStructure.discount(maturityDate) - 1.0) / yearFraction;
        // the adjustment has been used to take into account the margining of futures, so it may be negative
        return 100.0 * (1.0 - (forwardRate + convexityAdjustment()));
    }

    /** What is added to the forward rate, zero without a quote. */
    public double convexityAdjustment() {
        return convAdj.empty() ? 0.0 : convAdj.currentLink().value();
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< FuturesRateHelper > v = (pv != null) ? pv.visitor(FuturesRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
