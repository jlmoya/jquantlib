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

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;

/**
 * Shifted lognormal Black-formula swaption engine: C++ {@code BlackSwaptionEngine}
 * ({@code ql/pricingengines/swaption/blackswaptionengine.hpp}).
 *
 * <p>The engine assumes that the exercise date lies before the start date of the swap.
 */
public class BlackSwaptionEngine extends BlackStyleSwaptionEngine {

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final double vol) {
        this(discountCurve, vol, new Actual365Fixed(), 0.0, CashAnnuityModel.DiscountCurve);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final double vol,
            final DayCounter dc, final double displacement, final CashAnnuityModel model) {
        super(BlackStyleSwaptionSpec.BLACK76, discountCurve, vol, dc, displacement, model);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final double vol,
            final DayCounter dc) {
        this(discountCurve, vol, dc, 0.0, CashAnnuityModel.DiscountCurve);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final double vol,
            final DayCounter dc, final double displacement) {
        this(discountCurve, vol, dc, displacement, CashAnnuityModel.DiscountCurve);
    }

    /** With a quote as volatility; {@link #fromVolQuote} has the default values of C++ for the other arguments. */
    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final Handle< Quote > vol,
            final DayCounter dc, final double displacement, final CashAnnuityModel model) {
        super(BlackStyleSwaptionSpec.BLACK76, discountCurve, vol, dc, displacement, model);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final Handle< Quote > vol,
            final DayCounter dc) {
        this(discountCurve, vol, dc, 0.0, CashAnnuityModel.DiscountCurve);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve, final Handle< Quote > vol,
            final DayCounter dc, final double displacement) {
        this(discountCurve, vol, dc, displacement, CashAnnuityModel.DiscountCurve);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve,
            final Handle< SwaptionVolatilityStructure > vol) {
        this(discountCurve, vol, CashAnnuityModel.DiscountCurve);
    }

    public BlackSwaptionEngine(final Handle< YieldTermStructure > discountCurve,
            final Handle< SwaptionVolatilityStructure > vol, final CashAnnuityModel model) {
        super(specFor(vol), discountCurve, vol, model);
    }

    /** With a quote as volatility. Not a constructor, because Java cannot tell the two kinds of handles apart. */
    public static BlackSwaptionEngine fromVolQuote(final Handle< YieldTermStructure > discountCurve,
            final Handle< Quote > vol) {
        return new BlackSwaptionEngine(discountCurve, vol, new Actual365Fixed(), 0.0, CashAnnuityModel.DiscountCurve);
    }

    /** C++ refuses normal volatilities here, but {@code SwaptionHelper.blackPrice} still passes them. */
    private static BlackStyleSwaptionSpec specFor(final Handle< SwaptionVolatilityStructure > vol) {
        return vol.currentLink().volatilityType() == VolatilityType.Normal
                ? BlackStyleSwaptionSpec.BACHELIER
                : BlackStyleSwaptionSpec.BLACK76;
    }
}
