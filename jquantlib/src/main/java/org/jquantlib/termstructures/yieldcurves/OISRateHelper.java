/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2009, 2012 Roland Lichters
 Copyright (C) 2009, 2012 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.SimplifyNotificationGraph;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Rate helper for bootstrapping over Overnight Indexed Swap rates.
 *
 * @author JQuantLib migration team
 * @category termstructures
 */
public class OISRateHelper extends RelativeDateRateHelper {

    private static final double BASIS_POINT = 1.0e-4;

    protected final int settlementDays_;
    protected final Period tenor_;
    /** The null date for a swap with a tenor. */
    protected final Date startDate_;
    protected final Date endDate_;
    /** The index of the caller, forecasting from the curve that is bootstrapped. */
    protected final OvernightIndex overnightIndex_;
    protected final Handle< YieldTermStructure > discountHandle_;
    protected final boolean telescopicValueDates_;
    protected final int paymentLag_;
    protected final BusinessDayConvention paymentConvention_;
    protected final Frequency paymentFrequency_;
    protected final Calendar paymentCalendar_;
    protected final Period forwardStart_;
    protected final Handle< Quote > overnightSpread_;
    protected final Pillar.Choice pillarChoice_;
    protected final RateAveraging.Type averagingMethod_;
    protected final Boolean endOfMonth_;
    protected final Frequency fixedPaymentFrequency_;
    protected final Calendar fixedCalendar_;
    protected final Calendar overnightCalendar_;
    protected final BusinessDayConvention convention_;
    protected final DayCounter fixedDayCount_;
    protected final int lookbackDays_;
    protected final int lockoutDays_;
    protected final boolean applyObservationShift_;
    protected final FloatingRateCouponPricer pricer_;
    protected final DateGeneration.Rule rule_;
    protected final RelinkableHandle< YieldTermStructure > termStructureHandle_ = new RelinkableHandle<>();
    protected final RelinkableHandle< YieldTermStructure > discountRelinkableHandle_ = new RelinkableHandle<>();
    protected OvernightIndexedSwap swap_;

    //
    // public constructors
    //

    public OISRateHelper(final int settlementDays, final Period tenor, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex) {
        this(settlementDays, tenor, fixedRate, overnightIndex, new Handle< YieldTermStructure >(), false, 0,
                BusinessDayConvention.Following, Frequency.Annual, new Calendar(), new Period(0, TimeUnit.Days),
                new Handle< Quote >(), Pillar.Choice.LastRelevantDate, new Date(), RateAveraging.Type.Compound);
    }

    public OISRateHelper(final int settlementDays, final Period tenor, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex, final Handle< YieldTermStructure > discountingCurve,
            final boolean telescopicValueDates, final int paymentLag, final BusinessDayConvention paymentConvention,
            final Frequency paymentFrequency, final Calendar paymentCalendar, final Period forwardStart,
            final Handle< Quote > overnightSpread, final Pillar.Choice pillar, final Date customPillarDate,
            final RateAveraging.Type averagingMethod) {
        this(settlementDays, tenor, fixedRate, overnightIndex, discountingCurve, telescopicValueDates, paymentLag,
                paymentConvention, paymentFrequency, paymentCalendar, forwardStart, overnightSpread, pillar,
                customPillarDate, averagingMethod, null, null, new Calendar(), Constants.NULL_NATURAL, 0, false, null,
                DateGeneration.Rule.Backward, new Calendar(), BusinessDayConvention.ModifiedFollowing,
                new DayCounter());
    }

    /** With the day counter of the index on the fixed leg. */
    public OISRateHelper(final int settlementDays, final Period tenor, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex, final Handle< YieldTermStructure > discountingCurve,
            final boolean telescopicValueDates, final int paymentLag, final BusinessDayConvention paymentConvention,
            final Frequency paymentFrequency, final Calendar paymentCalendar, final Period forwardStart,
            final Handle< Quote > overnightSpread, final Pillar.Choice pillar, final Date customPillarDate,
            final RateAveraging.Type averagingMethod, final Boolean endOfMonth,
            final Frequency fixedPaymentFrequency, final Calendar fixedCalendar, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift, final FloatingRateCouponPricer pricer,
            final DateGeneration.Rule rule, final Calendar overnightCalendar,
            final BusinessDayConvention convention) {
        this(settlementDays, tenor, fixedRate, overnightIndex, discountingCurve, telescopicValueDates, paymentLag,
                paymentConvention, paymentFrequency, paymentCalendar, forwardStart, overnightSpread, pillar,
                customPillarDate, averagingMethod, endOfMonth, fixedPaymentFrequency, fixedCalendar, lookbackDays,
                lockoutDays, applyObservationShift, pricer, rule, overnightCalendar, convention, new DayCounter());
    }

