/*
 Copyright (C) 2009 Q.Boiler, Ueli Hofstetter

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
package org.jquantlib.samples.util;

import static org.jquantlib.util.DataFormatters.number;

import java.util.Locale;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.montecarlo.MonteCarloModel;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathGenerator;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.calendars.Target;

/**
 * Monte Carlo simulations of the outcome (the replication error) of the discrete hedging strategy over different,
 * randomly generated scenarios of the future stock price.
 */
public class ReplicationError {

    private final double maturity;
    private final PlainVanillaPayoff payoff;
    private final double s0;
    private final double sigma;
    private final double r;
    private final BlackCalculator black;

    public ReplicationError(final Option.Type type, final double maturity, final double strike, final double s0,
            final double sigma, final double r) {
        this.maturity = maturity;
        this.payoff = new PlainVanillaPayoff(type, strike);
        this.s0 = s0;
        this.sigma = sigma;
        this.r = r;

        final double rDiscount = JQuantMath.exp(-r * maturity);
        final double qDiscount = 1.0;
        this.black = new BlackCalculator(payoff, s0 * qDiscount / rDiscount, Math.sqrt(sigma * sigma * maturity),
                rDiscount);

        System.out.println("Option value: " + number(optionValue()));
        System.out.println();
        final String format = "%8s | %8s | %8s | %8s | %12s | %8s | %8s%n";
        System.out.printf(format, " ", " ", "P&L", "P&L", "Derman&Kamal", "P&L", "P&L");
        System.out.printf(format, "samples", "trades", "mean", "std.dev.", "formula", "skewness", "kurtosis");
        System.out.println("-".repeat(78));
    }

    public double optionValue() {
        return black.value();
    }

    /** The standard deviation of the profit and loss by the formula of Derman and Kamal. */
    public double theoreticalStandardDeviation(final int nTimeSteps) {
        return Math.sqrt(Constants.M_PI / 4 / nTimeSteps) * black.vega(maturity) * sigma;
    }

    /** Prints the distribution of the profit and loss over {@code nSamples} paths. */
    public void compute(final int nTimeSteps, final int nSamples) {
        final Statistics profitAndLoss = simulate(nTimeSteps, nSamples, 0);
        System.out.printf(Locale.ROOT, "%8d | %8d | %8.3f | %8.2f | %12.2f | %8.2f | %8.2f%n", nSamples, nTimeSteps,
                profitAndLoss.mean(), profitAndLoss.standardDeviation(), theoreticalStandardDeviation(nTimeSteps),
                profitAndLoss.skewness(), profitAndLoss.kurtosis());
    }

    /** The profit and loss over {@code nSamples} paths; a seed of zero is a random one. */
    public Statistics simulate(final int nTimeSteps, final int nSamples, final long seed) {
        QL.require(nTimeSteps > 0, "the number of steps must be > 0");

        // the stock price evolves lognormally with a fixed volatility
        final Date today = Date.todaysDate();
        final DayCounter dayCount = new Actual365Fixed();
        final Handle<Quote> stateVariable = new Handle<>(new SimpleQuote(s0));
        final Handle<YieldTermStructure> riskFreeRate = new Handle<>(new FlatForward(today, r, dayCount));
        final Handle<YieldTermStructure> dividendYield = new Handle<>(new FlatForward(today, 0.0, dayCount));
        final Handle<BlackVolTermStructure> volatility =
                new Handle<>(new BlackConstantVol(today, new Target(), sigma, dayCount));
        final StochasticProcess1D diffusion =
                new BlackScholesMertonProcess(stateVariable, dividendYield, riskFreeRate, volatility);

        final boolean brownianBridge = false;
        final var pathGenerator = new PathGenerator<>(diffusion, maturity, nTimeSteps,
                PseudoRandom.makeSequenceGenerator(nTimeSteps, seed), brownianBridge);
        final var pathPricer = new ReplicationPathPricer(payoff.optionType(), payoff.strike(), r, maturity, sigma);

        final MonteCarloModel<Path> simulation = new MonteCarloModel<>(
                new MonteCarloModel.PathGeneratorAdapterImpl(pathGenerator), pathPricer, new Statistics(), false);
        simulation.addSamples(nSamples);
        return simulation.sampleAccumulator();
    }
}
