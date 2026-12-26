/*
 Copyright (C) 2008 Srinivas Hasti
 Copyright (C) 2010 NeelSheyal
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
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.SimplifyNotificationGraph;
import org.jquantlib.instruments.VanillaSwap;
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
 * Rate helper for bootstrapping over swap rates
 *
 * @author Richard Gomes
 * @author Neel Sheyal
 */
//
public class SwapRateHelper extends RelativeDateRateHelper {

    private static final /*@Spread*/ double basisPoint = 1.0e-4;

    protected final Period tenor;
    protected final Calendar calendar;
    protected final BusinessDayConvention fixedConvention;
    protected final Frequency fixedFrequency;
    protected final DayCounter fixedDayCount;
    /** The index given to the constructor, but forecast with the curve that is bootstrapped. */
    protected final IborIndex iborIndex;
    protected final Handle< Quote > spread;
    protected final Period fwdStart;
    /** Dates of the swap; null dates for a swap with a tenor. */
    protected final Date startDate, endDate;
    /** Null: the days of the index. */
    protected final Integer settlementDays;
    protected final Pillar.Choice pillarChoice;
    protected final boolean endOfMonth;
    /** Null: as set for all coupons. */
    protected final Boolean useIndexedCoupons;
    /** Null: the convention of the index. */
    protected final BusinessDayConvention floatConvention;
    /** Empty: discount with the curve that is bootstrapped. */
    protected final Handle< YieldTermStructure > discountHandle;
    protected final RelinkableHandle< YieldTermStructure > discountRelinkableHandle =
            new RelinkableHandle< YieldTermStructure >(null);
    /** Of the floating coupons; null: the default one. */
    protected final FloatingRateCouponPricer couponPricer;
    protected VanillaSwap swap;
    protected final RelinkableHandle< YieldTermStructure > termStructureHandle =
            new RelinkableHandle< YieldTermStructure >(null);

    //
    // public constructors
    //

