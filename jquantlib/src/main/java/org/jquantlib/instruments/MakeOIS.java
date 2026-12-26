/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2009, 2014, 2015 Ferdinando Ametrano
 Copyright (C) 2017 Joseph Jeisman

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Corra;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.*;

/**
 * Helper class to instantiate {@link OvernightIndexedSwap} more comfortably. Port of C++
 * {@code ql/instruments/makeois.hpp/cpp}.
 *
 * @author JQuantLib migration team
 * @category instruments
 */
public class MakeOIS {

    private Period swapTenor_;
    private final OvernightIndex overnightIndex_;
    private final double fixedRate_;
    private final Period forwardStart_;

    private int settlementDays_ = Constants.NULL_NATURAL;
    private Date effectiveDate_ = new Date();
    private Date terminationDate_ = new Date();
    private Calendar fixedCalendar_;
    private Calendar overnightCalendar_;

    private Frequency fixedPaymentFrequency_ = Frequency.Annual;
    private Frequency overnightPaymentFrequency_ = Frequency.Annual;
    private Calendar paymentCalendar_ = new Calendar();
    private BusinessDayConvention paymentAdjustment_ = BusinessDayConvention.Following;
    private int paymentLag_ = 0;

    private BusinessDayConvention fixedConvention_ = BusinessDayConvention.ModifiedFollowing;
    private BusinessDayConvention fixedTerminationDateConvention_ = BusinessDayConvention.ModifiedFollowing;
    private BusinessDayConvention overnightConvention_ = BusinessDayConvention.ModifiedFollowing;
    private BusinessDayConvention overnightTerminationDateConvention_ = BusinessDayConvention.ModifiedFollowing;
    private DateGeneration.Rule fixedRule_ = DateGeneration.Rule.Backward;
    private DateGeneration.Rule overnightRule_ = DateGeneration.Rule.Backward;
    private boolean fixedEndOfMonth_ = false;
    private boolean overnightEndOfMonth_ = false;
    private boolean isDefaultEOM_ = true;
    /** Null when not given: the maturity then follows the overnight leg. */
    private Boolean maturityEndOfMonth_ = null;

    private VanillaSwap.Type type_ = VanillaSwap.Type.Payer;
    private double nominal_ = 1.0;

    private double overnightSpread_ = 0.0;
    private DayCounter fixedDayCount_;

    private PricingEngine engine_ = null;

    private boolean telescopicValueDates_ = false;
    private RateAveraging.Type averagingMethod_ = RateAveraging.Type.Compound;
    private int lookbackDays_ = Constants.NULL_NATURAL;
    private int lockoutDays_ = 0;
    private boolean applyObservationShift_ = false;

    public MakeOIS(final Period swapTenor, final OvernightIndex overnightIndex) {
        this(swapTenor, overnightIndex, Constants.NULL_REAL, new Period(0, TimeUnit.Days));
    }

    public MakeOIS(final Period swapTenor, final OvernightIndex overnightIndex, final double fixedRate) {
        this(swapTenor, overnightIndex, fixedRate, new Period(0, TimeUnit.Days));
    }

    public MakeOIS(final Period swapTenor, final OvernightIndex overnightIndex, final double fixedRate,
            final Period fwdStart) {
        this.swapTenor_ = swapTenor;
        this.overnightIndex_ = overnightIndex;
        this.fixedRate_ = fixedRate;
        this.forwardStart_ = fwdStart;
        this.fixedCalendar_ = overnightIndex.fixingCalendar();
        this.overnightCalendar_ = overnightIndex.fixingCalendar();
        this.fixedDayCount_ = overnightIndex.dayCounter();
    }

    //
    // builder methods
    //

    public MakeOIS receiveFixed() {
        return receiveFixed(true);
    }

    public MakeOIS receiveFixed(final boolean flag) {
        this.type_ = flag ? VanillaSwap.Type.Receiver : VanillaSwap.Type.Payer;
        return this;
    }

