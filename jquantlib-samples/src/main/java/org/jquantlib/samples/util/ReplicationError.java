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

import java.util.Locale;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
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
 * Carries out Monte Carlo simulations to evaluate the outcome (the replication error) of the discrete hedging strategy
 * over different, randomly generated scenarios of future stock price evolution.
 */
public class ReplicationError {

    private final double maturity;
    private final PlainVanillaPayoff payoff;
    private final double s0;
    private final double sigma;
    private final double r;
    private final double vega;

    public ReplicationError(final Option.Type type, final double maturity, final double strike, final double s0,
            final double sigma, final double r) {
        this.maturity = maturity;
        this.payoff = new PlainVanillaPayoff(type, strike);
        this.s0 = s0;
        this.sigma = sigma;
        this.r = r;

        // value of the option
        final double discount = JQuantMath.exp(-r * maturity);
        final BlackCalculator black = new BlackCalculator(payoff, s0 / discount, Math.sqrt(sigma * sigma * maturity),
                discount);
        System.out.println(String.format(Locale.ROOT, "Option value: %.5f", black.value()));

        // Derman and Kamal's formula needs the vega of the option
        this.vega = black.vega(maturity);

        final String fmt = "%8s | %8s | %8s | %8s | %12s | %8s | %8s";
        System.out.println();
        System.out.println(String.format(fmt, "", "", "P&L", "P&L", "Derman&Kamal", "P&L", "P&L"));
        System.out.println(
                String.format(fmt, "samples", "trades", "mean", "std.dev.", "formula", "skewness", "kurtosis"));
        System.out.println("-".repeat(78));
    }

    /** The distribution of the profit and loss over a number of paths, with another seed at each run. */
    public void compute(final int timeSteps, final int samples) {
        final Statistics s = simulate(timeSteps, samples, 0);

        // Derman and Kamal's formula
        final double theoretical = Math.sqrt(Math.PI / 4 / timeSteps) * vega * sigma;
        System.out.println(String.format(Locale.ROOT, "%8d | %8d | %8.3f | %8.2f | %12.2f | %8.2f | %8.2f", samples,
                timeSteps, s.mean(), s.standardDeviation(), theoretical, s.skewness(), s.kurtosis()));
    }

    /** @param seed 0 takes one from the clock */
    Statistics simulate(final int timeSteps, final int samples, final long seed) {
        QL.require(timeSteps > 0, "the number of steps must be > 0");

        // Black-Scholes framework: the underlying stock price evolves lognormally with a fixed known volatility that
        // stays constant throughout time.
        final Date today = Date.todaysDate();
        final DayCounter dayCount = new Actual365Fixed();
        final StochasticProcess1D diffusion = new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(s0)),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.0, dayCount)),
                new Handle<YieldTermStructure>(new FlatForward(today, r, dayCount)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(today, new Target(), sigma, dayCount)));

        // at each step the log of the stock will have drift and sigma^2 variance
        final PathGenerator<?> generator = new PathGenerator<>(diffusion, maturity, timeSteps,
                PseudoRandom.makeSequenceGenerator(timeSteps, seed), false);

        // The model generates paths, the path pricer finds the profit and loss of the replication strategy on each one,
        // and the statistics collect them.
        final MonteCarloModel<Path> model = new MonteCarloModel<Path>(
                new MonteCarloModel.PathGeneratorAdapterImpl(generator),
                new ReplicationPathPricer(payoff.optionType(), payoff.strike(), r, maturity, sigma), new Statistics(),
                false);
        model.addSamples(samples);
        return model.sampleAccumulator();
    }
}