    /**
     * For a swap with a tenor, which starts a number of days after the evaluation date.
     *
     * @param settlementDays        {@link Constants#NULL_NATURAL} for those that {@link MakeOIS} takes for the index
     * @param discountingCurve      empty: discount with the curve that is bootstrapped
     * @param overnightSpread       a spread on the overnight leg; empty for none
     * @param customPillarDate      for {@link Pillar.Choice#CustomDate} only
     * @param endOfMonth            null: only for a swap that starts at the end of a month
     * @param fixedPaymentFrequency null: that of the overnight leg
     * @param fixedCalendar         empty: that of the index
     * @param lookbackDays          {@link Constants#NULL_NATURAL} for the fixing days of the index
     * @param pricer                null: the default one of the coupons
     * @param overnightCalendar     empty: that of the index
     * @param convention            of both schedules
     * @param fixedDayCount         empty: that of the index
     */
    public OISRateHelper(final int settlementDays, final Period tenor, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex, final Handle< YieldTermStructure > discountingCurve,
            final boolean telescopicValueDates, final int paymentLag, final BusinessDayConvention paymentConvention,
            final Frequency paymentFrequency, final Calendar paymentCalendar, final Period forwardStart,
            final Handle< Quote > overnightSpread, final Pillar.Choice pillar, final Date customPillarDate,
            final RateAveraging.Type averagingMethod, final Boolean endOfMonth,
            final Frequency fixedPaymentFrequency, final Calendar fixedCalendar, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift, final FloatingRateCouponPricer pricer,
            final DateGeneration.Rule rule, final Calendar overnightCalendar,
            final BusinessDayConvention convention, final DayCounter fixedDayCount) {
        super(fixedRate);
        try ( final var construction = new HelperConstruction(() -> swap_) ) {
            this.settlementDays_ = settlementDays;
            this.tenor_ = tenor;
            this.startDate_ = new Date();
            this.endDate_ = new Date();
            this.forwardStart_ = forwardStart;
            this.overnightIndex_ = (OvernightIndex) overnightIndex.clone(termStructureHandle_).currentLink();
            construction.trackIndex(this.overnightIndex_, overnightIndex, termStructureHandle_);
            this.discountHandle_ = discountingCurve;
            this.telescopicValueDates_ = telescopicValueDates;
            this.paymentLag_ = paymentLag;
            this.paymentConvention_ = paymentConvention;
            this.paymentFrequency_ = paymentFrequency;
            this.paymentCalendar_ = paymentCalendar;
            this.overnightSpread_ = overnightSpread;
            this.pillarChoice_ = pillar;
            this.averagingMethod_ = averagingMethod;
            this.endOfMonth_ = endOfMonth;
            this.fixedPaymentFrequency_ = fixedPaymentFrequency;
            this.fixedCalendar_ = fixedCalendar;
            this.lookbackDays_ = lookbackDays;
            this.lockoutDays_ = lockoutDays;
            this.applyObservationShift_ = applyObservationShift;
            this.pricer_ = pricer;
            this.rule_ = rule;
            this.overnightCalendar_ = overnightCalendar;
            this.convention_ = convention;
            this.fixedDayCount_ = fixedDayCount;
            initialize(customPillarDate);
            construction.complete();
        }
    }

    public OISRateHelper(final Date startDate, final Date endDate, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex) {
        this(startDate, endDate, fixedRate, overnightIndex, new Handle< YieldTermStructure >(), false, 0,
                BusinessDayConvention.Following, Frequency.Annual, new Calendar(),
                new Handle< Quote >(), Pillar.Choice.LastRelevantDate, new Date(), RateAveraging.Type.Compound);
    }

    public OISRateHelper(final Date startDate, final Date endDate, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex, final Handle< YieldTermStructure > discountingCurve,
            final boolean telescopicValueDates, final int paymentLag, final BusinessDayConvention paymentConvention,
            final Frequency paymentFrequency, final Calendar paymentCalendar,
            final Handle< Quote > overnightSpread, final Pillar.Choice pillar, final Date customPillarDate,
            final RateAveraging.Type averagingMethod) {
        this(startDate, endDate, fixedRate, overnightIndex, discountingCurve, telescopicValueDates, paymentLag,
                paymentConvention, paymentFrequency, paymentCalendar, overnightSpread, pillar,
                customPillarDate, averagingMethod, null, null, new Calendar(), Constants.NULL_NATURAL, 0, false, null,
                DateGeneration.Rule.Backward, new Calendar(), BusinessDayConvention.ModifiedFollowing,
                new DayCounter());
    }

