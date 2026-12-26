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
    \brief overnight-ibor basis swap rate helper
*/

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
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
 * Rate helper for bootstrapping over overnight-ibor basis swaps.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/basisswapratehelpers.hpp:99-183}.
 * <p>
 * The swap is assumed to pay the overnight rate + basis and receive the ibor rate. The helper bootstraps the forecast
 * curve of the ibor index; the overnight index must already have one. With {@code bootstrapBaseCurve = true} it is the
 * other way round. An exogenous discount curve may be provided; if not, the curve being bootstrapped is used for
 * discounting.
 */
public class OvernightIborBasisSwapRateHelper extends RelativeDateRateHelper {

    private static final double BASIS_POINT = 1.0e-4;

    // -------------------------------------------------------------------------
    // Fields
    // -------------------------------------------------------------------------

    protected final Period tenor_;
    protected final int settlementDays_;
    protected final Calendar calendar_;
    protected final BusinessDayConvention convention_;
    protected final boolean endOfMonth_;

    protected final OvernightIndex baseIndex_;
    protected final IborIndex otherIndex_;
    protected final Handle< YieldTermStructure > discountHandle_;
    protected final boolean bootstrapBaseCurve_;
    protected final int paymentLag_;
    /** Null for the tenor of the ibor index. */
    protected final Frequency overnightPaymentFrequency_;
    /** Null for the global setting of {@link IborCoupon}. */
    protected final Boolean useIndexedCoupons_;
    protected final DateGeneration.Rule rule_;
    protected final RateAveraging.Type averagingMethod_;
    protected final boolean telescopicValueDates_;
    protected final boolean basisOnIborLeg_;
    protected final StubIndexSelection iborStubIndexSelection_;
    protected final RelinkableHandle< YieldTermStructure > termStructureHandle_ = new RelinkableHandle<>(null);
    protected final RelinkableHandle< YieldTermStructure > discountRelinkableHandle_ = new RelinkableHandle<>(null);
    protected Swap swap_;

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    /** Discounts with the curve that is bootstrapped, that of {@code otherIndex}. */
    public OvernightIborBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int settlementDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex baseIndex, final IborIndex otherIndex) {
        this(basis, tenor, settlementDays, calendar, convention, endOfMonth, baseIndex, otherIndex, new Handle<>());
    }

    /** Bootstraps the curve of {@code otherIndex}. */
    public OvernightIborBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int settlementDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex baseIndex, final IborIndex otherIndex, final Handle< YieldTermStructure > discountHandle) {
        this(basis, tenor, settlementDays, calendar, convention, endOfMonth, baseIndex, otherIndex, discountHandle,
                false);
    }

    /** With compounded overnight coupons that pay when the ibor coupons do, and the basis on the overnight leg. */
    public OvernightIborBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int settlementDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex baseIndex, final IborIndex otherIndex, final Handle< YieldTermStructure > discountHandle,
            final boolean bootstrapBaseCurve) {
        this(basis, tenor, settlementDays, calendar, convention, endOfMonth, baseIndex, otherIndex, discountHandle,
                bootstrapBaseCurve, 0, null, null, DateGeneration.Rule.Backward, RateAveraging.Type.Compound, false,
                false, new StubIndexSelection());
    }

    /**
     * @param basis                     quoted basis spread
     * @param tenor                     swap tenor
     * @param settlementDays            settlement-lag in days
     * @param calendar                  calendar
     * @param convention                business-day convention
     * @param endOfMonth                end-of-month flag
     * @param baseIndex                 overnight base index
     * @param otherIndex                ibor index
     * @param discountHandle            exogenous discount curve (empty = use the bootstrapped curve)
     * @param bootstrapBaseCurve        true: bootstrap the curve of the overnight index
     * @param paymentLag                of both legs, in days
     * @param overnightPaymentFrequency null for the tenor of the ibor index; {@link Frequency#NoFrequency} for a single
     *                                  overnight coupon
     * @param useIndexedCoupons         null for the global setting of {@link IborCoupon}
     * @param rule                      of the schedules of both legs
     * @param averagingMethod           of the overnight coupons
     * @param telescopicValueDates      for compounded overnight coupons only
     * @param basisOnIborLeg            true: the quote is a margin on the ibor leg
     * @param iborStubIndexSelection    the indexes of a broken period of the ibor leg. They have forecast curves of
     *                                  their own, so {@code bootstrapBaseCurve} must be true unless it is empty
     */
    public OvernightIborBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor, final int settlementDays,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex baseIndex, final IborIndex otherIndex, final Handle< YieldTermStructure > discountHandle,
            final boolean bootstrapBaseCurve, final int paymentLag, final Frequency overnightPaymentFrequency,
            final Boolean useIndexedCoupons, final DateGeneration.Rule rule, final RateAveraging.Type averagingMethod,
            final boolean telescopicValueDates, final boolean basisOnIborLeg,
            final StubIndexSelection iborStubIndexSelection) {

        super(basis);
        try ( final var construction = new HelperConstruction() ) {
            tenor_ = tenor;
            settlementDays_ = settlementDays;
            calendar_ = calendar;
            convention_ = convention;
            endOfMonth_ = endOfMonth;
            discountHandle_ = discountHandle;
            bootstrapBaseCurve_ = bootstrapBaseCurve;
            paymentLag_ = paymentLag;
            overnightPaymentFrequency_ = overnightPaymentFrequency;
            useIndexedCoupons_ = useIndexedCoupons;
            rule_ = rule;
            averagingMethod_ = averagingMethod;
            telescopicValueDates_ = telescopicValueDates;
            basisOnIborLeg_ = basisOnIborLeg;
            iborStubIndexSelection_ = iborStubIndexSelection;

            QL.require(baseIndex != null, "null base overnight index");
            QL.require(otherIndex != null, "null other ibor index");
            QL.require(bootstrapBaseCurve_ || iborStubIndexSelection_.empty(),
                    "stub index conventions are not supported on the leg whose forecast curve is being bootstrapped");

            // Clone the index whose forecast curve we want to bootstrap
            if ( bootstrapBaseCurve_ ) {
                baseIndex_ = (OvernightIndex) baseIndex.clone(termStructureHandle_).currentLink();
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
            for ( final IborIndex candidate : iborStubIndexSelection_.indices() ) {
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

        final Schedule overnightSchedule = schedule(terminationDate, overnightPaymentFrequency_ != null
                ? new Period(overnightPaymentFrequency_) : otherIndex_.tenor());
        final Leg baseLeg = new OvernightLeg(overnightSchedule, baseIndex_).withNotionals(100.0)
                .withPaymentLag(paymentLag_)
                .withTelescopicValueDates(telescopicValueDates_ && averagingMethod_ == RateAveraging.Type.Compound)
                .withAveragingMethod(averagingMethod_).leg();

        // an ibor leg pays one coupon per fixing, so its payment frequency is the tenor of its own index
        final Schedule iborSchedule = schedule(terminationDate, otherIndex_.tenor());
        final Leg otherLeg = new IborLeg(iborSchedule, otherIndex_).withNotionals(100.0).withPaymentLag(paymentLag_)
                .withIndexedCoupons(useIndexedCoupons_).withStubIndexSelection(iborStubIndexSelection_).Leg();

        maturityDate = Date.max(overnightSchedule.endDate(), iborSchedule.endDate());
        final Date lastFixingDate = ((OvernightIndexedCoupon) baseLeg.last()).fixingDate();
        latestRelevantDate = Date.max(maturityDate, baseLeg.last().date(), otherLeg.last().date(),
                baseIndex_.maturityDate(baseIndex_.valueDate(lastFixingDate)),
                ((IborCoupon) otherLeg.last()).fixingEndDate());
        pillarDate = latestRelevantDate;

        swap_ = new Swap(baseLeg, otherLeg);
        swap_.setPricingEngine(new DiscountingSwapEngine(discountRelinkableHandle_));
    }

    private Schedule schedule(final Date terminationDate, final Period paymentTenor) {
        return new MakeSchedule(earliestDate, terminationDate, paymentTenor, calendar_, convention_)
                .endOfMonth(endOfMonth_).withRule(rule_).schedule();
    }

    @Override
    public void setTermStructure(final YieldTermStructure t) {
        // do not observe the curve: the bootstrap asks for a new calculation when it needs one
        termStructureHandle_.linkTo(t, false);
        discountRelinkableHandle_.linkTo(discountHandle_.empty() ? t : discountHandle_.currentLink(), false);
        super.setTermStructure(t);
    }

    @Override
    public double impliedQuote() {
        swap_.deepUpdate();
        return -(swap_.NPV() / swap_.legBPS(basisOnIborLeg_ ? 1 : 0)) * BASIS_POINT;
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
        final Visitor< OvernightIborBasisSwapRateHelper > v =
                (pv != null) ? pv.visitor(OvernightIborBasisSwapRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
