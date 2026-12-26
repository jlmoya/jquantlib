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
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.*;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over IborIndex futures prices
 *
 * @author Srinivas Hasti
 * @author Neel Sheyal
 */

public class FraRateHelper extends RelativeDateRateHelper {

    /** From the spot date to the start; null for a FRA between IMM or other dates. */
    private final Period periodToStart;
    /** How many IMM dates after the spot date the FRA starts and ends; null for the other kinds. */
    private final Integer immOffsetStart, immOffsetEnd;
    private final IborIndex iborIndex;
    private final RelinkableHandle< YieldTermStructure > termStructureHandle = new RelinkableHandle< YieldTermStructure >(
            null);
    private final Pillar.Choice pillarChoice;
    /** False: forecast from the discount factors at the start and the maturity instead of the index. */
    private final boolean useIndexedCoupon;
    private Date fixingDate;
    private double spanningTime;

    //
    // public constructors
    //

    public FraRateHelper(final Handle< Quote > rate, final int monthsToStart, final int monthsToEnd, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter) {
        this(rate, monthsToStart, monthsToEnd, fixingDays, calendar, convention, endOfMonth, dayCounter,
                Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    public FraRateHelper(final /*@Rate*/ double rate, final int monthsToStart, final int monthsToEnd, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter) {
        this(new Handle< Quote >(new SimpleQuote(rate)), monthsToStart, monthsToEnd, fixingDays, calendar, convention, endOfMonth, dayCounter,
                Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    /** With the conventions of an index without a name, so no fixing is taken into account. */
    public FraRateHelper(final Handle< Quote > rate, final int monthsToStart, final int monthsToEnd, final int fixingDays,
            final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean useIndexedCoupon) {
        this(rate, new Period(monthsToStart, TimeUnit.Months), monthsBetween(monthsToStart, monthsToEnd), fixingDays,
                calendar, convention, endOfMonth, dayCounter, pillar, customPillarDate, useIndexedCoupon);
    }

    private static int monthsBetween(final int monthsToStart, final int monthsToEnd) {
        QL.require(monthsToEnd > monthsToStart, "monthsToEnd (" + monthsToEnd
                + ") must be grater than monthsToStart (" + monthsToStart + ")");
        return monthsToEnd - monthsToStart;
    }

    public FraRateHelper(final Handle< Quote > rate, final int monthsToStart, final IborIndex i) {
        this(rate, monthsToStart, i, Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    public FraRateHelper(final /*@Rate*/ double rate, final int monthsToStart, final IborIndex i) {
        this(new Handle< Quote >(new SimpleQuote(rate)), monthsToStart, i, Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    public FraRateHelper(final Handle< Quote > rate, final int monthsToStart, final IborIndex i,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean useIndexedCoupon) {
        this(rate, new Period(monthsToStart, TimeUnit.Months), i, pillar, customPillarDate, useIndexedCoupon);
    }

    public FraRateHelper(final Handle< Quote > rate, final Period periodToStart, final int lengthInMonths,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter) {
        this(rate, periodToStart, lengthInMonths, fixingDays, calendar, convention, endOfMonth, dayCounter,
                Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    public FraRateHelper(final /*@Rate*/ double rate, final Period periodToStart, final int lengthInMonths,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter) {
        this(new Handle< Quote >(new SimpleQuote(rate)), periodToStart, lengthInMonths, fixingDays, calendar, convention, endOfMonth, dayCounter,
                Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    /** With the conventions of an index without a name, so no fixing is taken into account. */
    public FraRateHelper(final Handle< Quote > rate, final Period periodToStart, final int lengthInMonths,
            final int fixingDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final DayCounter dayCounter,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean useIndexedCoupon) {
        super(rate);
        try ( final var construction = new HelperConstruction() ) {
            this.periodToStart = periodToStart;
            this.immOffsetStart = null;
            this.immOffsetEnd = null;
            this.pillarChoice = pillar;
            this.useIndexedCoupon = useIndexedCoupon;
            this.iborIndex = new IborIndex("no-fix", new Period(lengthInMonths, TimeUnit.Months), fixingDays, new Currency(),
                    calendar, convention, endOfMonth, dayCounter, termStructureHandle);
            construction.trackIndex(iborIndex, null, termStructureHandle);
            this.pillarDate = Dates.copy(customPillarDate);
            initializeDates();
            construction.complete();
        }
    }

    public FraRateHelper(final Handle< Quote > rate, final Period periodToStart, final IborIndex i) {
        this(rate, periodToStart, i, Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    public FraRateHelper(final /*@Rate*/ double rate, final Period periodToStart, final IborIndex i) {
        this(new Handle< Quote >(new SimpleQuote(rate)), periodToStart, i, Pillar.Choice.LastRelevantDate, new Date(), true);
    }

    public FraRateHelper(final Handle< Quote > rate, final Period periodToStart, final IborIndex i,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean useIndexedCoupon) {
        super(rate);
        try ( final var construction = new HelperConstruction() ) {
            this.periodToStart = periodToStart;
            this.immOffsetStart = null;
            this.immOffsetEnd = null;
            this.pillarChoice = pillar;
            this.useIndexedCoupon = useIndexedCoupon;
            this.iborIndex = i.clone(termStructureHandle).currentLink();
            construction.trackIndex(this.iborIndex, i, termStructureHandle);
            initialize(customPillarDate);
            construction.complete();
        }
    }

    /** Between the n-th and the m-th IMM date after the spot date. */
    public FraRateHelper(final Handle< Quote > rate, final int immOffsetStart, final int immOffsetEnd, final IborIndex i,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean useIndexedCoupon) {
        super(rate);
        try ( final var construction = new HelperConstruction() ) {
            this.periodToStart = null;
            this.immOffsetStart = immOffsetStart;
            this.immOffsetEnd = immOffsetEnd;
            this.pillarChoice = pillar;
            this.useIndexedCoupon = useIndexedCoupon;
            this.iborIndex = i.clone(termStructureHandle).currentLink();
            construction.trackIndex(this.iborIndex, i, termStructureHandle);
            initialize(customPillarDate);
            construction.complete();
        }
    }

    /** Between two dates, which the evaluation date does not move. */
    public FraRateHelper(final Handle< Quote > rate, final Date startDate, final Date endDate, final IborIndex i,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean useIndexedCoupon) {
        super(rate, false);
        try ( final var construction = new HelperConstruction() ) {
            this.periodToStart = null;
            this.immOffsetStart = null;
            this.immOffsetEnd = null;
            this.pillarChoice = pillar;
            this.useIndexedCoupon = useIndexedCoupon;
            this.iborIndex = i.clone(termStructureHandle).currentLink();
            construction.trackIndex(this.iborIndex, i, termStructureHandle);
            this.earliestDate = Dates.copy(startDate);
            this.maturityDate = Dates.copy(endDate);
            initialize(customPillarDate);
            construction.complete();
        }
    }

    private void initialize(final Date customPillarDate) {
        // fixings notify; the curve that is bootstrapped must not: it would interfere with the bootstrap
        termStructureHandle.deleteObserver(iborIndex);
        iborIndex.addObserver(this);
        this.pillarDate = Dates.copy(customPillarDate);
        initializeDates();
    }

    //
    // implements BootstrapHelper
    //

    @Override
    public double impliedQuote() {
        QL.require(termStructure != null, "term structure not set");
        if ( this.useIndexedCoupon ) {
            return iborIndex.fixing(this.fixingDate, true);
        } else {
            // Mirrors C++ v1.44.1 ratehelpers.cpp:360-369: forecast rate from discount factors,
            // taken between earliestDate_ and maturityDate_ (NOT the pillar, which may differ
            // under Pillar::CustomDate).
            return (termStructure.discount(this.earliestDate) / termStructure.discount(this.maturityDate) - 1.0)
                    / this.spanningTime;
        }
    }

    @Override
    public void setTermStructure(final YieldTermStructure t) {
        // no need to register---the index is not lazy
        termStructureHandle.linkTo(t, false);
        super.setTermStructure(t);
    }

    //
    // implements RelativeDateRateHelper
    //

    private static Date nthImmDate(final Date asof, final int n) {
        Date imm = asof;
        for ( int i = 0; i < n; ++i ) {
            imm = IMM.nextDate(imm, true);
        }
        return imm;
    }

    @Override
    protected void initializeDates() {
        final Calendar calendar = iborIndex.fixingCalendar();
        if ( updateDates ) {
            // counts from the evaluation date itself, also from a holiday (C++ v1.44.1 ratehelpers.cpp:394-397)
            final Date spotDate = calendar.advance(evaluationDate,
                    new Period(iborIndex.fixingDays(), TimeUnit.Days));
            if ( periodToStart != null ) {
                earliestDate = calendar.advance(spotDate, periodToStart, iborIndex.businessDayConvention(),
                        iborIndex.endOfMonth());
                // the maturity counts from the spot date
                maturityDate = calendar.advance(spotDate, periodToStart.add(iborIndex.tenor()),
                        iborIndex.businessDayConvention(), iborIndex.endOfMonth());
            } else {
                earliestDate = calendar.adjust(nthImmDate(spotDate, immOffsetStart));
                maturityDate = calendar.adjust(nthImmDate(spotDate, immOffsetEnd));
            }
        }
        if ( useIndexedCoupon ) {
            latestRelevantDate = iborIndex.maturityDate(earliestDate);
        } else {
            latestRelevantDate = maturityDate;
            spanningTime = iborIndex.dayCounter().yearFraction(earliestDate, maturityDate);
        }
        setPillarDate(pillarChoice);
        fixingDate = iborIndex.fixingDate(earliestDate);
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< FraRateHelper > v = (pv != null) ? pv.visitor(FraRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

}
