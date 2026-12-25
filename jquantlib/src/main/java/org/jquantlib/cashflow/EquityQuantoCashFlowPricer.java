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
 Copyright (C) 2023 Marcin Rybacki

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.QuantoTermStructure;
import org.jquantlib.time.calendars.NullCalendar;

/**
 * Quanto-corrected pricer for {@link EquityCashFlow}.
 *
 * <p>Port of C++ {@code EquityQuantoCashFlowPricer} ({@code ql/cashflows/equitycashflow.cpp}): the index is forecast on
 * a copy whose interest rates are the quanto currency's and whose dividend yields are a {@link QuantoTermStructure}.
 *
 * @author JQuantLib migration team (Phase 5d.5-EQ)
 */
public class EquityQuantoCashFlowPricer extends EquityCashFlowPricer {

    private final Handle< YieldTermStructure > quantoCurrencyTermStructure_;
    private final Handle< BlackVolTermStructure > equityVolatility_;
    private final Handle< BlackVolTermStructure > fxVolatility_;
    private final Handle< ? extends Quote > correlation_;

    //
    // public constructors
    //

    public EquityQuantoCashFlowPricer(final Handle< YieldTermStructure > quantoCurrencyTermStructure,
            final Handle< BlackVolTermStructure > equityVolatility, final Handle< BlackVolTermStructure > fxVolatility,
            final Handle< ? extends Quote > correlation) {
        this.quantoCurrencyTermStructure_ = quantoCurrencyTermStructure;
        this.equityVolatility_ = equityVolatility;
        this.fxVolatility_ = fxVolatility;
        this.correlation_ = correlation;

        this.quantoCurrencyTermStructure_.addObserver(this);
        this.equityVolatility_.addObserver(this);
        this.fxVolatility_.addObserver(this);
        this.correlation_.addObserver(this);
    }

    //
    // implements EquityCashFlowPricer
    //

    @Override
    public void initialize(final EquityCashFlow cashFlow) {
        if ( !(cashFlow.index() instanceof EquityIndex) ) {
            QL.require(false, "Equity index required.");
        }
        index_ = (EquityIndex) cashFlow.index();
        baseDate_ = cashFlow.baseDate();
        fixingDate_ = cashFlow.fixingDate();
        QL.require(!fixingDate_.lt(baseDate_), "Fixing date cannot fall before base date.");
        growthOnlyPayoff_ = cashFlow.growthOnly();

        QL.require(quantoCurrencyTermStructure_ != null && !quantoCurrencyTermStructure_.empty(),
                "Quanto currency term structure handle cannot be empty.");
        QL.require(equityVolatility_ != null && !equityVolatility_.empty(),
                "Equity volatility term structure handle cannot be empty.");
        QL.require(fxVolatility_ != null && !fxVolatility_.empty(),
                "FX volatility term structure handle cannot be empty.");
        QL.require(correlation_ != null && !correlation_.empty(), "Correlation handle cannot be empty.");

        QL.require(quantoCurrencyTermStructure_.currentLink().referenceDate()
                        .equals(equityVolatility_.currentLink().referenceDate()) && equityVolatility_.currentLink()
                        .referenceDate().equals(fxVolatility_.currentLink().referenceDate()),
                "Quanto currency term structure, equity and FX volatility need to have " + "the same reference date.");
    }

    @Override
    public double price() {
        final double strike = index_.fixing(fixingDate_);
        final Handle< YieldTermStructure > dividendHandle = configureDividendHandle(index_.equityDividendCurve());
        QL.require(!index_.equityInterestRateCurve().empty(),
                "null interest rate term structure set to this instance of " + index_.name());

        final Handle< YieldTermStructure > quantoTermStructure = new Handle< YieldTermStructure >(
                new QuantoTermStructure(dividendHandle, quantoCurrencyTermStructure_,
                        index_.equityInterestRateCurve(), equityVolatility_, strike, fxVolatility_, 1.0,
                        correlation_.currentLink().value()));
        final EquityIndex quantoIndex = index_.clone(quantoCurrencyTermStructure_, quantoTermStructure,
                index_.spot());

        final double i0 = quantoIndex.fixing(baseDate_);
        final double i1 = quantoIndex.fixing(fixingDate_);

        if ( growthOnlyPayoff_ ) {
            return i1 / i0 - 1.0;
        }
        return i1 / i0;
    }

    private static Handle< YieldTermStructure > configureDividendHandle(final Handle< YieldTermStructure > handle) {
        if ( handle == null || handle.empty() ) {
            return new Handle< YieldTermStructure >(new FlatForward(0, new NullCalendar(),
                    new Handle< Quote >(new SimpleQuote(0.0)), new Actual365Fixed()));
        }
        return handle;
    }
}
