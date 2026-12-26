/*
 Copyright (C) 2026 JQuantLib migration contributors.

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

/*
 Copyright (C) 2008, 2009 Jose Aparicio
 Copyright (C) 2008 Chris Kenyon
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2008 StatPro Italia srl
  Copyright (C) 2023 Andrea Pellegatta

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.credit;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.CreditDefaultSwap.PricingModel;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

/**
 * Base class for CDS helpers — Java port of {@code QuantLib::CdsHelper}
 * ({@code ql/termstructures/credit/defaultprobabilityhelpers.hpp}).
 *
 * <p>Subclasses ({@link SpreadCdsHelper}, {@link UpfrontCdsHelper}) build a
 * transient {@link CreditDefaultSwap} on every bootstrap iteration and use the engine-derived fair spread / fair
 * upfront as the implied quote.
 *
 * <p>With the rules {@code CDS2015}, {@code CDS} and {@code OldCDS} the maturity is the standard one,
 * {@link CreditDefaultSwap#cdsMaturity}, counted from the evaluation date or from the given start date. With any other
 * rule it is the start of the protection plus the tenor.
 *
 * @category termstructures.credit
 */
public abstract class CdsHelper extends RelativeDateDefaultProbabilityHelper {

    //
    // protected fields — mirror C++ defaultprobabilityhelpers.hpp:108-128
    //

    protected final Period tenor_;
    protected final int settlementDays_;
    protected final Calendar calendar_;
    protected final Frequency frequency_;
    protected final BusinessDayConvention paymentConvention_;
    protected final DateGeneration.Rule rule_;
    protected final DayCounter dayCounter_;
    protected final double recoveryRate_;
    protected final Handle< YieldTermStructure > discountCurve_;
    protected final boolean settlesAccrual_;
    protected final boolean paysAtDefaultTime_;
    protected final DayCounter lastPeriodDC_;
    protected final boolean rebatesAccrual_;
    protected final PricingModel model_;
    protected final RelinkableHandle< DefaultProbabilityTermStructure > probability_;
    protected Schedule schedule_;
    protected CreditDefaultSwap swap_;
    protected Date protectionStart_;
    protected Date startDate_;
    /** Null if it is left to the swap. */
    protected final Date tradeDate_;

    //
    // public constructors
    //

    /**
     * Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/credit/defaultprobabilityhelpers.hpp:79-96}.
     *
     * @param startDate            start of the schedule; null to start with the protection
     * @param lastPeriodDayCounter null for the usual one
     * @param tradeDate            trade date of the swap, from which its accrual rebate is counted; null to leave it to
     *                             the swap, which takes it from the start of the protection
     */
    protected CdsHelper(final Handle< Quote > quote, final Period tenor, final int settlementDays,
            final Calendar calendar, final Frequency frequency, final BusinessDayConvention paymentConvention,
            final DateGeneration.Rule rule, final DayCounter dayCounter, final double recoveryRate,
            final Handle< YieldTermStructure > discountCurve, final boolean settlesAccrual,
            final boolean paysAtDefaultTime, final Date startDate, final DayCounter lastPeriodDayCounter,
            final boolean rebatesAccrual, final PricingModel model, final Date tradeDate) {
        super(quote);
        try ( final var construction = new HelperConstruction() ) {
            this.tenor_ = tenor;
            this.settlementDays_ = settlementDays;
            this.calendar_ = calendar;
            this.frequency_ = frequency;
            this.paymentConvention_ = paymentConvention;
            this.rule_ = rule;
            this.dayCounter_ = dayCounter;
            this.recoveryRate_ = recoveryRate;
            this.discountCurve_ = discountCurve;
            this.settlesAccrual_ = settlesAccrual;
            this.paysAtDefaultTime_ = paysAtDefaultTime;
            this.lastPeriodDC_ = lastPeriodDayCounter;
            this.rebatesAccrual_ = rebatesAccrual;
            this.model_ = model;
            this.probability_ = new RelinkableHandle< DefaultProbabilityTermStructure >();
            this.startDate_ = Dates.copy(startDate);
            this.tradeDate_ = tradeDate == null ? null : tradeDate.clone();

            initializeDates();

            if ( discountCurve != null ) {
                discountCurve.addObserver(this);
            }
            construction.complete();
        }
    }

