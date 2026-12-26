/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2026 Kyrylo Protsenko

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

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
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.instruments.Swap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.RelativeDateRateHelper;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for funding margins over a compounded overnight rate.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/experimental/termstructures/overnightindexedfundingratehelper.hpp:43-103}.
 * <p>
 * The underlying instrument exchanges principal at the start and end and pays the overnight rate plus the quoted margin
 * periodically. All payments, including the principal exchanges, use the same payment lag.
 * <p>
 * The overnight rate is projected from an exogenous curve. The curve being bootstrapped discounts all cash flows.
 */
public class OvernightIndexedFundingRateHelper extends RelativeDateRateHelper {

    private static final double BASIS_POINT = 1.0e-4;

    private final Period tenor_;
    private final int settlementDays_;
    /** Null dates for a helper with a tenor. */
    private final Date startDate_;
    private final Date endDate_;
    private final Calendar calendar_;
    private final BusinessDayConvention convention_;
    private final boolean endOfMonth_;
    private final OvernightIndex overnightIndex_;
    private final Period paymentTenor_;
    private final DayCounter paymentDayCounter_;
    private final int paymentLag_;
    private final boolean telescopicValueDates_;
    private final DateGeneration.Rule rule_;
    private final Pillar.Choice pillarChoice_;
    private final RelinkableHandle< YieldTermStructure > discountRelinkableHandle_ = new RelinkableHandle<>(null);
    private Swap swap_;

    /** Without payment lag, with the pillar at the last relevant date. */
    public OvernightIndexedFundingRateHelper(final Handle< Quote > margin, final Period tenor,
            final int settlementDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final OvernightIndex overnightIndex, final Period paymentTenor,
            final DayCounter paymentDayCounter) {
        this(margin, tenor, settlementDays, calendar, convention, endOfMonth, overnightIndex, paymentTenor,
                paymentDayCounter, 0, false);
    }

    /** With the pillar at the last relevant date. */
    public OvernightIndexedFundingRateHelper(final Handle< Quote > margin, final Period tenor,
            final int settlementDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final OvernightIndex overnightIndex, final Period paymentTenor,
            final DayCounter paymentDayCounter, final int paymentLag, final boolean telescopicValueDates) {
        this(margin, tenor, settlementDays, calendar, convention, endOfMonth, overnightIndex, paymentTenor,
                paymentDayCounter, paymentLag, telescopicValueDates, DateGeneration.Rule.Backward,
                Pillar.Choice.LastRelevantDate, new Date());
    }

    /**
     * For an instrument that starts {@code settlementDays} after the evaluation date.
     *
     * @param margin               quoted margin over the compounded overnight rate
     * @param tenor                of the instrument
     * @param settlementDays       from the evaluation date to the start
     * @param calendar             of the schedule and of the payments
     * @param convention           of the schedule; payments move to the following business day
     * @param endOfMonth           end-of-month flag
     * @param overnightIndex       must have a forwarding curve
     * @param paymentTenor         the time between two interest payments
     * @param paymentDayCounter    of the interest; the one of the index if it is empty
     * @param paymentLag           of all payments, in days
     * @param telescopicValueDates makes the coupons faster to project
     * @param rule                 of the schedule
     * @param pillar               where the curve has its node
     * @param customPillarDate     for {@link Pillar.Choice#CustomDate}
     */
    public OvernightIndexedFundingRateHelper(final Handle< Quote > margin, final Period tenor,
            final int settlementDays, final Calendar calendar, final BusinessDayConvention convention,
            final boolean endOfMonth, final OvernightIndex overnightIndex, final Period paymentTenor,
            final DayCounter paymentDayCounter, final int paymentLag, final boolean telescopicValueDates,
            final DateGeneration.Rule rule, final Pillar.Choice pillar, final Date customPillarDate) {
        super(margin);
        try ( final var construction = new HelperConstruction() ) {
            tenor_ = tenor;
            settlementDays_ = settlementDays;
            startDate_ = new Date();
            endDate_ = new Date();
            calendar_ = calendar;
            convention_ = convention;
            endOfMonth_ = endOfMonth;
            overnightIndex_ = overnightIndex;
            paymentTenor_ = paymentTenor;
            paymentDayCounter_ = paymentDayCounter;
            paymentLag_ = paymentLag;
            telescopicValueDates_ = telescopicValueDates;
            rule_ = rule;
            pillarChoice_ = pillar;
            initialize(customPillarDate);
            construction.complete();
        }
    }

    /** Without payment lag, with the pillar at the last relevant date. */
    public OvernightIndexedFundingRateHelper(final Handle< Quote > margin, final Date startDate, final Date endDate,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex overnightIndex, final Period paymentTenor, final DayCounter paymentDayCounter) {
        this(margin, startDate, endDate, calendar, convention, endOfMonth, overnightIndex, paymentTenor,
                paymentDayCounter, 0, false);
    }

    /** With the pillar at the last relevant date. */
    public OvernightIndexedFundingRateHelper(final Handle< Quote > margin, final Date startDate, final Date endDate,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex overnightIndex, final Period paymentTenor, final DayCounter paymentDayCounter,
            final int paymentLag, final boolean telescopicValueDates) {
        this(margin, startDate, endDate, calendar, convention, endOfMonth, overnightIndex, paymentTenor,
                paymentDayCounter, paymentLag, telescopicValueDates, DateGeneration.Rule.Backward,
                Pillar.Choice.LastRelevantDate, new Date());
    }

