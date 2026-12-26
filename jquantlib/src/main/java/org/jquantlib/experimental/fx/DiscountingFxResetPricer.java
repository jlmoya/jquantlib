/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.experimental.fx;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.currencies.Money;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

/**
 * FX-reset pricer based on the spot FX rate and two discount curves.
 * <p>
 * The rate is in units of the currency of the resettable leg per unit of the currency of the constant leg. A past
 * observation comes from {@link ExchangeRateManager} on the fixing date of the reset; a future one is projected to its
 * value date. The rate of today is projected if it is not known and
 * {@link Settings#isEnforcesTodaysHistoricFixings()} does not require it.
 * <p>
 * C++: {@code DiscountingFxResetPricer}, v1.44.1 {@code ql/experimental/fx/fxresetcashflows.{hpp,cpp}}.
 */
public class DiscountingFxResetPricer extends FxResetPricer {

    private final Currency constantLegCurrency;
    private final Currency resettableLegCurrency;
    private final Handle< YieldTermStructure > constantLegCurve;
    private final Handle< YieldTermStructure > resettableLegCurve;
    private final Handle< Quote > spotFx;
    private final boolean spotIsResettablePerConstant;
    private final Date spotFxSettleDate;

    public DiscountingFxResetPricer(final Currency constantLegCurrency, final Currency resettableLegCurrency,
            final Handle< YieldTermStructure > constantLegCurve, final Handle< YieldTermStructure > resettableLegCurve,
            final Handle< Quote > spotFx, final boolean spotIsResettablePerConstant) {
        this(constantLegCurrency, resettableLegCurrency, constantLegCurve, resettableLegCurve, spotFx,
                spotIsResettablePerConstant, new Date());
    }

    /**
     * @param spotIsResettablePerConstant whether the spot rate is in units of the resettable currency per unit of the
     *                                    constant one; otherwise it is the inverse
     * @param spotFxSettleDate            settlement date of the spot rate; the null date for the reference date of the
     *                                    curves
     */
    public DiscountingFxResetPricer(final Currency constantLegCurrency, final Currency resettableLegCurrency,
            final Handle< YieldTermStructure > constantLegCurve, final Handle< YieldTermStructure > resettableLegCurve,
            final Handle< Quote > spotFx, final boolean spotIsResettablePerConstant, final Date spotFxSettleDate) {
        this.constantLegCurrency = constantLegCurrency;
        this.resettableLegCurrency = resettableLegCurrency;
        this.constantLegCurve = constantLegCurve;
        this.resettableLegCurve = resettableLegCurve;
        this.spotFx = spotFx;
        this.spotIsResettablePerConstant = spotIsResettablePerConstant;
        this.spotFxSettleDate = spotFxSettleDate.clone();
        QL.require(!constantLegCurve.empty() && !resettableLegCurve.empty(),
                "Discounting term structure handle is empty.");
        QL.require(!spotFx.empty(), "FX spot quote handle is empty.");
        constantLegCurve.addObserver(this);
        resettableLegCurve.addObserver(this);
        spotFx.addObserver(this);
    }

    public Currency constantLegCurrency() {
        return constantLegCurrency;
    }

    public Currency resettableLegCurrency() {
        return resettableLegCurrency;
    }

    @Override
    public double fxRate(final FxReset reset) {
        final YieldTermStructure constantCurve = constantLegCurve.currentLink();
        final YieldTermStructure resettableCurve = resettableLegCurve.currentLink();
        final Date referenceDate = resettableCurve.referenceDate();
        final Settings settings = new Settings();
        final Date today = settings.evaluationDate();

        if ( reset.fixingDate().lt(today)
                || (reset.fixingDate().equals(today) && settings.isEnforcesTodaysHistoricFixings()) ) {
            return historicalRate(reset.fixingDate());
        }
        if ( reset.fixingDate().equals(today) ) {
            try {
                return historicalRate(reset.fixingDate());
            } catch ( final LibraryException e ) {
                // the fixing of today may not have been published yet: forecast it
            }
        }

        double spot = spotFx.currentLink().value();
        if ( !spotIsResettablePerConstant ) {
            QL.require(spot != 0.0, "FX spot quote cannot be zero");
            spot = 1.0 / spot;
        }

        final Date settleDate = spotFxSettleDate.isNull() ? referenceDate : spotFxSettleDate;
        final double constantSettleDiscount = constantCurve.discount(settleDate);
        requireDiscount(constantSettleDiscount, constantLegCurrency, settleDate);
        final double referenceDateFx = spot * resettableCurve.discount(settleDate) / constantSettleDiscount;

        final double resettableResetDiscount = resettableCurve.discount(reset.valueDate());
        requireDiscount(resettableResetDiscount, resettableLegCurrency, reset.valueDate());
        return referenceDateFx * constantCurve.discount(reset.valueDate()) / resettableResetDiscount;
    }

    static void requireDiscount(final double discount, final Currency currency, final Date date) {
        if ( !(discount != 0.0) ) {
            throw new LibraryException(
                    "Discount factor for currency " + currency + " at " + date + " cannot be zero");
        }
    }

    private double historicalRate(final Date fixingDate) {
        final ExchangeRate exchangeRate =
                ExchangeRateManager.getInstance().lookup(constantLegCurrency, resettableLegCurrency, fixingDate);
        final double fx = exchangeRate.exchange(new Money(1.0, constantLegCurrency)).value();
        if ( !(fx > 0.0) ) {
            throw new LibraryException("FX fixing from " + constantLegCurrency + " to " + resettableLegCurrency + " on "
                    + fixingDate + " must be positive");
        }
        return fx;
    }
}
