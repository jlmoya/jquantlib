/*
 Copyright (C) 2009 Richard Gomes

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
 Copyright (C) 2004 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.DividendVanillaOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;

import java.util.List;

/**
 * Analytic pricing engine for European options with discrete dividends
 *
 * @author <Richard Gomes>
 * @category vanillaengines
 */
public class AnalyticDividendEuropeanEngine extends DividendVanillaOption.EngineImpl {

    //
    // private final fields
    //

    private final GeneralizedBlackScholesProcess process;
    private final DividendSchedule dividends;
    private final DividendVanillaOption.ArgumentsImpl a;
    private final DividendVanillaOption.ResultsImpl r;
    private final Option.GreeksImpl greeks;
    private final Option.MoreGreeksImpl moreGreeks;

    //
    // public constructors
    //

    /** The dividends come from the option, which must be a {@link DividendVanillaOption}. */
    public AnalyticDividendEuropeanEngine(final GeneralizedBlackScholesProcess process) {
        this(process, null);
    }

    public AnalyticDividendEuropeanEngine(final GeneralizedBlackScholesProcess process,
            final DividendSchedule dividends) {
        this.dividends = dividends == null ? null : (DividendSchedule) dividends.clone();
        this.a = (DividendVanillaOption.ArgumentsImpl) arguments_;
        this.r = (DividendVanillaOption.ResultsImpl) results_;
        this.greeks = r.greeks();
        this.moreGreeks = r.moreGreeks();
        this.process = process;
        this.process.addObserver(this);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.pricingengines.PricingEngine#calculate()
     */
    @Override
    public void calculate() /* @ReadOnly */ {

        final List< ? extends CashFlow > dividends = this.dividends != null ? this.dividends : a.cashFlow;
        QL.require(a.exercise.type() == Exercise.Type.European, "not an European option");

        QL.require(a.payoff instanceof StrikedTypePayoff, "non-striked payoff given");
        final StrikedTypePayoff payoff = (StrikedTypePayoff) a.payoff;
        QL.require(payoff != null, "non-striked payoff given");

        final Date settlementDate = process.riskFreeRate().currentLink().referenceDate();
        double riskless = 0.0;
        for ( int i = 0; i < dividends.size(); i++ ) {
            final CashFlow cashflow = dividends.get(i);
            if ( cashflow.date().ge(settlementDate) && cashflow.date().le(a.exercise.lastDate()) ) {
                // v1.44.1 align: divide rTS.discount by qTS.discount so that the dividend
                // PV is in spot units net of the dividend yield (matches C++
                // analyticdividendeuropeanengine.cpp lines 27-30).
                riskless += cashflow.amount() * process.riskFreeRate().currentLink().discount(cashflow.date())
                        / process.dividendYield().currentLink().discount(cashflow.date());
            }
        }

        final double spot = process.stateVariable().currentLink().value() - riskless;
        QL.require(spot > 0.0, "negative or null underlying after subtracting dividends");

        final /*@DiscountFactor*/ double dividendDiscount = process.dividendYield().currentLink()
                .discount(a.exercise.lastDate());
        final /*@DiscountFactor*/ double riskFreeDiscount = process.riskFreeRate().currentLink()
                .discount(a.exercise.lastDate());
        final double forwardPrice = spot * dividendDiscount / riskFreeDiscount;

        final double variance = process.blackVolatility().currentLink()
                .blackVariance(a.exercise.lastDate(), payoff.strike());
        final BlackCalculator black = new BlackCalculator(payoff, forwardPrice, Math.sqrt(variance), riskFreeDiscount);

        r.value = black.value();
        greeks.delta = black.delta(spot);
        greeks.gamma = black.gamma(spot);

        final DayCounter rfdc = process.riskFreeRate().currentLink().dayCounter();
        final DayCounter dydc = process.dividendYield().currentLink().dayCounter();
        final DayCounter voldc = process.blackVolatility().currentLink().dayCounter();
        /*@Time*/
        double t = voldc.yearFraction(process.blackVolatility().currentLink().referenceDate(), a.exercise.lastDate());
        greeks.vega = black.vega(t);

        double delta_theta = 0.0, delta_rho = 0.0;
        for ( int i = 0; i < dividends.size(); i++ ) {
            final CashFlow cashflow = dividends.get(i);
            final Date d = cashflow.date();
            if ( d.ge(settlementDate) && d.le(a.exercise.lastDate()) ) {
                final YieldTermStructure riskFree = process.riskFreeRate().currentLink();
                final YieldTermStructure dividendYield = process.dividendYield().currentLink();
                delta_theta -= cashflow.amount() * (
                        riskFree.zeroRate(d, rfdc, Compounding.Continuous, Frequency.Annual).rate()
                                - dividendYield.zeroRate(d, dydc, Compounding.Continuous, Frequency.Annual).rate())
                        * riskFree.discount(d) / dividendYield.discount(d);
                final /*@Time*/ double td = process.time(d);
                delta_rho += cashflow.amount() * td * riskFree.discount(td) / dividendYield.discount(td);
            }
        }
        t = process.time(a.exercise.lastDate());
        try {
            greeks.theta = black.theta(spot, t) + delta_theta * black.delta(spot);
        } catch ( final LibraryException e ) {
            greeks.theta = Constants.NULL_REAL;
        }

        greeks.rho = black.rho(t) + delta_rho * black.delta(spot);
    }

}
