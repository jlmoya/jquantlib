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

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.credit;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.CreditDefaultSwap.PricingModel;
import org.jquantlib.instruments.Protection;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.credit.IsdaCdsEngine;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.*;

/**
 * Upfront-quoted CDS hazard-rate bootstrap helper.
 *
 * <p>Java port of {@code QuantLib::UpfrontCdsHelper}
 * ({@code ql/termstructures/credit/defaultprobabilityhelpers.hpp}).
 *
 * <p>The implied quote is the CDS's fair (par) upfront fraction under the
 * currently-bound default-probability term structure. {@link Settings#includeTodaysCashFlows()} is true while it is
 * calculated, so that an upfront paid on the evaluation date counts, and gets its old value back afterwards.
 *
 * @category termstructures.credit
 */
public class UpfrontCdsHelper extends CdsHelper {

    private final int upfrontSettlementDays_;
    private final double runningSpread_;
    private Date upfrontDate_;

    public UpfrontCdsHelper(final Handle< Quote > upfront, final double runningSpread, final Period tenor,
            final int settlementDays, final Calendar calendar, final Frequency frequency,
            final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule, final DayCounter dayCounter,
            final double recoveryRate, final Handle< YieldTermStructure > discountCurve,
            final int upfrontSettlementDays, final boolean settlesAccrual, final boolean paysAtDefaultTime,
            final Date startDate, final DayCounter lastPeriodDayCounter, final boolean rebatesAccrual,
            final PricingModel model) {
        this(upfront, runningSpread, tenor, settlementDays, calendar, frequency, paymentConvention, rule, dayCounter,
                recoveryRate, discountCurve, upfrontSettlementDays, settlesAccrual, paysAtDefaultTime, startDate,
                lastPeriodDayCounter, rebatesAccrual, model, null);
    }

    public UpfrontCdsHelper(final Handle< Quote > upfront, final double runningSpread, final Period tenor,
            final int settlementDays, final Calendar calendar, final Frequency frequency,
            final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule, final DayCounter dayCounter,
            final double recoveryRate, final Handle< YieldTermStructure > discountCurve,
            final int upfrontSettlementDays, final boolean settlesAccrual, final boolean paysAtDefaultTime,
            final Date startDate, final DayCounter lastPeriodDayCounter, final boolean rebatesAccrual,
            final PricingModel model, final Date tradeDate) {
        super(upfront, tenor, settlementDays, calendar, frequency, paymentConvention, rule, dayCounter, recoveryRate,
                discountCurve, settlesAccrual, paysAtDefaultTime, startDate, lastPeriodDayCounter, rebatesAccrual,
                model, tradeDate);
        try ( final var construction = new HelperConstruction() ) {
            this.upfrontSettlementDays_ = upfrontSettlementDays;
            this.runningSpread_ = runningSpread;
            this.upfrontDate_ = computeUpfrontDate();
            construction.complete();
        }
    }

    /** Upfront-as-double overload. */
    public UpfrontCdsHelper(final double upfront, final double runningSpread, final Period tenor,
            final int settlementDays, final Calendar calendar, final Frequency frequency,
            final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule, final DayCounter dayCounter,
            final double recoveryRate, final Handle< YieldTermStructure > discountCurve,
            final int upfrontSettlementDays, final boolean settlesAccrual, final boolean paysAtDefaultTime,
            final Date startDate, final DayCounter lastPeriodDayCounter, final boolean rebatesAccrual,
            final PricingModel model) {
        this(upfront, runningSpread, tenor, settlementDays, calendar, frequency, paymentConvention, rule, dayCounter,
                recoveryRate, discountCurve, upfrontSettlementDays, settlesAccrual, paysAtDefaultTime, startDate,
                lastPeriodDayCounter, rebatesAccrual, model, null);
    }

