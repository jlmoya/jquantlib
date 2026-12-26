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
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2006 StatPro Italia srl
 Copyright (C) 2015, 2016, 2017 Peter Caspers
 Copyright (C) 2020 Marcin Rybacki

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.ObservableSettings;

import java.util.List;
import java.util.Map;

/**
 * Generic Black-style swaption engine: C++ {@code detail::BlackStyleSwaptionEngine<Spec>}
 * ({@code ql/pricingengines/swaption/blackswaptionengine.hpp}), with the template argument as an object.
 *
 * <p>The engine assumes that the exercise date lies before the start date of the swap, which can be a vanilla or an
 * overnight-indexed one.
 *
 * @see BlackSwaptionEngine
 * @see BachelierSwaptionEngine
 */
public class BlackStyleSwaptionEngine extends Swaption.EngineImpl {

    private static final double BASIS_POINT = 1.0e-4;

    private final BlackStyleSwaptionSpec spec_;
    private final Handle< YieldTermStructure > discountCurve_;
    private final Handle< SwaptionVolatilityStructure > vol_;
    private final CashAnnuityModel model_;

    /**
     * Where the annuity of a swaption with par-yield-curve cash settlement is discounted to: the valuation date or
     * the start of the swap.
     */
    public enum CashAnnuityModel {
        SwapRate, DiscountCurve
    }

    /** With a constant volatility. */
    public BlackStyleSwaptionEngine(final BlackStyleSwaptionSpec spec,
            final Handle< YieldTermStructure > discountCurve, final double vol, final DayCounter dc,
            final double displacement, final CashAnnuityModel model) {
        this(spec, discountCurve, new Handle< Quote >(new SimpleQuote(vol)), dc, displacement, model);
    }

    /** With a volatility that is the same for all swaptions. */
    public BlackStyleSwaptionEngine(final BlackStyleSwaptionSpec spec,
            final Handle< YieldTermStructure > discountCurve, final Handle< Quote > vol, final DayCounter dc,
            final double displacement, final CashAnnuityModel model) {
        this(spec, discountCurve, new Handle< SwaptionVolatilityStructure >(
                new ConstantSwaptionVolatility(0, new NullCalendar(), BusinessDayConvention.Following, vol, dc,
                        spec.type(), displacement)), model);
    }

    /** With a volatility structure of the type that belongs to {@code spec}. */
    public BlackStyleSwaptionEngine(final BlackStyleSwaptionSpec spec,
            final Handle< YieldTermStructure > discountCurve, final Handle< SwaptionVolatilityStructure > vol,
            final CashAnnuityModel model) {
        this.spec_ = spec;
        this.discountCurve_ = discountCurve;
        this.vol_ = vol;
        this.model_ = model;
        this.discountCurve_.addObserver(this);
        this.vol_.addObserver(this);
    }

    public Handle< YieldTermStructure > termStructure() {
        return discountCurve_;
    }

    public Handle< SwaptionVolatilityStructure > volatility() {
        return vol_;
    }

    //
    // implements PricingEngine
    //

