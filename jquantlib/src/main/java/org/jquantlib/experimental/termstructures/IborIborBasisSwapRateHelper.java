/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2021 StatPro Italia srl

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

/*! \file basisswapratehelpers.hpp/.cpp
    \brief ibor-ibor basis swap rate helper
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Swap;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.RelativeDateRateHelper;
import org.jquantlib.time.*;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over ibor-ibor basis swaps.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/basisswapratehelpers.hpp:36-96}.
 * <p>
 * The swap is assumed to pay {@code baseIndex + basis} and receive {@code otherIndex}. Set
 * {@code bootstrapBaseCurve = true} to bootstrap the forecast curve for {@code baseIndex} (the other index must already
 * have a forecast curve); set it to {@code false} to bootstrap the forecast curve for {@code otherIndex}. An exogenous
 * discount curve is required in both cases.
 */
public class IborIborBasisSwapRateHelper extends RelativeDateRateHelper {

    private static final double BASIS_POINT = 1.0e-4;

    // -------------------------------------------------------------------------
    // Fields
    // -------------------------------------------------------------------------

    protected final Period tenor_;
    protected final int settlementDays_;
    protected final Calendar calendar_;
    protected final BusinessDayConvention convention_;
    protected final boolean endOfMonth_;
    protected final Handle< YieldTermStructure > discountHandle_;
    protected final boolean bootstrapBaseCurve_;
    protected final RelinkableHandle< YieldTermStructure > termStructureHandle_ = new RelinkableHandle<>(null);
    /** Null for the global setting of {@link IborCoupon}. */
    protected final Boolean useIndexedCoupons_;
    protected final DateGeneration.Rule rule_;
    protected final int paymentLag_;
    protected final StubIndexSelection baseStubIndexSelection_;
    protected final StubIndexSelection otherStubIndexSelection_;
    protected final IborIndex baseIndex_;
    protected final IborIndex otherIndex_;
    protected Swap swap_;

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    /** With schedules that go backwards, without payment lag and without indexes for the stubs. */
    public IborIborBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int settlementDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseIndex, final IborIndex otherIndex, final Handle< YieldTermStructure > discountHandle,
            final boolean bootstrapBaseCurve) {
        this(basis, tenor, settlementDays, calendar, convention, endOfMonth, baseIndex, otherIndex, discountHandle,
                bootstrapBaseCurve, null, DateGeneration.Rule.Backward, 0, new StubIndexSelection(),
                new StubIndexSelection());
    }

    /**
     * @param basis                   quoted basis spread
     * @param tenor                   swap tenor
     * @param settlementDays          settlement-lag in days
     * @param calendar                calendar
     * @param convention              business-day convention for payment dates
     * @param endOfMonth              end-of-month adjustment flag
     * @param baseIndex               base ibor index (pays base + basis)
     * @param otherIndex              other ibor index (receives other)
     * @param discountHandle          exogenous discount curve
     * @param bootstrapBaseCurve      if true bootstrap base index forecast curve; if false bootstrap other index
     *                                forecast curve
     * @param useIndexedCoupons       null for the global setting of {@link IborCoupon}
     * @param rule                    of the schedules of both legs
     * @param paymentLag              of both legs, in days
     * @param baseStubIndexSelection  the indexes of a broken period of the base leg. They have forecast curves of their
     *                                own, so the selection must be empty for the leg whose curve is bootstrapped
     * @param otherStubIndexSelection the same for the other leg
     */
    public IborIborBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int settlementDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final IborIndex baseIndex, final IborIndex otherIndex, final Handle< YieldTermStructure > discountHandle,
            final boolean bootstrapBaseCurve, final Boolean useIndexedCoupons, final DateGeneration.Rule rule,
            final int paymentLag, final StubIndexSelection baseStubIndexSelection,
            final StubIndexSelection otherStubIndexSelection) {

        super(basis);
        try ( final var construction = new HelperConstruction() ) {
            tenor_ = tenor;
            settlementDays_ = settlementDays;
            calendar_ = calendar;
            convention_ = convention;
            endOfMonth_ = endOfMonth;
            discountHandle_ = discountHandle;
            bootstrapBaseCurve_ = bootstrapBaseCurve;
            useIndexedCoupons_ = useIndexedCoupons;
            rule_ = rule;
            paymentLag_ = paymentLag;
            baseStubIndexSelection_ = baseStubIndexSelection;
            otherStubIndexSelection_ = otherStubIndexSelection;

            QL.require(baseIndex != null, "null base ibor index");
            QL.require(otherIndex != null, "null other ibor index");
            QL.require((bootstrapBaseCurve_ ? baseStubIndexSelection_ : otherStubIndexSelection_).empty(),
                    "stub index conventions are not supported on the leg whose forecast curve is being bootstrapped");

            // Clone the index whose forecast curve we want to bootstrap
            if ( bootstrapBaseCurve_ ) {
                baseIndex_ = baseIndex.clone(termStructureHandle_).currentLink();
                construction.trackIndex(baseIndex_, baseIndex, termStructureHandle_);
                termStructureHandle_.deleteObserver(baseIndex_); // it would interfere with the bootstrap
                otherIndex_ = otherIndex;
            } else {
                baseIndex_ = baseIndex;
                otherIndex_ = otherIndex.clone(termStructureHandle_).currentLink();
                construction.trackIndex(otherIndex_, otherIndex, termStructureHandle_);
                termStructureHandle_.deleteObserver(otherIndex_);
            }

            baseIndex_.addObserver(this);
            otherIndex_.addObserver(this);
            discountHandle_.addObserver(this);
            for ( final IborIndex candidate : baseStubIndexSelection_.indices() ) {
                candidate.addObserver(this);
            }
            for ( final IborIndex candidate : otherStubIndexSelection_.indices() ) {
                candidate.addObserver(this);
            }

            initializeDates();
            construction.complete();
        }
    }

    // -------------------------------------------------------------------------
    // RelativeDateRateHelper interface
    // -------------------------------------------------------------------------

    @Override
    protected void initializeDates() {
        final Date today = new Settings().evaluationDate();
        earliestDate = calendar_.advance(today, settlementDays_, TimeUnit.Days, BusinessDayConvention.Following, false);
        // unadjusted, to avoid a spurious stub
        final Date terminationDate = earliestDate.add(tenor_);

        final Schedule baseSchedule = schedule(terminationDate, baseIndex_);
        final Leg baseLeg = leg(baseSchedule, baseIndex_, baseStubIndexSelection_);
        final Schedule otherSchedule = schedule(terminationDate, otherIndex_);
        final Leg otherLeg = leg(otherSchedule, otherIndex_, otherStubIndexSelection_);

        maturityDate = Date.max(baseSchedule.endDate(), otherSchedule.endDate());
        latestRelevantDate = Date.max(maturityDate, baseLeg.last().date(), otherLeg.last().date(),
                ((IborCoupon) baseLeg.last()).fixingEndDate(), ((IborCoupon) otherLeg.last()).fixingEndDate());
        pillarDate = latestRelevantDate;

        swap_ = new Swap(baseLeg, otherLeg);
        swap_.setPricingEngine(new DiscountingSwapEngine(discountHandle_));
    }

    private Schedule schedule(final Date terminationDate, final IborIndex index) {
        return new MakeSchedule(earliestDate, terminationDate, index.tenor(), calendar_, convention_)
                .endOfMonth(endOfMonth_).withRule(rule_).schedule();
    }

    private Leg leg(final Schedule schedule, final IborIndex index, final StubIndexSelection stubs) {
        return new IborLeg(schedule, index).withNotionals(100.0).withPaymentLag(paymentLag_)
                .withIndexedCoupons(useIndexedCoupons_).withStubIndexSelection(stubs).Leg();
    }

    @Override
    public void setTermStructure(final YieldTermStructure t) {
        termStructureHandle_.linkTo(t, false /* do not register as observer */);
        super.setTermStructure(t);
    }

    @Override
    public double impliedQuote() {
        swap_.deepUpdate();
        return -(swap_.NPV() / swap_.legBPS(0)) * BASIS_POINT;
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    /**
     * Returns the internal bootstrap swap instrument.
     */
    public Swap swap() {
        return swap_;
    }

    // -------------------------------------------------------------------------
    // PolymorphicVisitable
    // -------------------------------------------------------------------------

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< IborIborBasisSwapRateHelper > v =
                (pv != null) ? pv.visitor(IborIborBasisSwapRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