    /** With the day counter of the index on the fixed leg. */
    public OISRateHelper(final Date startDate, final Date endDate, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex, final Handle< YieldTermStructure > discountingCurve,
            final boolean telescopicValueDates, final int paymentLag, final BusinessDayConvention paymentConvention,
            final Frequency paymentFrequency, final Calendar paymentCalendar,
            final Handle< Quote > overnightSpread, final Pillar.Choice pillar, final Date customPillarDate,
            final RateAveraging.Type averagingMethod, final Boolean endOfMonth,
            final Frequency fixedPaymentFrequency, final Calendar fixedCalendar, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift, final FloatingRateCouponPricer pricer,
            final DateGeneration.Rule rule, final Calendar overnightCalendar,
            final BusinessDayConvention convention) {
        this(startDate, endDate, fixedRate, overnightIndex, discountingCurve, telescopicValueDates, paymentLag,
                paymentConvention, paymentFrequency, paymentCalendar, overnightSpread, pillar,
                customPillarDate, averagingMethod, endOfMonth, fixedPaymentFrequency, fixedCalendar, lookbackDays,
                lockoutDays, applyObservationShift, pricer, rule, overnightCalendar, convention, new DayCounter());
    }

    /**
     * For a swap between two dates, which the evaluation date does not move. For the arguments see the constructor
     * with a tenor.
     */
    public OISRateHelper(final Date startDate, final Date endDate, final Handle< Quote > fixedRate,
            final OvernightIndex overnightIndex, final Handle< YieldTermStructure > discountingCurve,
            final boolean telescopicValueDates, final int paymentLag, final BusinessDayConvention paymentConvention,
            final Frequency paymentFrequency, final Calendar paymentCalendar,
            final Handle< Quote > overnightSpread, final Pillar.Choice pillar, final Date customPillarDate,
            final RateAveraging.Type averagingMethod, final Boolean endOfMonth,
            final Frequency fixedPaymentFrequency, final Calendar fixedCalendar, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift, final FloatingRateCouponPricer pricer,
            final DateGeneration.Rule rule, final Calendar overnightCalendar,
            final BusinessDayConvention convention, final DayCounter fixedDayCount) {
        super(fixedRate, false);
        try ( final var construction = new HelperConstruction(() -> swap_) ) {
            this.settlementDays_ = Constants.NULL_NATURAL;
            this.tenor_ = new Period();
            this.startDate_ = Dates.copy(startDate);
            this.endDate_ = Dates.copy(endDate);
            this.forwardStart_ = new Period();
            this.overnightIndex_ = (OvernightIndex) overnightIndex.clone(termStructureHandle_).currentLink();
            construction.trackIndex(this.overnightIndex_, overnightIndex, termStructureHandle_);
            this.discountHandle_ = discountingCurve;
            this.telescopicValueDates_ = telescopicValueDates;
            this.paymentLag_ = paymentLag;
            this.paymentConvention_ = paymentConvention;
            this.paymentFrequency_ = paymentFrequency;
            this.paymentCalendar_ = paymentCalendar;
            this.overnightSpread_ = overnightSpread;
            this.pillarChoice_ = pillar;
            this.averagingMethod_ = averagingMethod;
            this.endOfMonth_ = endOfMonth;
            this.fixedPaymentFrequency_ = fixedPaymentFrequency;
            this.fixedCalendar_ = fixedCalendar;
            this.lookbackDays_ = lookbackDays;
            this.lockoutDays_ = lockoutDays;
            this.applyObservationShift_ = applyObservationShift;
            this.pricer_ = pricer;
            this.rule_ = rule;
            this.overnightCalendar_ = overnightCalendar;
            this.convention_ = convention;
            this.fixedDayCount_ = fixedDayCount;
            initialize(customPillarDate);
            construction.complete();
        }
    }

