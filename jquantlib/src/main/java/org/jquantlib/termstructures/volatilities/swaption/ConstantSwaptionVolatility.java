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
 Copyright (C) 2008 Ferdinando Ametrano
 Copyright (C) 2006, 2007 StatPro Italia srl
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.swaption;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.Constants;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.time.*;

/**
 * Constant swaption volatility, no time-strike dependence.
 * <p>
 * Port of C++ QuantLib v1.42.1 {@code ql/termstructures/volatility/swaption/swaptionconstantvol.hpp}.
 *
 * @see org.jquantlib.pricingengines.swaption.BlackSwaptionEngine
 */
public class ConstantSwaptionVolatility extends SwaptionVolatilityStructure {

    private final Handle< ? extends Quote > volatility_;
    private final Period maxSwapTenor_;
    private final VolatilityType volatilityType_;
    private final double shift_;

    //
    // public constructors
    //

    /** Floating reference date, floating market data. Defaults to ShiftedLognormal/0. */
    public ConstantSwaptionVolatility(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final Handle< ? extends Quote > vol, final DayCounter dc) {
        this(settlementDays, cal, bdc, vol, dc, VolatilityType.ShiftedLognormal, 0.0);
    }

    /** Floating reference date, floating market data, explicit type / shift. */
    public ConstantSwaptionVolatility(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final Handle< ? extends Quote > vol, final DayCounter dc, final VolatilityType type, final double shift) {
        super(settlementDays, cal, dc, bdc);
        this.volatility_ = vol;
        this.maxSwapTenor_ = new Period(100, TimeUnit.Years);
        this.volatilityType_ = type;
        this.shift_ = shift;
        this.volatility_.addObserver(this);
    }

    /** Fixed reference date, floating market data. Defaults to ShiftedLognormal/0. */
    public ConstantSwaptionVolatility(final Date referenceDate, final Calendar cal, final BusinessDayConvention bdc,
            final Handle< ? extends Quote > vol, final DayCounter dc) {
        this(referenceDate, cal, bdc, vol, dc, VolatilityType.ShiftedLognormal, 0.0);
    }

    /** Fixed reference date, floating market data, explicit type / shift. */
    public ConstantSwaptionVolatility(final Date referenceDate, final Calendar cal, final BusinessDayConvention bdc,
            final Handle< ? extends Quote > vol, final DayCounter dc, final VolatilityType type, final double shift) {
        super(referenceDate, cal, dc, bdc);
        this.volatility_ = vol;
        this.maxSwapTenor_ = new Period(100, TimeUnit.Years);
        this.volatilityType_ = type;
        this.shift_ = shift;
        this.volatility_.addObserver(this);
    }

    /** Floating reference date, fixed market data. */
    public ConstantSwaptionVolatility(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final double vol, final DayCounter dc) {
        this(settlementDays, cal, bdc, new Handle< Quote >(new SimpleQuote(vol)), dc);
    }

    /** Fixed reference date, fixed market data. */
    public ConstantSwaptionVolatility(final Date referenceDate, final Calendar cal, final BusinessDayConvention bdc,
            final double vol, final DayCounter dc) {
        this(referenceDate, cal, bdc, new Handle< Quote >(new SimpleQuote(vol)), dc);
    }

    //
    // implements SwaptionVolatilityStructure
    //

    @Override
    protected double volatilityImpl(final double optionTime, final double swapLength, final double strike) {
        return volatility_.currentLink().value();
    }

    @Override
    public Period maxSwapTenor() {
        return maxSwapTenor_;
    }

    @Override
    public double minStrike() {
        return Constants.QL_MIN_REAL;
    }

    @Override
    public double maxStrike() {
        return Constants.QL_MAX_REAL;
    }

    @Override
    protected SmileSection smileSectionImpl(final double optionTime, final double swapLength) {
        return new FlatSmileSection(optionTime, volatility_.currentLink().value(), dayCounter(),
                Constants.NULL_REAL, volatilityType_, shift_);
    }

    @Override
    protected SmileSection smileSectionImpl(final Date optionDate, final Period swapTenor) {
        return new FlatSmileSection(optionDate, volatility_.currentLink().value(), dayCounter(), referenceDate(),
                Constants.NULL_REAL, volatilityType_, shift_);
    }

    @Override
    public Date maxDate() {
        return Date.maxDate();
    }

    @Override
    public VolatilityType volatilityType() {
        return volatilityType_;
    }

    @Override
    protected double shiftImpl(final double optionTime, final double swapLength) {
        super.shiftImpl(optionTime, swapLength); // refuses a normal volatility
        return shift_;
    }
}