    public MakeOIS withType(final VanillaSwap.Type type) {
        this.type_ = type;
        return this;
    }

    public MakeOIS withNominal(final double n) {
        this.nominal_ = n;
        return this;
    }

    /** Excludes an effective date: {@link #value()} throws when both are set. */
    public MakeOIS withSettlementDays(final int settlementDays) {
        this.settlementDays_ = settlementDays;
        return this;
    }

    /** Excludes settlement days: {@link #value()} throws when both are set. The null date takes it back. */
    public MakeOIS withEffectiveDate(final Date d) {
        this.effectiveDate_ = d.clone();
        return this;
    }

    /** Replaces the tenor of the swap. */
    public MakeOIS withTerminationDate(final Date d) {
        this.terminationDate_ = d.clone();
        if ( !d.isNull() ) {
            this.swapTenor_ = new Period();
        }
        return this;
    }

    public MakeOIS withRule(final DateGeneration.Rule r) {
        return withFixedLegRule(r).withOvernightLegRule(r);
    }

    public MakeOIS withFixedLegRule(final DateGeneration.Rule r) {
        this.fixedRule_ = r;
        return this;
    }

    public MakeOIS withOvernightLegRule(final DateGeneration.Rule r) {
        this.overnightRule_ = r;
        return this;
    }

    public MakeOIS withPaymentFrequency(final Frequency f) {
        return withFixedLegPaymentFrequency(f).withOvernightLegPaymentFrequency(f);
    }

    public MakeOIS withFixedLegPaymentFrequency(final Frequency f) {
        this.fixedPaymentFrequency_ = f;
        return this;
    }

    public MakeOIS withOvernightLegPaymentFrequency(final Frequency f) {
        this.overnightPaymentFrequency_ = f;
        return this;
    }

    public MakeOIS withPaymentAdjustment(final BusinessDayConvention bdc) {
        this.paymentAdjustment_ = bdc;
        return this;
    }

    public MakeOIS withPaymentLag(final int lag) {
        this.paymentLag_ = lag;
        return this;
    }

    public MakeOIS withPaymentCalendar(final Calendar cal) {
        this.paymentCalendar_ = cal;
        return this;
    }

    public MakeOIS withCalendar(final Calendar cal) {
        return withFixedLegCalendar(cal).withOvernightLegCalendar(cal);
    }

    public MakeOIS withFixedLegCalendar(final Calendar cal) {
        this.fixedCalendar_ = cal;
        return this;
    }

    /** Also the calendar the start date is worked out with. */
    public MakeOIS withOvernightLegCalendar(final Calendar cal) {
        this.overnightCalendar_ = cal;
        return this;
    }

    public MakeOIS withConvention(final BusinessDayConvention bdc) {
        return withFixedLegConvention(bdc).withOvernightLegConvention(bdc);
    }

    public MakeOIS withFixedLegConvention(final BusinessDayConvention bdc) {
        this.fixedConvention_ = bdc;
        return this;
    }

    public MakeOIS withOvernightLegConvention(final BusinessDayConvention bdc) {
        this.overnightConvention_ = bdc;
        return this;
    }

    public MakeOIS withTerminationDateConvention(final BusinessDayConvention bdc) {
        return withFixedLegTerminationDateConvention(bdc).withOvernightLegTerminationDateConvention(bdc);
    }

    public MakeOIS withFixedLegTerminationDateConvention(final BusinessDayConvention bdc) {
        this.fixedTerminationDateConvention_ = bdc;
        return this;
    }

    public MakeOIS withOvernightLegTerminationDateConvention(final BusinessDayConvention bdc) {
        this.overnightTerminationDateConvention_ = bdc;
        return this;
    }

    public MakeOIS withEndOfMonth() {
        return withEndOfMonth(true);
    }

    public MakeOIS withEndOfMonth(final boolean flag) {
        return withFixedLegEndOfMonth(flag).withOvernightLegEndOfMonth(flag);
    }

