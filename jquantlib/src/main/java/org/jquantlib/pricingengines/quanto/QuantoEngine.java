/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2002, 2003 Ferdinando Ametrano
 Copyright (C) 2007 StatPro Italia srl
*/

package org.jquantlib.pricingengines.quanto;

import org.jquantlib.QL;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.QuantoTermStructure;

/**
 * Quanto engine: the option is priced by another engine on a process whose dividend yield has the quanto adjustment.
 *
 * <p>Port of the template {@code QuantoEngine<Instr, Engine>} in {@code ql/pricingengines/quanto/quantoengine.hpp}. The
 * subclasses choose the engine and the instrument.
 *
 * <p>Only a simple {@link GeneralizedBlackScholesProcess} is supported, not one with jumps.
 */
public abstract class QuantoEngine< A extends OneAssetOption.Arguments, R extends OneAssetOption.Results >
        extends GenericEngine< A, R > {

    private final GeneralizedBlackScholesProcess process_;
    private final Handle< YieldTermStructure > foreignRiskFreeRate_;
    private final Handle< BlackVolTermStructure > exchangeRateVolatility_;
    private final Handle< ? extends Quote > correlation_;

    protected QuantoEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > foreignRiskFreeRate,
            final Handle< BlackVolTermStructure > exchangeRateVolatility, final Handle< ? extends Quote > correlation,
            final A arguments, final R results) {
        super(arguments, results);
        this.process_ = process;
        this.foreignRiskFreeRate_ = foreignRiskFreeRate;
        this.exchangeRateVolatility_ = exchangeRateVolatility;
        this.correlation_ = correlation;
        this.process_.addObserver(this);
        this.foreignRiskFreeRate_.addObserver(this);
        this.exchangeRateVolatility_.addObserver(this);
        this.correlation_.addObserver(this);
    }

    /** The engine that prices the option on the adjusted process. */
    protected abstract PricingEngine originalEngine(GeneralizedBlackScholesProcess quantoProcess);

    /** Copies the arguments of this engine to those of the original one. */
    protected void copyArguments(final PricingEngine.Arguments originalArguments) {
        final Option.ArgumentsImpl from = (Option.ArgumentsImpl) arguments_;
        final Option.ArgumentsImpl to = (Option.ArgumentsImpl) originalArguments;
        to.payoff = from.payoff;
        to.exercise = from.exercise;
    }

    /** Stores the sensitivities to the exchange-rate volatility, the foreign rate and the correlation. */
    protected abstract void setQuantoResults(double qvega, double qrho, double qlambda);

    @Override
    public void calculate() {
        final Option.ArgumentsImpl a = (Option.ArgumentsImpl) arguments_;
        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;

        // the at-the-money level of the exchange rate would be needed here
        final double exchangeRateATMlevel = 1.0;

        QL.require(a.payoff instanceof StrikedTypePayoff, "non-striked payoff given");
        final double strike = ((StrikedTypePayoff) a.payoff).strike();

        final Handle< ? extends Quote > spot = process_.stateVariable();
        QL.require(spot.currentLink().value() > 0.0, "negative or null underlying");
        final Handle< YieldTermStructure > dividendYield = new Handle< YieldTermStructure >(
                new QuantoTermStructure(process_.dividendYield(), process_.riskFreeRate(), foreignRiskFreeRate_,
                        process_.blackVolatility(), strike, exchangeRateVolatility_, exchangeRateATMlevel,
                        correlation_.currentLink().value()));

        final PricingEngine originalEngine = originalEngine(
                new GeneralizedBlackScholesProcess(spot, dividendYield, process_.riskFreeRate(),
                        process_.blackVolatility()));
        originalEngine.reset();
        copyArguments(originalEngine.getArguments());
        originalEngine.getArguments().validate();
        originalEngine.calculate();

        final OneAssetOption.ResultsImpl originalResults = (OneAssetOption.ResultsImpl) originalEngine.getResults();
        final Option.GreeksImpl original = originalResults.greeks();
        final Option.GreeksImpl greeks = r.greeks();
        final double dividendRho = original.dividendRho;

        r.value = originalResults.value;
        greeks.delta = original.delta;
        greeks.gamma = original.gamma;
        greeks.theta = original.theta;
        if ( original.rho != Constants.NULL_REAL && dividendRho != Constants.NULL_REAL ) {
            greeks.rho = original.rho + dividendRho;
            greeks.dividendRho = dividendRho;
        } else {
            greeks.rho = greeks.dividendRho = Constants.NULL_REAL;
        }
        final double exchangeRateFlatVol = exchangeRateVolatility_.currentLink()
                .blackVol(a.exercise.lastDate(), exchangeRateATMlevel);
        if ( original.vega != Constants.NULL_REAL && dividendRho != Constants.NULL_REAL ) {
            greeks.vega = original.vega + correlation_.currentLink().value() * exchangeRateFlatVol * dividendRho;
        } else {
            greeks.vega = Constants.NULL_REAL;
        }

        if ( dividendRho != Constants.NULL_REAL ) {
            final double volatility = process_.blackVolatility().currentLink()
                    .blackVol(a.exercise.lastDate(), process_.stateVariable().currentLink().value());
            setQuantoResults(correlation_.currentLink().value() * volatility * dividendRho, -dividendRho,
                    exchangeRateFlatVol * volatility * dividendRho);
        } else {
            setQuantoResults(Constants.NULL_REAL, Constants.NULL_REAL, Constants.NULL_REAL);
        }
    }
}