    private void initialize(final Date customPillarDate) {
        // the curve that is bootstrapped must not notify: it would interfere with the bootstrap
        termStructureHandle_.deleteObserver(overnightIndex_);

        overnightIndex_.addObserver(this);
        discountHandle_.addObserver(this);
        overnightSpread_.addObserver(this);

        this.pillarDate = Dates.copy(customPillarDate);
        initializeDates();
    }

    @Override
    protected void initializeDates() {
        // do not pass the spread here, as it might be a quote that changes
        final MakeOIS make = new MakeOIS(tenor_, overnightIndex_, 0.0, forwardStart_)
                .withDiscountingTermStructure(discountRelinkableHandle_)
                .withEffectiveDate(startDate_)
                .withTerminationDate(endDate_)
                .withTelescopicValueDates(telescopicValueDates_)
                .withPaymentLag(paymentLag_)
                .withPaymentAdjustment(paymentConvention_)
                .withPaymentFrequency(paymentFrequency_)
                .withPaymentCalendar(paymentCalendar_)
                .withAveragingMethod(averagingMethod_)
                .withLookbackDays(lookbackDays_)
                .withLockoutDays(lockoutDays_)
                .withRule(rule_)
                .withConvention(convention_)
                .withTerminationDateConvention(convention_)
                .withObservationShift(applyObservationShift_);
        if ( endOfMonth_ != null ) {
            make.withEndOfMonth(endOfMonth_);
        }
        if ( fixedPaymentFrequency_ != null ) {
            make.withFixedLegPaymentFrequency(fixedPaymentFrequency_);
        }
        if ( !fixedCalendar_.empty() ) {
            make.withFixedLegCalendar(fixedCalendar_);
        }
        if ( !fixedDayCount_.empty() ) {
            make.withFixedLegDayCount(fixedDayCount_);
        }
        if ( !overnightCalendar_.empty() ) {
            make.withOvernightLegCalendar(overnightCalendar_);
        }
        // settlement days would conflict with an explicit start date
        if ( startDate_.isNull() && settlementDays_ != Constants.NULL_NATURAL ) {
            make.withSettlementDays(settlementDays_);
        }
        swap_ = make.value();

        if ( pricer_ != null ) {
            PricerSetter.setCouponPricer(swap_.overnightLeg(), pricer_);
        }

        // The coupons observe nothing: impliedQuote() calls deepUpdate(), and the bootstrap has less to notify.
        SimplifyNotificationGraph.simplifyNotificationGraph(swap_, true);

        earliestDate = swap_.startDate();
        maturityDate = swap_.maturityDate();

        final Leg overnightLeg = swap_.overnightLeg();
        final Date lastPaymentDate = Date.max(overnightLeg.last().date(), swap_.fixedLeg().last().date());
        final Date lastFixingDate = ((OvernightIndexedCoupon) overnightLeg.last()).fixingDate();
        final Date fixingEndDate = overnightIndex_.maturityDate(overnightIndex_.valueDate(lastFixingDate));
        latestRelevantDate = Date.max(maturityDate, lastPaymentDate, fixingEndDate);
        latestDate = latestRelevantDate;

        switch ( pillarChoice_ ) {
        case MaturityDate:
            pillarDate = maturityDate;
            break;
        case LastRelevantDate:
            pillarDate = latestRelevantDate;
            break;
        case CustomDate:
            // set by the constructor
            QL.require(pillarDate.ge(earliestDate), "pillar date (" + pillarDate + ") must be later than "
                    + "or equal to the instrument's earliest date (" + earliestDate + ")");
            QL.require(pillarDate.le(latestRelevantDate), "pillar date (" + pillarDate + ") must be before "
                    + "or equal to the instrument's latest relevant date (" + latestRelevantDate + ")");
            break;
        default:
            throw new LibraryException("unknown Pillar::Choice(" + pillarChoice_ + ")");
        }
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
        QL.require(termStructure != null, "term structure not set");
        // the swap does not observe the curve - force calculation
        swap_.deepUpdate();
        final double floatingLegNPV = swap_.overnightLegNPV();
        final double spread = overnightSpread_.empty() ? 0.0 : overnightSpread_.currentLink().value();
        final double spreadNPV = swap_.overnightLegBPS() / BASIS_POINT * spread;
        final double totNPV = -(floatingLegNPV + spreadNPV);
        return totNPV / (swap_.fixedLegBPS() / BASIS_POINT);
    }

    /** The swap whose fair rate is the quote, without the spread. */
    public OvernightIndexedSwap swap() {
        return swap_;
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< OISRateHelper > v = (pv != null) ? pv.visitor(OISRateHelper.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