    /**
     * For an instrument between two dates, which the evaluation date does not move. For the arguments see the
     * constructor with a tenor.
     */
    public OvernightIndexedFundingRateHelper(final Handle< Quote > margin, final Date startDate, final Date endDate,
            final Calendar calendar, final BusinessDayConvention convention, final boolean endOfMonth,
            final OvernightIndex overnightIndex, final Period paymentTenor, final DayCounter paymentDayCounter,
            final int paymentLag, final boolean telescopicValueDates, final DateGeneration.Rule rule,
            final Pillar.Choice pillar, final Date customPillarDate) {
        super(margin, false);
        try ( final var construction = new HelperConstruction() ) {
            tenor_ = new Period();
            settlementDays_ = Constants.NULL_NATURAL;
            startDate_ = startDate.clone();
            endDate_ = endDate.clone();
            calendar_ = calendar;
            convention_ = convention;
            endOfMonth_ = endOfMonth;
            overnightIndex_ = overnightIndex;
            paymentTenor_ = paymentTenor;
            paymentDayCounter_ = paymentDayCounter;
            paymentLag_ = paymentLag;
            telescopicValueDates_ = telescopicValueDates;
            rule_ = rule;
            pillarChoice_ = pillar;
            initialize(customPillarDate);
            construction.complete();
        }
    }

    private void initialize(final Date customPillarDate) {
        QL.require(overnightIndex_ != null, "null overnight index");
        QL.require(!overnightIndex_.termStructure().empty(), "the overnight index must have a forwarding curve");
        QL.require(paymentTenor_.length() > 0, "non-positive payment tenor");
        QL.require(paymentLag_ >= 0, "negative payment lag");

        overnightIndex_.addObserver(this);

        pillarDate = customPillarDate.clone();
        initializeDates();
    }

    @Override
    protected void initializeDates() {
        Date effectiveDate = startDate_;
        Date terminationDate = endDate_;
        if ( effectiveDate.isNull() ) {
            final Date today = new Settings().evaluationDate();
            effectiveDate = calendar_.advance(today, settlementDays_, TimeUnit.Days, BusinessDayConvention.Following,
                    false);
            terminationDate = effectiveDate.add(tenor_);
        }
        QL.require(effectiveDate.lt(terminationDate), "start date must be before end date");

        final Schedule schedule = new MakeSchedule(effectiveDate, terminationDate, paymentTenor_, calendar_,
                convention_).withTerminationDateConvention(convention_).endOfMonth(endOfMonth_).withRule(rule_)
                .schedule();
        final Leg overnightLeg = new OvernightLeg(schedule, overnightIndex_).withNotionals(100.0)
                .withPaymentDayCounter(paymentDayCounter_).withPaymentCalendar(calendar_)
                .withPaymentAdjustment(BusinessDayConvention.Following).withPaymentLag(paymentLag_)
                .withTelescopicValueDates(telescopicValueDates_).withAveragingMethod(RateAveraging.Type.Compound)
                .leg();

        final Date initialPaymentDate = calendar_.advance(schedule.startDate(), paymentLag_, TimeUnit.Days,
                BusinessDayConvention.Following, false);
        final Date finalPaymentDate = overnightLeg.last().date();
        final Leg exchangeLeg = new Leg();
        exchangeLeg.add(new SimpleCashFlow(100.0, initialPaymentDate));
        exchangeLeg.add(new SimpleCashFlow(-100.0, finalPaymentDate));

        earliestDate = schedule.startDate();
        maturityDate = schedule.endDate();

        final Date lastFixingDate = ((OvernightIndexedCoupon) overnightLeg.last()).fixingDate();
        latestRelevantDate = Date.max(finalPaymentDate,
                overnightIndex_.maturityDate(overnightIndex_.valueDate(lastFixingDate)));

        switch ( pillarChoice_ ) {
        case MaturityDate -> pillarDate = maturityDate;
        case LastRelevantDate -> pillarDate = latestRelevantDate;
        case CustomDate -> {
            QL.require(pillarDate.ge(earliestDate), "pillar date must not be before the start date");
            QL.require(pillarDate.le(latestRelevantDate), "pillar date must not be after the latest relevant date");
        }
        }
        latestDate = pillarDate;

        swap_ = new Swap(overnightLeg, exchangeLeg);
        swap_.setPricingEngine(new DiscountingSwapEngine(discountRelinkableHandle_, true));
    }

    @Override
    public void setTermStructure(final YieldTermStructure t) {
        // do not observe the curve: the bootstrap asks for a new calculation when it needs one
        discountRelinkableHandle_.linkTo(t, false);
        super.setTermStructure(t);
    }

    @Override
    public double impliedQuote() {
        QL.require(termStructure != null, "term structure not set");
        swap_.deepUpdate();
        return -(swap_.NPV() / swap_.legBPS(0)) * BASIS_POINT;
    }

    /** The overnight leg and the exchanges of principal. */
    public Swap swap() {
        return swap_;
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< OvernightIndexedFundingRateHelper > v =
                (pv != null) ? pv.visitor(OvernightIndexedFundingRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