    public SwapRateHelper(final Handle< Quote > rate, final SwapIndex swapIndex) {
        this(rate, swapIndex, new Handle< Quote >(), new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final Handle< Quote > rate, final SwapIndex swapIndex, final Handle< Quote > spread) {
        this(rate, swapIndex, spread, new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final Handle< Quote > rate, final SwapIndex swapIndex, final Handle< Quote > spread,
            final Period fwdStart) {
        this(rate, swapIndex, spread, fwdStart, new Handle< YieldTermStructure >(),
                Pillar.Choice.LastRelevantDate, new Date(), false, null, null);
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final SwapIndex swapIndex) {
        this(new Handle< Quote >(new SimpleQuote(rate)), swapIndex, new Handle< Quote >(), new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final SwapIndex swapIndex, final Handle< Quote > spread) {
        this(new Handle< Quote >(new SimpleQuote(rate)), swapIndex, spread, new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final SwapIndex swapIndex, final Handle< Quote > spread,
            final Period fwdStart) {
        this(new Handle< Quote >(new SimpleQuote(rate)), swapIndex, spread, fwdStart, new Handle< YieldTermStructure >(),
                Pillar.Choice.LastRelevantDate, new Date(), false, null, null);
    }

    /**
     * For the swap behind an index.
     *
     * @see #SwapRateHelper(Handle, Period, Calendar, Frequency, BusinessDayConvention, DayCounter, IborIndex, Handle,
     *      Period, Handle, Integer, Pillar.Choice, Date, boolean, Boolean, BusinessDayConvention, FloatingRateCouponPricer)
     */
    public SwapRateHelper(final Handle< Quote > rate, final SwapIndex swapIndex, final Handle< Quote > spread,
            final Period fwdStart, final Handle< YieldTermStructure > discountingCurve,
            final Pillar.Choice pillar, final Date customPillarDate, final boolean endOfMonth,
            final Boolean useIndexedCoupons, final FloatingRateCouponPricer couponPricer) {
        this(rate, swapIndex.tenor(), swapIndex.fixingCalendar(), swapIndex.fixedLegTenor().frequency(),
                swapIndex.fixedLegConvention(), swapIndex.dayCounter(), swapIndex.iborIndex(), spread, fwdStart,
                discountingCurve, null, pillar, customPillarDate, endOfMonth, useIndexedCoupons, null, couponPricer);
    }

    public SwapRateHelper(final Handle< Quote > rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex) {
        this(rate, tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex,
                new Handle< Quote >(), new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final Handle< Quote > rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread) {
        this(rate, tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final Handle< Quote > rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Period fwdStart) {
        this(rate, tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                fwdStart, new Handle< YieldTermStructure >(), null);
    }

    public SwapRateHelper(final Handle< Quote > rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Period fwdStart,
            final Handle< YieldTermStructure > discountingCurve) {
        this(rate, tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                fwdStart, discountingCurve, null);
    }

    public SwapRateHelper(final Handle< Quote > rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Period fwdStart,
            final Handle< YieldTermStructure > discountingCurve, final FloatingRateCouponPricer couponPricer) {
        this(rate, tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                fwdStart, discountingCurve, null, Pillar.Choice.LastRelevantDate, new Date(), false, null, null,
                couponPricer);
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex) {
        this(new Handle< Quote >(new SimpleQuote(rate)), tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex,
                new Handle< Quote >(), new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread) {
        this(new Handle< Quote >(new SimpleQuote(rate)), tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                new Period(0, TimeUnit.Days));
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Period fwdStart) {
        this(new Handle< Quote >(new SimpleQuote(rate)), tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                fwdStart, new Handle< YieldTermStructure >(), null);
    }

    public SwapRateHelper(final /*@Rate*/ double rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Period fwdStart,
            final Handle< YieldTermStructure > discountingCurve, final FloatingRateCouponPricer couponPricer) {
        this(new Handle< Quote >(new SimpleQuote(rate)), tenor, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                fwdStart, discountingCurve, null, Pillar.Choice.LastRelevantDate, new Date(), false, null, null,
                couponPricer);
    }

    /**
     * For a swap with a tenor, which starts a number of days after the evaluation date.
     *
     * @param spread            on the floating leg; empty for none
     * @param fwdStart          from the spot date to the start of the swap
     * @param discountingCurve  empty: discount with the curve that is bootstrapped
     * @param settlementDays    null: the fixing days of the index
     * @param customPillarDate  for {@link Pillar.Choice#CustomDate} only
     * @param endOfMonth        of both schedules
     * @param useIndexedCoupons null: as set for all coupons
     * @param floatConvention   null: that of the index
     * @param couponPricer      of the floating coupons, so that the curve is bootstrapped with the method that later
     *                          values the swaps; null for the default one
     */
    public SwapRateHelper(final Handle< Quote > rate, final Period tenor, final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Period fwdStart,
            final Handle< YieldTermStructure > discountingCurve, final Integer settlementDays, final Pillar.Choice pillar,
            final Date customPillarDate, final boolean endOfMonth, final Boolean useIndexedCoupons,
            final BusinessDayConvention floatConvention, final FloatingRateCouponPricer couponPricer) {
        super(rate);
        try ( final var construction = new HelperConstruction(() -> swap) ) {
            this.tenor = tenor;
            this.startDate = new Date();
            this.endDate = new Date();
            this.settlementDays = settlementDays;
            this.fwdStart = fwdStart;
            this.calendar = calendar;
            this.fixedConvention = fixedConvention;
            this.fixedFrequency = fixedFrequency;
            this.fixedDayCount = fixedDayCount;
            this.iborIndex = iborIndex.clone(termStructureHandle).currentLink();
            construction.trackIndex(this.iborIndex, iborIndex, termStructureHandle);
            this.spread = spread;
            this.discountHandle = discountingCurve;
            this.pillarChoice = pillar;
            this.endOfMonth = endOfMonth;
            this.useIndexedCoupons = useIndexedCoupons;
            this.floatConvention = floatConvention;
            this.couponPricer = couponPricer;
            initialize(customPillarDate);
            construction.complete();
        }
    }

    public SwapRateHelper(final Handle< Quote > rate, final Date startDate, final Date endDate,
            final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex) {
        this(rate, startDate, endDate, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex,
                new Handle< Quote >());
    }

    public SwapRateHelper(final Handle< Quote > rate, final Date startDate, final Date endDate,
            final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread) {
        this(rate, startDate, endDate, calendar, fixedFrequency, fixedConvention, fixedDayCount, iborIndex, spread,
                new Handle< YieldTermStructure >(), Pillar.Choice.LastRelevantDate, new Date(), false, null, null, null);
    }

    /**
     * For a swap between two dates, which the evaluation date does not move. For the arguments see the constructor
     * with a tenor.
     */
    public SwapRateHelper(final Handle< Quote > rate, final Date startDate, final Date endDate,
            final Calendar calendar, final Frequency fixedFrequency,
            final BusinessDayConvention fixedConvention, final DayCounter fixedDayCount, final IborIndex iborIndex,
            final Handle< Quote > spread, final Handle< YieldTermStructure > discountingCurve, final Pillar.Choice pillar,
            final Date customPillarDate, final boolean endOfMonth, final Boolean useIndexedCoupons,
            final BusinessDayConvention floatConvention, final FloatingRateCouponPricer couponPricer) {
        super(rate, false);
        try ( final var construction = new HelperConstruction(() -> swap) ) {
            QL.require(fixedFrequency != Frequency.Once,
                    "fixedFrequency == Once is not supported when passing explicit startDate and endDate");
            this.tenor = new Period();
            this.startDate = Dates.copy(startDate);
            this.endDate = Dates.copy(endDate);
            this.settlementDays = null;
            this.fwdStart = new Period(0, TimeUnit.Days);
            this.calendar = calendar;
            this.fixedConvention = fixedConvention;
            this.fixedFrequency = fixedFrequency;
            this.fixedDayCount = fixedDayCount;
            this.iborIndex = iborIndex.clone(termStructureHandle).currentLink();
            construction.trackIndex(this.iborIndex, iborIndex, termStructureHandle);
            this.spread = spread;
            this.discountHandle = discountingCurve;
            this.pillarChoice = pillar;
            this.endOfMonth = endOfMonth;
            this.useIndexedCoupons = useIndexedCoupons;
            this.floatConvention = floatConvention;
            this.couponPricer = couponPricer;
            initialize(customPillarDate);
            construction.complete();
        }
    }

    private void initialize(final Date customPillarDate) {
        // the curve that is bootstrapped must not notify: it would interfere with the bootstrap
        termStructureHandle.deleteObserver(iborIndex);

        iborIndex.addObserver(this);
        spread.addObserver(this);
        discountHandle.addObserver(this);
        if ( couponPricer != null ) {
            couponPricer.addObserver(this);
        }

        this.pillarDate = Dates.copy(customPillarDate);
        initializeDates();
    }

    //
    // protected methods
    //

    @Override
    protected void initializeDates() {
        // The spread is not passed on: it is a quote and can change. The discount curve may be linked later, so the
        // swap gets a handle of its own for it.
        final MakeVanillaSwap make = new MakeVanillaSwap(tenor, iborIndex, 0.0, fwdStart)
                .withEffectiveDate(startDate)
                .withTerminationDate(endDate)
                .withDiscountingTermStructure(discountRelinkableHandle)
                .withFixedLegDayCount(fixedDayCount)
                .withFixedLegTenor(fixedFrequency == Frequency.Once ? tenor : new Period(fixedFrequency))
                .withFixedLegConvention(fixedConvention)
                .withFixedLegTerminationDateConvention(fixedConvention)
                .withFixedLegCalendar(calendar)
                .withFixedLegEndOfMonth(endOfMonth)
                .withFloatingLegCalendar(calendar)
                .withFloatingLegEndOfMonth(endOfMonth)
                .withIndexedCoupons(useIndexedCoupons);
        if ( floatConvention != null ) {
            make.withFloatingLegConvention(floatConvention).withFloatingLegTerminationDateConvention(floatConvention);
        }
        if ( startDate.isNull() && settlementDays != null ) {
            make.withSettlementDays(settlementDays);
        }
        this.swap = make.value();

        if ( couponPricer != null ) {
            PricerSetter.setCouponPricer(swap.floatingLeg(), couponPricer);
        }

        // The coupons observe nothing: impliedQuote() calls deepUpdate(), and the bootstrap has less to notify.
        SimplifyNotificationGraph.simplifyNotificationGraph(swap, true);

        this.earliestDate = swap.startDate();
        this.maturityDate = swap.maturityDate();
        // the last floating coupon can need the curve after the swap's maturity
        this.latestRelevantDate = swap.floatingLeg().last() instanceof final IborCoupon lastCoupon
                ? Date.max(maturityDate, lastCoupon.fixingEndDate())
                : maturityDate;
        setPillarDate(pillarChoice);
    }

    /**
     * Do not set the relinkable handle as an observer. Force recalculation when needed
     *
     * @param t
     * @see org.jquantlib.termstructures.BootstrapHelper#setTermStructure
     */
    @Override
    public void setTermStructure(final YieldTermStructure t) {
        // do not set the relinkable handle as an observer (matches C++
        // ratehelpers.cpp:616-630); observer=false guarantees we don't get
        // notifications from the bootstrap curve mid-iteration.
        this.termStructureHandle.linkTo(t, false);
        // Route the exogenous discount handle into the relinkable handle that
        // backs the swap pricing engine. When no exogenous curve was provided,
        // fall back to the bootstrap curve itself (single-curve default).
        if ( this.discountHandle.empty() ) {
            this.discountRelinkableHandle.linkTo(t, false);
        } else {
            this.discountRelinkableHandle.linkTo(this.discountHandle.currentLink(), false);
        }
        super.setTermStructure(t);
    }

    /**
     * @see org.jquantlib.termstructures.BootstrapHelper#getImpliedQuote()
     */
    @Override
    public /*@Real*/ double impliedQuote() /* @ReadOnly */ {
        QL.require(termStructure != null, "term structure not set");

        // we didn't register as observers - force calculation
        swap.deepUpdate();

        // weak implementation... to be improved
        /*@Real*/
        final double floatingLegNPV = swap.floatingLegNPV();
        /*@Spread*/
        final double spread = this.spread.empty() ? 0.0 : this.spread.currentLink().value();
        /*@Real*/
        final double spreadNPV = swap.floatingLegBPS() / basisPoint * spread;
        /*@Real*/
        final double totNPV = -(floatingLegNPV + spreadNPV);
        /*@Real*/
        final double result = totNPV / (swap.fixedLegBPS() / basisPoint);
        return result;
    }

    public /*@Spread*/ double spread() /* @ReadOnly */ {
        return this.spread.empty() ? 0.0 : spread.currentLink().value();
    }

    public VanillaSwap swap() /* @ReadOnly */ {
        return this.swap;
    }

    public final Period forwardStart() /* @ReadOnly */ {
        return this.fwdStart;
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< SwapRateHelper > v = (pv != null) ? pv.visitor(SwapRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

}
