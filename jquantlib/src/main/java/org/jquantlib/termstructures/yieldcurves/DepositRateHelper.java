/*
 Copyright (C) 2008 Srinivas Hasti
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
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.*;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over deposit rates
 *
 * @author Srinivas Hasti
 * @author Neel Sheyal
 */

public class DepositRateHelper extends RelativeDateRateHelper {

    //
    // private fields
    //
    private final static String TS_NOT_SET = "term structure not set";
    private final IborIndex iborIndex;
    private final RelinkableHandle< YieldTermStructure > termStructureHandle = new RelinkableHandle< YieldTermStructure >(
            null);
    private Date fixingDate;

    //
    // public constructors
    //

    /**
     *
     * @param rate
     * @param tenor
     * @param fixingDays
     * @param calendar
     * @param convention
     * @param endOfMonth
     * @param dayCounter
     */
    public DepositRateHelper(final Handle< Quote > rate, final Period tenor, final /*@Natural*/ int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter) {
        super(rate);
        beginConstruction();
        this.iborIndex = new IborIndex("no-fix", // never take fixing into account
                tenor, fixingDays, new Currency(), calendar, convention, endOfMonth, dayCounter, termStructureHandle);
        initializeDates();
        endConstruction();
    }

    /**
     *
     * @param rate
     * @param tenor
     * @param fixingDays
     * @param calendar
     * @param convention
     * @param endOfMonth
     * @param dayCounter
     */
    public DepositRateHelper(final /*@Rate*/ double rate, final Period tenor, final  /*@Natural*/ int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final DayCounter dayCounter) {
        super(rate);
        beginConstruction();

        this.iborIndex = new IborIndex("no-fix", // never take fixing into account
                tenor, fixingDays, new Currency(), calendar, convention, endOfMonth, dayCounter,
                this.termStructureHandle);
        initializeDates();
        endConstruction();
    }

    /**
     *
     * @param rate
     * @param iborIndex
     */
    public DepositRateHelper(final Handle< Quote > rate, final IborIndex iborIndex) {
        super(rate);
        beginConstruction();

        this.iborIndex = iborIndex.clone(termStructureHandle).currentLink();
        initializeDates();
        endConstruction();
    }

    /**
     *
     * @param rate
     * @param IborIndex
     */
    public DepositRateHelper(final  /*@Rate*/ double rate, final IborIndex i) {
        super(rate);
        beginConstruction();

        this.iborIndex = i.clone(termStructureHandle).currentLink();
        initializeDates();
        endConstruction();
    }

    /**
     * For a deposit with a given fixing date, which the evaluation date does not move.
     */
    public DepositRateHelper(final Handle< Quote > rate, final Date fixingDate, final IborIndex i) {
        super(rate, false);
        beginConstruction();
        this.fixingDate = fixingDate.clone();
        this.iborIndex = i.clone(termStructureHandle).currentLink();
        initializeDates();
        endConstruction();
    }

    public DepositRateHelper(final /*@Rate*/ double rate, final Date fixingDate, final IborIndex i) {
        super(rate, false);
        beginConstruction();
        this.fixingDate = fixingDate.clone();
        this.iborIndex = i.clone(termStructureHandle).currentLink();
        initializeDates();
        endConstruction();
    }

    //
    // public methods 
    //

    /**
     * {@link RelativeDateRateHelper#impliedQuote()}
     */
    @Override
    public double impliedQuote() {
        QL.require(termStructure != null, DepositRateHelper.TS_NOT_SET);
        return this.iborIndex.fixing(fixingDate, true);
    }

    /**
     *
     * @param YieldTermStructure {@link BootstrapHelper#setTermStructure(org.jquantlib.termstructures.TermStructure)}
     */
    @Override
    public void setTermStructure(final YieldTermStructure term) {
        // no need to register---the index is not lazy
        this.termStructureHandle.linkTo(term, false);
        super.setTermStructure(term);
    }

    @Override
    protected void initializeDates() {
        if ( this.updateDates ) {
            // counts from the evaluation date itself, also from a holiday (C++ v1.44.1 ratehelpers.cpp:230-233)
            earliestDate = this.iborIndex.fixingCalendar().advance(evaluationDate,
                    new Period(this.iborIndex.fixingDays(), TimeUnit.Days));
            this.fixingDate = this.iborIndex.fixingDate(earliestDate);
        } else {
            // Date-based path: caller-supplied fixingDate; derive earliestDate from it.
            this.earliestDate = this.iborIndex.valueDate(this.fixingDate);
        }
        // C++ v1.44.1 ratehelpers.cpp:238-239:
        //   maturityDate_ = iborIndex_->maturityDate(earliestDate_);
        //   pillarDate_ = latestDate_ = latestRelevantDate_ = maturityDate_;
        // A deposit has no notion of a relevant date past its pillar.
        this.maturityDate = this.iborIndex.maturityDate(earliestDate);
        this.pillarDate = this.maturityDate;
        this.latestDate = this.maturityDate;
        this.latestRelevantDate = this.maturityDate;
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< DepositRateHelper > v = (pv != null) ? pv.visitor(DepositRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

}