    public MakeOIS withFixedLegEndOfMonth() {
        return withFixedLegEndOfMonth(true);
    }

    public MakeOIS withFixedLegEndOfMonth(final boolean flag) {
        this.fixedEndOfMonth_ = flag;
        this.isDefaultEOM_ = false;
        return this;
    }

    public MakeOIS withOvernightLegEndOfMonth() {
        return withOvernightLegEndOfMonth(true);
    }

    public MakeOIS withOvernightLegEndOfMonth(final boolean flag) {
        this.overnightEndOfMonth_ = flag;
        this.isDefaultEOM_ = false;
        return this;
    }

    public MakeOIS withMaturityEndOfMonth() {
        return withMaturityEndOfMonth(true);
    }

    public MakeOIS withMaturityEndOfMonth(final boolean flag) {
        this.maturityEndOfMonth_ = flag;
        this.isDefaultEOM_ = false;
        return this;
    }

    public MakeOIS withFixedLegDayCount(final DayCounter dc) {
        this.fixedDayCount_ = dc;
        return this;
    }

    public MakeOIS withOvernightLegSpread(final double sp) {
        this.overnightSpread_ = sp;
        return this;
    }

    /** Sets an engine, as {@link #withPricingEngine(PricingEngine)} does: the last one given is used. */
    public MakeOIS withDiscountingTermStructure(final Handle< YieldTermStructure > ts) {
        this.engine_ = discountingEngine(ts);
        return this;
    }

    public MakeOIS withTelescopicValueDates(final boolean v) {
        this.telescopicValueDates_ = v;
        return this;
    }

    public MakeOIS withAveragingMethod(final RateAveraging.Type avg) {
        this.averagingMethod_ = avg;
        return this;
    }

    public MakeOIS withLookbackDays(final int lookbackDays) {
        this.lookbackDays_ = lookbackDays;
        return this;
    }

    public MakeOIS withLockoutDays(final int lockoutDays) {
        this.lockoutDays_ = lockoutDays;
        return this;
    }

    public MakeOIS withObservationShift() {
        return withObservationShift(true);
    }

    public MakeOIS withObservationShift(final boolean applyObservationShift) {
        this.applyObservationShift_ = applyObservationShift;
        return this;
    }

    public MakeOIS withPricingEngine(final PricingEngine engine) {
        this.engine_ = engine;
        return this;
    }