    /** With the number itself as the quote. */
    protected CdsHelper(final double quote, final Period tenor, final int settlementDays, final Calendar calendar,
            final Frequency frequency, final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule,
            final DayCounter dayCounter, final double recoveryRate, final Handle< YieldTermStructure > discountCurve,
            final boolean settlesAccrual, final boolean paysAtDefaultTime, final Date startDate,
            final DayCounter lastPeriodDayCounter, final boolean rebatesAccrual, final PricingModel model,
            final Date tradeDate) {
        this(new Handle< Quote >(new SimpleQuote(quote)), tenor, settlementDays, calendar, frequency,
                paymentConvention, rule, dayCounter, recoveryRate, discountCurve, settlesAccrual, paysAtDefaultTime,
                startDate, lastPeriodDayCounter, rebatesAccrual, model, tradeDate);
    }

    //
    // BootstrapHelper overrides
    //

    @Override
    public void setTermStructure(final DefaultProbabilityTermStructure ts) {
        super.setTermStructure(ts);
        // C++: probability_.linkTo(shared_ptr(ts, null_deleter()), false).
        // Java RelinkableHandle.linkTo doesn't have a null-deleter issue;
        // pass isObserver=false to avoid the link itself notifying us.
        probability_.linkTo(ts, false);
        resetEngine();
    }

    @Override
    public void update() {
        if ( isUnderConstruction() ) {
            return;
        }
        super.update();
        resetEngine();
    }

    //
    // RelativeDateDefaultProbabilityHelper override
    //

    /**
     * Returns the helper's transient CDS instrument (mirrors C++ {@code swap()} accessor). May be {@code null} before
     * {@link #setTermStructure} has been called.
     */
    public CreditDefaultSwap swap() {
        return swap_;
    }

    /**
     * Subclass-specific: rebuild {@link #swap_} and attach the appropriate CDS pricing engine. Mirrors C++
     * {@code resetEngine}.
     */
    protected abstract void resetEngine();

    @Override
    protected void initializeDates() {
        protectionStart_ = evaluationDate_.add(settlementDays_);

        final boolean noStartDate = startDate_ == null || startDate_.isNull();
        Date startDate = noStartDate ? protectionStart_ : startDate_;
        if ( rule_ != DateGeneration.Rule.CDS && rule_ != DateGeneration.Rule.CDS2015 ) {
            startDate = calendar_.adjust(startDate, paymentConvention_);
        }

        final Date endDate;
        if ( rule_ == DateGeneration.Rule.CDS2015 || rule_ == DateGeneration.Rule.CDS
                || rule_ == DateGeneration.Rule.OldCDS ) {
            endDate = CreditDefaultSwap.cdsMaturity(noStartDate ? evaluationDate_ : startDate_, tenor_, rule_);
        } else {
            endDate = (noStartDate ? protectionStart_ : startDate_.add(settlementDays_)).add(tenor_);
        }

        schedule_ = new MakeSchedule().from(startDate).to(endDate).withFrequency(frequency_).withCalendar(calendar_)
                .withConvention(paymentConvention_).withTerminationDateConvention(BusinessDayConvention.Unadjusted)
                .withRule(rule_).schedule();

        earliestDate = schedule_.dates().get(0);
        latestDate = calendar_.adjust(schedule_.dates().get(schedule_.dates().size() - 1), paymentConvention_);
        if ( model_ == PricingModel.ISDA ) {
            latestDate = latestDate.add(1);
        }
    }
}