    public UpfrontCdsHelper(final double upfront, final double runningSpread, final Period tenor,
            final int settlementDays, final Calendar calendar, final Frequency frequency,
            final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule, final DayCounter dayCounter,
            final double recoveryRate, final Handle< YieldTermStructure > discountCurve,
            final int upfrontSettlementDays, final boolean settlesAccrual, final boolean paysAtDefaultTime,
            final Date startDate, final DayCounter lastPeriodDayCounter, final boolean rebatesAccrual,
            final PricingModel model, final Date tradeDate) {
        super(upfront, tenor, settlementDays, calendar, frequency, paymentConvention, rule, dayCounter, recoveryRate,
                discountCurve, settlesAccrual, paysAtDefaultTime, startDate, lastPeriodDayCounter, rebatesAccrual,
                model, tradeDate);
        try ( final var construction = new HelperConstruction() ) {
            this.upfrontSettlementDays_ = upfrontSettlementDays;
            this.runningSpread_ = runningSpread;
            this.upfrontDate_ = computeUpfrontDate();
            construction.complete();
        }
    }

    /**
     * Convenience overload mirroring C++ default arguments ({@code upfrontSettlementDays=3}, settlesAccrual=true,
     * paysAtDefaultTime=true, startDate=null, lastPeriodDayCounter=null, rebatesAccrual=true, model=Midpoint).
     */
    public UpfrontCdsHelper(final double upfront, final double runningSpread, final Period tenor,
            final int settlementDays, final Calendar calendar, final Frequency frequency,
            final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule, final DayCounter dayCounter,
            final double recoveryRate, final Handle< YieldTermStructure > discountCurve) {
        this(upfront, runningSpread, tenor, settlementDays, calendar, frequency, paymentConvention, rule, dayCounter,
                recoveryRate, discountCurve, 3, true, true, null, null, true, PricingModel.Midpoint);
    }

    /** With the default arguments of C++, as for an upfront given as a number. */
    public UpfrontCdsHelper(final Handle< Quote > upfront, final double runningSpread, final Period tenor,
            final int settlementDays, final Calendar calendar, final Frequency frequency,
            final BusinessDayConvention paymentConvention, final DateGeneration.Rule rule, final DayCounter dayCounter,
            final double recoveryRate, final Handle< YieldTermStructure > discountCurve) {
        this(upfront, runningSpread, tenor, settlementDays, calendar, frequency, paymentConvention, rule, dayCounter,
                recoveryRate, discountCurve, 3, true, true, null, null, true, PricingModel.Midpoint);
    }

    private Date computeUpfrontDate() {
        return calendar_.advance(evaluationDate_, upfrontSettlementDays_, TimeUnit.Days, paymentConvention_, false);
    }

    @Override
    protected void initializeDates() {
        super.initializeDates();
        // the base constructor gets here before upfrontSettlementDays_ is set; ours sets the date again
        upfrontDate_ = computeUpfrontDate();
    }

    @Override
    public double impliedQuote() {
        final Settings settings = new Settings();
        final Boolean previous = settings.includeTodaysCashFlows();
        settings.setIncludeTodaysCashFlows(Boolean.TRUE);
        try {
            swap_.recalculate();
            return swap_.fairUpfront();
        } finally {
            settings.setIncludeTodaysCashFlows(previous);
        }
    }

    @Override
    protected void resetEngine() {
        // C++: notional 100.0, upfront 0.01 (placeholder solved by engine),
        // running spread is the helper's runningSpread_.
        swap_ = new CreditDefaultSwap(Protection.Side.Buyer, 100.0, 0.01,                  // upfront placeholder
                runningSpread_, schedule_, paymentConvention_, dayCounter_, settlesAccrual_, paysAtDefaultTime_,
                protectionStart_, upfrontDate_, null,                  // claim
                lastPeriodDC_, rebatesAccrual_, tradeDate_, 3);

        switch ( model_ ) {
        case Midpoint:
            swap_.setPricingEngine(new MidPointCdsEngine(probability_, recoveryRate_, discountCurve_));
            break;
        case ISDA:
            swap_.setPricingEngine(new IsdaCdsEngine(probability_, recoveryRate_, discountCurve_, Boolean.FALSE,
                    IsdaCdsEngine.NumericalFix.Taylor, IsdaCdsEngine.AccrualBias.HalfDayBias,
                    IsdaCdsEngine.ForwardsInCouponPeriod.Piecewise));
            break;
        default:
            throw new LibraryException("unknown CDS pricing model: " + model_);
        }
    }

    public Date upfrontDate() {
        return Dates.copy(upfrontDate_);
    }

    public int upfrontSettlementDays() {
        return upfrontSettlementDays_;
    }
}
