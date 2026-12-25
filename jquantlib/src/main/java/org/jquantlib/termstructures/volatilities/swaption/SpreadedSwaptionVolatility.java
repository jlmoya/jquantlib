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
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.swaption;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.SpreadedSmileSection;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;

/**
 * Spread overlay on a base {@link SwaptionVolatilityStructure}: adds a constant additive volatility spread (via a
 * {@link Quote}) to every vol/smile returned by the base.
 *
 * <p>Port of C++ QuantLib v1.42.1
 * {@code ql/termstructures/volatility/swaption/spreadedswaptionvol.{hpp,cpp}}.
 */
public class SpreadedSwaptionVolatility extends SwaptionVolatilityStructure {

    private final Handle< SwaptionVolatilityStructure > baseVol_;
    private final Handle< Quote > spread_;

    public SpreadedSwaptionVolatility(final Handle< SwaptionVolatilityStructure > baseVol,
            final Handle< Quote > spread) {
        super(baseVol.currentLink().dayCounter(), baseVol.currentLink().businessDayConvention());
        this.baseVol_ = baseVol;
        this.spread_ = spread;
        if ( baseVol_.currentLink().allowsExtrapolation() ) {
            enableExtrapolation();
        }
        baseVol_.addObserver(this);
        spread_.addObserver(this);
    }

    //
    // TermStructure interface
    //

    @Override
    public DayCounter dayCounter() {
        return baseVol_.currentLink().dayCounter();
    }

    @Override
    public Date maxDate() {
        return baseVol_.currentLink().maxDate();
    }

    @Override
    public double maxTime() {
        return baseVol_.currentLink().maxTime();
    }

    @Override
    public Date referenceDate() {
        return baseVol_.currentLink().referenceDate();
    }

    @Override
    public Calendar calendar() {
        return baseVol_.currentLink().calendar();
    }

    @Override
    public int settlementDays() {
        return baseVol_.currentLink().settlementDays();
    }

    //
    // VolatilityTermStructure interface
    //

    @Override
    public double minStrike() {
        return baseVol_.currentLink().minStrike();
    }

    @Override
    public double maxStrike() {
        return baseVol_.currentLink().maxStrike();
    }

    //
    // SwaptionVolatilityStructure interface
    //

    @Override
    public Period maxSwapTenor() {
        return baseVol_.currentLink().maxSwapTenor();
    }

    @Override
    public VolatilityType volatilityType() {
        return baseVol_.currentLink().volatilityType();
    }

    @Override
    protected double shiftImpl(final double optionTime, final double swapLength) {
        return baseVol_.currentLink().shift(optionTime, swapLength, true);
    }

    //
    // smile section forwarders
    //

    @Override
    protected SmileSection smileSectionImpl(final Date optionDate, final Period swapTenor) {
        final SmileSection baseSmile = baseVol_.currentLink().smileSection(optionDate, swapTenor, true);
        return new SpreadedSmileSection(baseSmile, spread_);
    }

    @Override
    protected SmileSection smileSectionImpl(final double optionTime, final double swapLength) {
        final SmileSection baseSmile = baseVol_.currentLink().smileSection(optionTime, swapLength, true);
        return new SpreadedSmileSection(baseSmile, spread_);
    }

    @Override
    protected double volatilityImpl(final double optionTime, final double swapLength, final double strike) {
        return baseVol_.currentLink().volatility(optionTime, swapLength, strike, true) + spread_.currentLink().value();
    }

    @Override
    protected double volatilityImpl(final Date optionDate, final Period swapTenor, final double strike) {
        return baseVol_.currentLink().volatility(optionDate, swapTenor, strike, true) + spread_.currentLink().value();
    }
}