    /**
     * Build the {@link OvernightIndexedSwap}.
     */
    public OvernightIndexedSwap value() {
        QL.require(effectiveDate_.isNull() || settlementDays_ == Constants.NULL_NATURAL,
                "cannot set both an explicit effective date and settlement days; use one or the other");

        final Date startDate = effectiveDate_.isNull() ? defaultStartDate() : effectiveDate_;

        final boolean startsAtMonthEnd = overnightCalendar_.isEndOfMonth(startDate);
        final boolean fixedEndOfMonth;
        final boolean overnightEndOfMonth;
        final boolean maturityEndOfMonth;
        if ( isDefaultEOM_ ) {
            fixedEndOfMonth = startsAtMonthEnd;
            overnightEndOfMonth = startsAtMonthEnd;
            maturityEndOfMonth = startsAtMonthEnd;
        } else {
            fixedEndOfMonth = fixedEndOfMonth_;
            overnightEndOfMonth = overnightEndOfMonth_;
            maturityEndOfMonth = maturityEndOfMonth_ != null ? maturityEndOfMonth_ : overnightEndOfMonth_;
        }

        Date endDate = terminationDate_;
        if ( endDate.isNull() ) {
            endDate = startDate.add(swapTenor_);
            if ( maturityEndOfMonth && allowsEndOfMonth(swapTenor_) && startsAtMonthEnd ) {
                endDate = overnightCalendar_.endOfMonth(endDate);
            }
        }

        final Schedule fixedSchedule = schedule(startDate, endDate, fixedPaymentFrequency_, fixedCalendar_,
                fixedConvention_, fixedTerminationDateConvention_, fixedRule_, fixedEndOfMonth);
        final Schedule overnightSchedule = schedule(startDate, endDate, overnightPaymentFrequency_,
                overnightCalendar_, overnightConvention_, overnightTerminationDateConvention_, overnightRule_,
                overnightEndOfMonth);

        double usedFixedRate = fixedRate_;
        if ( fixedRate_ == Constants.NULL_REAL ) {
            // as in C++, the fair rate is that of a swap without the averaging, lookback, lockout and shift settings
            final OvernightIndexedSwap temp = new OvernightIndexedSwap(type_, nominal_, fixedSchedule, 0.0,
                    fixedDayCount_, overnightSchedule, overnightIndex_, overnightSpread_, paymentLag_,
                    paymentAdjustment_, paymentCalendar_, telescopicValueDates_, RateAveraging.Type.Compound,
                    Constants.NULL_NATURAL, 0, false);
            if ( engine_ == null ) {
                final Handle< YieldTermStructure > disc = overnightIndex_.termStructure();
                QL.require(!disc.empty(), "null term structure set to this instance of " + overnightIndex_.name());
                temp.setPricingEngine(discountingEngine(disc));
            } else {
                temp.setPricingEngine(engine_);
            }
            usedFixedRate = temp.fairRate();
        }

        final OvernightIndexedSwap ois = new OvernightIndexedSwap(type_, nominal_, fixedSchedule, usedFixedRate,
                fixedDayCount_, overnightSchedule, overnightIndex_, overnightSpread_, paymentLag_, paymentAdjustment_,
                paymentCalendar_, telescopicValueDates_, averagingMethod_, lookbackDays_, lockoutDays_,
                applyObservationShift_);
        ois.setPricingEngine(engine_ != null ? engine_ : discountingEngine(overnightIndex_.termStructure()));
        return ois;
    }

    /** The spot date, moved by the forward start. */
    private Date defaultStartDate() {
        final int settlementDays;
        if ( settlementDays_ != Constants.NULL_NATURAL ) {
            settlementDays = settlementDays_;
        } else if ( overnightIndex_ instanceof Sonia ) {
            settlementDays = 0;
        } else if ( overnightIndex_ instanceof Corra ) {
            settlementDays = 1;
        } else {
            settlementDays = 2;
        }

        final Date refDate = overnightCalendar_.adjust(new Settings().evaluationDate());
        final Date spotDate = overnightCalendar_.advance(refDate, new Period(settlementDays, TimeUnit.Days),
                BusinessDayConvention.Following);
        return overnightCalendar_.adjust(spotDate.add(forwardStart_),
                forwardStart_.length() < 0 ? BusinessDayConvention.Preceding : BusinessDayConvention.Following);
    }

    private static Schedule schedule(final Date start, final Date end, final Frequency frequency,
            final Calendar calendar, final BusinessDayConvention convention,
            final BusinessDayConvention terminationDateConvention, final DateGeneration.Rule rule,
            final boolean endOfMonth) {
        final boolean once = frequency == Frequency.Once || rule == DateGeneration.Rule.Zero;
        final Period tenor = new Period(once ? Frequency.Once : frequency);
        // Schedule does not drop the flag itself for tenors in days or weeks, as it does in C++
        return new Schedule(start, end, tenor, calendar, convention, terminationDateConvention,
                once ? DateGeneration.Rule.Zero : rule, endOfMonth && allowsEndOfMonth(tenor));
    }

    /** An end of month only has a meaning for tenors of whole months or years. */
    private static boolean allowsEndOfMonth(final Period tenor) {
        return (tenor.units() == TimeUnit.Months || tenor.units() == TimeUnit.Years) && tenor.length() >= 1;
    }

    /** Leaves out what is paid on the settlement date, whatever the settings say. */
    private static PricingEngine discountingEngine(final Handle< YieldTermStructure > discountCurve) {
        return new DiscountingSwapEngine(discountCurve, false);
    }
}
