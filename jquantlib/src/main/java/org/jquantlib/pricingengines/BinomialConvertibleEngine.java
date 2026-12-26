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
package org.jquantlib.pricingengines;

import org.jquantlib.QL;
import org.jquantlib.cashflow.Dividend;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.bonds.ConvertibleBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.methods.lattices.BinomialTree;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.methods.lattices.TsiveriotisFernandesLattice;
import org.jquantlib.pricingengines.hybrid.DiscretizedConvertible;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.TimeGrid;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

/**
 * Binomial Tsiveriotis-Fernandes engine for convertible bonds
 *
 * @param <E>
 * @author Richard Gomes
 * @author Zahid HussainS
 * @category hybridengines
 */
// Temp hack to pass class of T

public class BinomialConvertibleEngine< T extends BinomialTree > extends ConvertibleBond.Engine {

    //
    // private fields
    //

    private final int timeSteps_;
    private final GeneralizedBlackScholesProcess process_;
    private final Handle< Quote > creditSpread_;
    private final DividendSchedule dividends_;

    private final Class< T > typeT;

    //
    // public constructors
    //

    public BinomialConvertibleEngine(final Class< T > typeT, final GeneralizedBlackScholesProcess process,
            final int timeSteps, final Handle< Quote > creditSpread) {
        this(typeT, process, timeSteps, creditSpread, new DividendSchedule());
    }

    public BinomialConvertibleEngine(final Class< T > typeT, final GeneralizedBlackScholesProcess process,
            final int timeSteps, final Handle< Quote > creditSpread, final DividendSchedule dividends) {
        this.typeT = typeT;
        this.process_ = process;
        this.timeSteps_ = timeSteps;
        this.creditSpread_ = creditSpread;
        this.dividends_ = (DividendSchedule) dividends.clone();
        QL.require(timeSteps > 0, "timeSteps must be positive, " + timeSteps + " not allowed");
        this.process_.addObserver(this);
        this.creditSpread_.addObserver(this);
    }

    public Handle< Quote > creditSpread() {
        return creditSpread_;
    }

    public DividendSchedule dividends() {
        return dividends_;
    }

    @Override
    public void calculate() {

        final DayCounter rfdc = process_.riskFreeRate().currentLink().dayCounter();
        final DayCounter divdc = process_.dividendYield().currentLink().dayCounter();
        final DayCounter voldc = process_.blackVolatility().currentLink().dayCounter();
        final Calendar volcal = process_.blackVolatility().currentLink().calendar();

        double s0 = process_.x0();
        QL.require(s0 > 0.0, "negative or null underlying");
        final double /*Volatility*/ v = process_.blackVolatility().currentLink()
                .blackVol(arguments_.exercise.lastDate(), s0);
        final Date maturityDate = arguments_.exercise.lastDate();
        final double /*Rate*/ riskFreeRate = process_.riskFreeRate().currentLink()
                .zeroRate(maturityDate, rfdc, Compounding.Continuous, Frequency.NoFrequency).rate();
        final double q = process_.dividendYield().currentLink()
                .zeroRate(maturityDate, divdc, Compounding.Continuous, Frequency.NoFrequency).rate();
        final Date referenceDate = process_.riskFreeRate().currentLink().referenceDate();

        // subtract dividends
        for ( final Dividend dividend : dividends_ ) {
            if ( dividend.date().ge(referenceDate) ) {
                s0 -= dividend.amount() * process_.riskFreeRate().currentLink().discount(dividend.date());
            }
        }
        QL.require(s0 > 0.0, "negative value after subtracting dividends");

        // binomial trees with constant coefficient
        final Handle< Quote > underlying = new Handle< Quote >(new SimpleQuote(s0));
        final Handle< YieldTermStructure > flatRiskFree = new Handle< YieldTermStructure >(
                new FlatForward(referenceDate, riskFreeRate, rfdc));
        final Handle< YieldTermStructure > flatDividends = new Handle< YieldTermStructure >(
                new FlatForward(referenceDate, q, divdc));
        final Handle< BlackVolTermStructure > flatVol = new Handle< BlackVolTermStructure >(
                new BlackConstantVol(referenceDate, volcal, v, voldc));

        final double maturity = rfdc.yearFraction(arguments_.settlementDate, maturityDate);
        final double strike = arguments_.redemption / arguments_.conversionRatio;

        final GeneralizedBlackScholesProcess bs = new GeneralizedBlackScholesProcess(underlying, flatDividends,
                flatRiskFree, flatVol);
        final T tree;
        try {
            final Constructor< T > c = typeT.getConstructor(StochasticProcess1D.class, double.class, int.class,
                    double.class);
            tree = typeT.cast(c.newInstance(bs, maturity, timeSteps_, strike));
        } catch ( final InvocationTargetException e ) {
            throw e.getCause() instanceof final LibraryException refused ? refused : new LibraryException(e);
        } catch ( final Exception e ) {
            throw new LibraryException(e); // QA:[RG]::verified
        }

        final double creditSpread = creditSpread_.currentLink().value();

        final Lattice lattice = new TsiveriotisFernandesLattice< T >(tree, riskFreeRate, maturity, timeSteps_,
                creditSpread, v, q);

        final DiscretizedConvertible convertible = new DiscretizedConvertible(arguments_, bs, dividends_,
                creditSpread_, new TimeGrid(maturity, timeSteps_));

        convertible.initialize(lattice, maturity);
        convertible.rollback(0.0);
        results_.value = results_.settlementValue = convertible.presentValue();
        QL.ensure(results_.value < Double.MAX_VALUE, "floating-point overflow on tree grid");
    }

}
