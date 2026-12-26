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

import org.jquantlib.QL;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.montecarlo.Path;
import org.jquantlib.methods.montecarlo.PathPricer;
import org.jquantlib.pricingengines.BlackCalculator;

/**
 * The profit and loss of someone who sells an option and hedges it at each time of the path.
 *
 * <p>In each scenario the trades are spaced evenly in time over the life of the option and use the Black-Scholes hedge
 * ratio.
 */
public class ReplicationPathPricer extends PathPricer<Path> {

    private final Option.Type type;
    private final double strike;
    private final double r;
    private final double maturity;
    private final double sigma;

    public ReplicationPathPricer(final Option.Type type, final double strike, final double r, final double maturity,
            final double sigma) {
        QL.require(strike > 0.0, "strike must be positive");
        QL.require(r >= 0.0, "risk free rate (r) must be positive or zero");
        QL.require(maturity > 0.0, "maturity must be positive");
        QL.require(sigma >= 0.0, "volatility (sigma) must be positive or zero");
        this.type = type;
        this.strike = strike;
        this.r = r;
        this.maturity = maturity;
        this.sigma = sigma;
    }

    @Override
    public Double op(final Path path) {
        final int n = path.length() - 1;
        QL.require(n > 0, "the path cannot be empty");

        // discrete hedging interval
        final double dt = maturity / n;
        double t = 0.0;
        double stock = path.front();

        // the initial deal: sell the option at its Black-Scholes price and buy stock to hedge it
        BlackCalculator black = black(stock, maturity);
        double stockAmount = black.delta(stock);
        double moneyAccount = black.value() - stockAmount * stock;

        // hedging during the life of the option
        for (int step = 0; step < n - 1; step++) {
            t += dt;
            moneyAccount *= JQuantMath.exp(r * dt);
            stock = path.get(step + 1);
            black = black(stock, maturity - t);
            final double delta = black.delta(stock);
            moneyAccount -= (delta - stockAmount) * stock;
            stockAmount = delta;
        }

        // expiration: deliver the payoff to the holder of the option and sell the stock
        moneyAccount *= JQuantMath.exp(r * dt);
        stock = path.get(n);
        moneyAccount -= new PlainVanillaPayoff(type, strike).get(stock);
        moneyAccount += stockAmount * stock;
        return moneyAccount;
    }

    /** For simplicity the stock pays no dividends. */
    private BlackCalculator black(final double stock, final double timeToMaturity) {
        final double discount = JQuantMath.exp(-r * timeToMaturity);
        return new BlackCalculator(new PlainVanillaPayoff(type, strike), stock / discount,
                Math.sqrt(sigma * sigma * timeToMaturity), discount);
    }
}
