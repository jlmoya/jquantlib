/*
 Copyright (C) 2008 Srinivas Hasti

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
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
 Copyright (C) 2002, 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2007 StatPro Italia srl
 Copyright (C) 2007 Affine Group Limited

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
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.lattices.BlackScholesLattice;
import org.jquantlib.methods.lattices.Tree;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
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
 * Pricing engine for vanilla options using binomial trees
 *
 * @author Srinivas Hasti
 * @author Richard Gomes
 * @category vanillaengines
 * @test the correctness of the returned values is tested by checking it against analytic results.
 * @todo Greeks are not overly accurate. They could be improved by building a tree so that it has three points at the
 * current time. The value would be fetched from the middle one, while the two side points would be used for estimating
 * partial derivatives.
 */
//ZH: remove abstract
@SuppressWarnings("unchecked")
public class BinomialVanillaEngine< T extends Tree > extends VanillaOption.EngineImpl {

    //
    // private final fields
    //

    final private GeneralizedBlackScholesProcess process;
    final private int timeSteps_;
    final private VanillaOption.ArgumentsImpl a;
    final private VanillaOption.ResultsImpl r;
    final private Option.GreeksImpl greeks;
    final private Option.MoreGreeksImpl moreGreeks;

    //
    // private fields
    //

    private final Class< ? extends Tree > classT;

    //
    // public constructors
    //

    public BinomialVanillaEngine(final Class< ? extends Tree > classT, final GeneralizedBlackScholesProcess process,
            final int timeSteps) {
        this.classT = classT;
        QL.require(timeSteps >= 2, "at least 2 time steps required, " + timeSteps + " provided");
        this.timeSteps_ = timeSteps;
        this.a = (VanillaOption.ArgumentsImpl) arguments_;
        this.r = (VanillaOption.ResultsImpl) results_;
        this.greeks = r.greeks();
        this.moreGreeks = r.moreGreeks();
        this.process = process;
        this.process.addObserver(this);
    }

    //
    // private methods
    //

    private Object getTreeInstance(final StochasticProcess1D bs, final /*@Date*/ double maturity, final int timeSteps,
            final /*@Real*/ double strike) {
        try {
            // Phase 4a A.1: ExtendedTian aligned with C++ (4-arg ctor incl. unused strike),
            // so all extended-binomial trees share a single reflection path.
            final Constructor< T > c = (Constructor< T >) classT.getConstructor(StochasticProcess1D.class, double.class,
                    int.class, double.class);
            return classT.cast(c.newInstance(bs, maturity, timeSteps, strike));
        } catch ( final InvocationTargetException e ) {
            throw e.getCause() instanceof final LibraryException refused ? refused : new LibraryException(e);
        } catch ( final Exception e ) {
            throw new LibraryException(e); // QA:[RG]::verified
        }
    }

    //
    // implements PricingEngine
    //

    @Override
    public void calculate() /*@ReadOnly*/ {
        final DayCounter rfdc = process.riskFreeRate().currentLink().dayCounter();
        final DayCounter divdc = process.dividendYield().currentLink().dayCounter();
        final DayCounter voldc = process.blackVolatility().currentLink().dayCounter();
        final Calendar volcal = process.blackVolatility().currentLink().calendar();

        final double s0 = process.stateVariable().currentLink().value();
        QL.require(s0 > 0.0, "negative or null underlying given");
        final double v = process.blackVolatility().currentLink().blackVol(a.exercise.lastDate(), s0);
        final Date maturityDate = a.exercise.lastDate();

        final double rRate = process.riskFreeRate().currentLink()
                .zeroRate(maturityDate, rfdc, Compounding.Continuous, Frequency.NoFrequency).rate();
        final double qRate = process.dividendYield().currentLink()
                .zeroRate(maturityDate, divdc, Compounding.Continuous, Frequency.NoFrequency).rate();
        final Date referenceDate = process.riskFreeRate().currentLink().referenceDate();

        // binomial trees with constant coefficient
        final Handle< YieldTermStructure > flatRiskFree = new Handle< YieldTermStructure >(
                new FlatForward(referenceDate, rRate, rfdc));
        final Handle< YieldTermStructure > flatDividends = new Handle< YieldTermStructure >(
                new FlatForward(referenceDate, qRate, divdc));
        final Handle< BlackVolTermStructure > flatVol = new Handle< BlackVolTermStructure >(
                new BlackConstantVol(referenceDate, volcal, v, voldc));
        QL.require(a.payoff instanceof PlainVanillaPayoff, "non-plain payoff given");
        final PlainVanillaPayoff payoff = (PlainVanillaPayoff) a.payoff;

        final double maturity = rfdc.yearFraction(referenceDate, maturityDate);

        final StochasticProcess1D bs = new GeneralizedBlackScholesProcess(process.stateVariable(), flatDividends,
                flatRiskFree, flatVol);
        final TimeGrid grid = new TimeGrid(maturity, timeSteps_);
        final Tree tree = (Tree) getTreeInstance(bs, maturity, timeSteps_, payoff.strike());

        final BlackScholesLattice< Tree > lattice = new BlackScholesLattice< Tree >(tree, rRate, maturity, timeSteps_);
        final DiscretizedVanillaOption option = new DiscretizedVanillaOption(a, process, grid);

        option.initialize(lattice, maturity);

        // Partial derivatives calculated from various points in the binomial tree
        // (see J.C.Hull, "Options, Futures and other derivatives", 6th edition, pp 397/398)

        // Rollback to third-last step, and get underlying prices (s2) & option values (p2) at this point
        option.rollback(grid.at(2));
        final Array va2 = option.values();
        QL.require(va2.size() == 3, "Expect 3 nodes in grid at second step");
        final double p2u = va2.get(2); // up
        final double p2m = va2.get(1); // mid
        final double p2d = va2.get(0); // down (low)
        final double s2u = lattice.underlying(2, 2); // up price
        final double s2m = lattice.underlying(2, 1); // middle price
        final double s2d = lattice.underlying(2, 0); // down (low) price

        // A tree whose up and down factors round to the same number has every node of a step at one price. Its value is
        // kept, but there are no differences to take the greeks from (C++ v1.44.1 binomialengine.hpp:138-176).
        final double gamma;
        if ( s2u > s2m && s2m > s2d ) {
            // calculate gamma by taking the first derivate of the two deltas
            final double delta2u = (p2u - p2m) / (s2u - s2m);
            final double delta2d = (p2m - p2d) / (s2m - s2d);
            gamma = (delta2u - delta2d) / ((s2u - s2d) / 2);
        } else {
            gamma = Constants.NULL_REAL;
        }

        // Rollback to second-last step, and get option values (p1) at this point
        option.rollback(grid.at(1));
        final Array va = option.values();
        QL.require(va.size() == 2, "Expect 2 nodes in grid at first step");
        final double p1u = va.get(1);
        final double p1d = va.get(0);
        final double s1u = lattice.underlying(1, 1); // up (high) price
        final double s1d = lattice.underlying(1, 0); // down (low) price

        final double delta = s1u > s1d ? (p1u - p1d) / (s1u - s1d) : Constants.NULL_REAL;

        // Finally, rollback to t=0
        option.rollback(0.0);
        final double p0 = option.presentValue();

        // Store results
        r.value = p0;
        greeks.delta = delta;
        greeks.gamma = gamma;
        greeks.theta = delta == Constants.NULL_REAL || gamma == Constants.NULL_REAL
                ? Constants.NULL_REAL
                : greeks.blackScholesTheta(process, r.value, greeks.delta, greeks.gamma);
    }

}