    @Override
    public void calculate() /* @ReadOnly */ {
        final Swaption.ArgumentsImpl args = (Swaption.ArgumentsImpl) arguments_;
        final Swaption.ResultsImpl results = (Swaption.ResultsImpl) results_;
        final Map< String, Object > additionalResults = results.additionalResults();
        final YieldTermStructure discountCurve = discountCurve_.currentLink();
        final SwaptionVolatilityStructure vol = vol_.currentLink();

        QL.require(args.exercise.type() == Exercise.Type.European, "not a European option");
        final Date exerciseDate = args.exercise.date(0);

        final FixedVsFloatingSwap swap = args.swap;
        final Leg fixedLeg = swap.fixedLeg();
        final FixedRateCoupon firstCoupon = (FixedRateCoupon) fixedLeg.get(0);
        // cash flows before the exercise date would be taken into account
        if ( !firstCoupon.accrualStartDate().ge(exerciseDate) ) {
            throw new LibraryException("swap start (" + firstCoupon.accrualStartDate() + ") before exercise date ("
                    + exerciseDate + ") not supported in Black swaption engine");
        }

        double strike = swap.fixedRate();

        // The index of the swap might use another forwarding curve. The swaption must not hear of the new engine of
        // its swap, or it would calculate again the next time.
        ObservableSettings.instance().disableUpdates();
        try {
            swap.setPricingEngine(new DiscountingSwapEngine(discountCurve_, false));
        } finally {
            ObservableSettings.instance().enableUpdates();
        }
        final Date valuationDate = swap.valuationDate();
        results.valuationDate = valuationDate;
        double atmForward = swap.fairRate();

        // Volatilities are quoted for swaps without spread, so a spread on the floating leg must be replaced by a
        // correction on the fixed leg.
        final double spread = swap.spread();
        if ( spread != 0.0 ) {
            final double correction = spread * Math.abs(swap.floatingLegBPS() / swap.fixedLegBPS());
            strike -= correction;
            atmForward -= correction;
            additionalResults.put("spreadCorrection", correction);
        } else {
            additionalResults.put("spreadCorrection", 0.0);
        }
        additionalResults.put("strike", strike);
        additionalResults.put("atmForward", atmForward);

        final double annuity;
        if ( args.settlementType == Settlement.Type.Physical || (args.settlementType == Settlement.Type.Cash
                && args.settlementMethod == Settlement.Method.CollateralizedCashPrice) ) {
            annuity = Math.abs(swap.fixedLegBPS()) / BASIS_POINT;
        } else if ( args.settlementType == Settlement.Type.Cash
                && args.settlementMethod == Settlement.Method.ParYieldCurve ) {
            // the cash settlement date is assumed to be the start date of the swap
            final Date discountDate = model_ == CashAnnuityModel.DiscountCurve
                    ? firstCoupon.accrualStartDate()
                    : valuationDate;
            final Schedule fixedSchedule = swap.fixedSchedule();
            final Frequency freq = fixedSchedule.hasTenor() ? fixedSchedule.tenor().frequency() : Frequency.Annual;
            final double fixedLegCashBPS = CashFlows.bps(fixedLeg,
                    new InterestRate(atmForward, firstCoupon.dayCounter(), Compounding.Compounded, freq), false,
                    discountDate, null);
            annuity = Math.abs(fixedLegCashBPS / BASIS_POINT) * discountCurve.discount(discountDate);
        } else {
            throw new LibraryException("invalid (settlementType, settlementMethod) pair");
        }
        additionalResults.put("annuity", annuity);

        final List< Date > floatingDates = swap.floatingSchedule().dates();
        // It is rounded to whole months, and a variance or a shift can only be read for at least one.
        final double swapLength =
                Math.max(vol.swapLength(floatingDates.getFirst(), floatingDates.getLast()), 1.0 / 12.0);
        additionalResults.put("swapLength", swapLength);

        final double variance = vol.blackVariance(exerciseDate, swapLength, strike);
        final double displacement = vol.volatilityType() == VolatilityType.ShiftedLognormal
                ? vol.shift(exerciseDate, swapLength)
                : 0.0;
        final double stdDev = Math.sqrt(variance);
        additionalResults.put("stdDev", stdDev);
        final Option.Type w = swap.type() == VanillaSwap.Type.Payer ? Option.Type.Call : Option.Type.Put;
        results.value = spec_.value(w, strike, atmForward, stdDev, annuity, displacement);

        final double exerciseTime = vol.timeFromReference(exerciseDate);
        additionalResults.put("vega",
                spec_.vega(strike, atmForward, stdDev, exerciseTime, annuity, displacement));
        additionalResults.put("delta", spec_.delta(w, strike, atmForward, stdDev, annuity, displacement));
        additionalResults.put("timeToExpiry", exerciseTime);
        additionalResults.put("impliedVolatility", stdDev / Math.sqrt(exerciseTime));
        additionalResults.put("forwardPrice", results.value / discountCurve.discount(exerciseDate));
    }
}
