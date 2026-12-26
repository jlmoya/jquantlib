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

package org.jquantlib.experimental.termstructures;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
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
 * Rate helper for bootstrapping over overnight-overnight basis swaps.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/basisswapratehelpers.hpp:186-252}.
 * <p>
 * The swap is assumed to pay {@code baseIndex + basis} and receive {@code otherIndex}. The helper bootstraps the
 * forecast curve of either index; the other index must already have one. An exogenous discount curve may be provided; if
 * not, the curve being bootstrapped is used for discounting.
 * <p>
 * Both legs have the same schedule and payment lag, but each has its own averaging method: an averaged Fed Funds leg can
 * be exchanged for a compounded SOFR leg.
 */
public class OvernightOvernightBasisSwapRateHelper extends RelativeDateRateHelper {

    private static final double BASIS_POINT = 1.0e-4;

    protected final Period tenor_;
    protected final int settlementDays_;
    protected final Calendar calendar_;
    protected final BusinessDayConvention convention_;
    protected final boolean endOfMonth_;
    protected final OvernightIndex baseIndex_;
    protected final OvernightIndex otherIndex_;
    protected final Handle< YieldTermStructure > discountHandle_;
    protected final boolean bootstrapBaseCurve_;
    protected final int paymentLag_;
    protected final Frequency paymentFrequency_;
    protected final RateAveraging.Type baseAveragingMethod_;
    protected final RateAveraging.Type otherAveragingMethod_;
    protected final boolean telescopicValueDates_;
    protected final DateGeneration.Rule rule_;
    protected final RelinkableHandle< YieldTermStructure > termStructureHandle_ = new RelinkableHandle<>(null);
    protected final RelinkableHandle< YieldTermStructure > discountRelinkableHandle_ = new RelinkableHandle<>(null);
    protected Swap swap_;

    /** Discounts with the curve that is bootstrapped, that of {@code otherIndex}. */
    public OvernightOvernightBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int settlementDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final OvernightIndex baseIndex, final OvernightIndex otherIndex) {
        this(basis, tenor, settlementDays, calendar, convention, endOfMonth, baseIndex, otherIndex, new Handle<>(),
                false);
    }

    /** With annual payments and both legs compounded. */
    public OvernightOvernightBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int settlementDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final OvernightIndex baseIndex, final OvernightIndex otherIndex,
            final Handle< YieldTermStructure > discountHandle, final boolean bootstrapBaseCurve) {
        this(basis, tenor, settlementDays, calendar, convention, endOfMonth, baseIndex, otherIndex, discountHandle,
                bootstrapBaseCurve, 0, Frequency.Annual, RateAveraging.Type.Compound, RateAveraging.Type.Compound,
                false, DateGeneration.Rule.Backward);
    }

    /**
     * @param basis                quoted basis spread
     * @param tenor                swap tenor
     * @param settlementDays       settlement-lag in days
     * @param calendar             calendar
     * @param convention           business-day convention
     * @param endOfMonth           end-of-month flag
     * @param baseIndex            pays base + basis
     * @param otherIndex           receives other
     * @param discountHandle       exogenous discount curve (empty = use the bootstrapped curve)
     * @param bootstrapBaseCurve   true: bootstrap the curve of {@code baseIndex}; false: that of {@code otherIndex}
     * @param paymentLag           of both legs, in days
     * @param paymentFrequency     of both legs; {@link Frequency#NoFrequency} for a single coupon on each leg
     * @param baseAveragingMethod  of the coupons of the base leg
     * @param otherAveragingMethod of the coupons of the other leg
     * @param telescopicValueDates for compounded coupons only
     * @param rule                 of the schedule
     */
    public OvernightOvernightBasisSwapRateHelper(final Handle< Quote > basis, final Period tenor,
            final int settlementDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final OvernightIndex baseIndex, final OvernightIndex otherIndex,
            final Handle< YieldTermStructure > discountHandle, final boolean bootstrapBaseCurve, final int paymentLag,
            final Frequency paymentFrequency, final RateAveraging.Type baseAveragingMethod,
            final RateAveraging.Type otherAveragingMethod, final boolean telescopicValueDates,
            final DateGeneration.Rule rule) {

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
            paymentFrequency_ = paymentFrequency;
            baseAveragingMethod_ = baseAveragingMethod;
            otherAveragingMethod_ = otherAveragingMethod;
            telescopicValueDates_ = telescopicValueDates;
            rule_ = rule;

            QL.require(baseIndex != null, "null base overnight index");
            QL.require(otherIndex != null, "null other overnight index");

            // Clone the index whose forecast curve we want to bootstrap
            if ( bootstrapBaseCurve_ ) {
                baseIndex_ = (OvernightIndex) baseIndex.clone(termStructureHandle_).currentLink();
                construction.trackIndex(baseIndex_, baseIndex, termStructureHandle_);
                termStructureHandle_.deleteObserver(baseIndex_); // it would interfere with the bootstrap
                otherIndex_ = otherIndex;
            } else {
                baseIndex_ = baseIndex;
                otherIndex_ = (OvernightIndex) otherIndex.clone(termStructureHandle_).currentLink();
                construction.trackIndex(otherIndex_, otherIndex, termStructureHandle_);
                termStructureHandle_.deleteObserver(otherIndex_);
            }

            baseIndex_.addObserver(this);
            otherIndex_.addObserver(this);
            discountHandle_.addObserver(this);

            initializeDates();
            construction.complete();
        }
    }

    @Override
    protected void initializeDates() {
        final Date today = new Settings().evaluationDate();
        earliestDate = calendar_.advance(today, settlementDays_, TimeUnit.Days, BusinessDayConvention.Following, false);
        // unadjusted, to avoid a spurious stub
        final Date terminationDate = earliestDate.add(tenor_);

        final Schedule schedule = new MakeSchedule(earliestDate, terminationDate, new Period(paymentFrequency_),
                calendar_, convention_).endOfMonth(endOfMonth_).withRule(rule_).schedule();
        maturityDate = schedule.endDate();

        final Leg baseLeg = leg(schedule, baseIndex_, baseAveragingMethod_);
        final Leg otherLeg = leg(schedule, otherIndex_, otherAveragingMethod_);

        latestRelevantDate = Date.max(maturityDate, baseLeg.last().date(), otherLeg.last().date(),
                endOfLastFixing(baseLeg, baseIndex_), endOfLastFixing(otherLeg, otherIndex_));
        pillarDate = latestRelevantDate;

        swap_ = new Swap(baseLeg, otherLeg);
        swap_.setPricingEngine(new DiscountingSwapEngine(discountRelinkableHandle_));
    }

    private Leg leg(final Schedule schedule, final OvernightIndex index, final RateAveraging.Type averagingMethod) {
        return new OvernightLeg(schedule, index).withNotionals(100.0).withPaymentLag(paymentLag_)
                .withTelescopicValueDates(telescopicValueDates_ && averagingMethod == RateAveraging.Type.Compound)
                .withAveragingMethod(averagingMethod).leg();
    }

    private static Date endOfLastFixing(final Leg leg, final OvernightIndex index) {
        return index.maturityDate(index.valueDate(((OvernightIndexedCoupon) leg.last()).fixingDate()));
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
        return -(swap_.NPV() / swap_.legBPS(0)) * BASIS_POINT;
    }

    /** The swap whose basis on the first leg is the quote. */
    public Swap swap() {
        return swap_;
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< OvernightOvernightBasisSwapRateHelper > v =
                (pv != null) ? pv.visitor(OvernightOvernightBasisSwapRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
