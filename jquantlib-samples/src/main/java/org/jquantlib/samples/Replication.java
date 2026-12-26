/*!
 Copyright (C) 2006 StatPro Italia srl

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

/*  This example showcases the CompositeInstrument class. Such class
    is used to build a static replication of a down-and-out barrier
    option, as outlined in Section 10.2 of Mark Joshi's "The Concepts
    and Practice of Mathematical Finance" to which we refer the
    reader.
 */

package org.jquantlib.samples;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.CompositeInstrument;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.AnalyticBarrierEngine;
import org.jquantlib.processes.BlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.DataFormatters;

public class Replication implements Runnable {

    private static final String RULE = "-".repeat(75);
    private static final String DOUBLE_RULE = "=".repeat(75);

    private final Date today = new Date(29, Month.May, 2006);

    // the option to replicate
    private final double barrier = 70.0;
    private final double underlyingValue = 100.0;
    private final SimpleQuote underlying = new SimpleQuote(underlyingValue);

    public static void main(final String[] args) {
        new Replication().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        new Settings().setEvaluationDate(today);

        final double rebate = 0.0;
        final double strike = 100.0;
        final Date maturity = today.add(new Period(1, TimeUnit.Years));

        System.out.println();
        System.out.println();
        heading("Initial market conditions");

        // bootstrap the yield/vol curves
        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<Quote> riskFreeRate = new Handle<Quote>(new SimpleQuote(0.04));
        final Handle<Quote> volatility = new Handle<Quote>(new SimpleQuote(0.20));
        final Handle<YieldTermStructure> flatRate = new Handle<YieldTermStructure>(
                new FlatForward(0, new NullCalendar(), riskFreeRate, dayCounter));
        final Handle<BlackVolTermStructure> flatVol = new Handle<BlackVolTermStructure>(
                new BlackConstantVol(0, new NullCalendar(), volatility, dayCounter));

        // instantiate the option
        final Exercise exercise = new EuropeanExercise(maturity);
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, strike);

        final BlackScholesProcess process = new BlackScholesProcess(new Handle<Quote>(underlying), flatRate, flatVol);
        final PricingEngine europeanEngine = new AnalyticEuropeanEngine(process);

        final BarrierOption referenceOption =
                new BarrierOption(BarrierType.DownOut, barrier, rebate, payoff, exercise);
        referenceOption.setPricingEngine(new AnalyticBarrierEngine(process));
        final double referenceValue = referenceOption.NPV();
        row("Original barrier option", referenceValue, "N/A");

        // Final payoff first (the same for all portfolios):
        // as shown in Joshi, a put struck at K...
        final EuropeanOption put1 = new EuropeanOption(payoff, exercise);
        put1.setPricingEngine(europeanEngine);
        // ...minus a digital put struck at B of notional K-B...
        final EuropeanOption digitalPut =
                new EuropeanOption(new CashOrNothingPayoff(Option.Type.Put, barrier, 1.0), exercise);
        digitalPut.setPricingEngine(europeanEngine);
        // ...minus a put option struck at B.
        final EuropeanOption put2 = new EuropeanOption(new PlainVanillaPayoff(Option.Type.Put, barrier), exercise);
        put2.setPricingEngine(europeanEngine);

        final CompositeInstrument[] portfolios = new CompositeInstrument[3];
        for (int i = 0; i < portfolios.length; i++) {
            portfolios[i] = new CompositeInstrument();
            portfolios[i].add(put1);
            portfolios[i].subtract(digitalPut, strike - barrier);
            portfolios[i].subtract(put2);
        }

        // Now we use puts struck at B to kill the value of the
        // portfolio on a number of points (B,t).  For the first
        // portfolio, we'll use 12 dates at one-month's distance.
        final String[] names = { "Replicating portfolio (12 dates)", "Replicating portfolio (26 dates)",
                "Replicating portfolio (52 dates)" };
        replicate(portfolios[0], 12, 1, TimeUnit.Months, europeanEngine);
        replicationRow(names[0], portfolios[0], referenceValue);

        // For the second portfolio, we'll use 26 dates at two-weeks'
        // distance.
        replicate(portfolios[1], 52, 2, TimeUnit.Weeks, europeanEngine);
        replicationRow(names[1], portfolios[1], referenceValue);

        // For the third portfolio, we'll use 52 dates at one-week's
        // distance.
        replicate(portfolios[2], 52, 1, TimeUnit.Weeks, europeanEngine);
        replicationRow(names[2], portfolios[2], referenceValue);

        // Now we modify the market condition to see whether the
        // replication holds. First, we change the underlying value so
        // that the option is out of the money.
        heading("Modified market conditions: out of the money");
        underlying.setValue(110.0);
        table(referenceOption, names, portfolios);

        // Next, we change the underlying value so that the option is
        // in the money.
        heading("Modified market conditions: in the money");
        underlying.setValue(90.0);
        table(referenceOption, names, portfolios);

        // Finally, a word of warning for those (shame on them) who
        // run the example but do not read the code.
        System.out.println(DOUBLE_RULE);
        System.out.println();
        System.out.println("The replication seems to be less robust when volatility and ");
        System.out.println("risk-free rate are changed. Feel free to experiment with ");
        System.out.println("the example and contribute a patch if you spot any errors.");

        clock.stopClock();
        clock.log();
    }

    /**
     * Subtracts puts struck at the barrier from the portfolio, one for each date from the last to the first, so that the
     * portfolio is worth nothing at the barrier on the date before.
     */
    private void replicate(final CompositeInstrument portfolio, final int last, final int step, final TimeUnit unit,
            final PricingEngine engine) {
        for (int i = last; i >= step; i -= step) {
            // First, we instantiate the option...
            final Exercise innerExercise = new EuropeanExercise(today.add(new Period(i, unit)));
            final EuropeanOption putn =
                    new EuropeanOption(new PlainVanillaPayoff(Option.Type.Put, barrier), innerExercise);
            putn.setPricingEngine(engine);
            // ...second, we evaluate the current portfolio and the
            // latest put at (B,t)...
            new Settings().setEvaluationDate(today.add(new Period(i - step, unit)));
            underlying.setValue(barrier);
            final double portfolioValue = portfolio.NPV();
            final double putValue = putn.NPV();
            // ...finally, we estimate the notional that kills the
            // portfolio value at that point and we subtract from the
            // portfolio a put with such notional.
            portfolio.subtract(putn, portfolioValue / putValue);
        }
        // The portfolio being complete, we return to today's market.
        new Settings().setEvaluationDate(today);
        underlying.setValue(underlyingValue);
    }

    private static void table(final BarrierOption referenceOption, final String[] names,
            final CompositeInstrument[] portfolios) {
        final double referenceValue = referenceOption.NPV();
        row("Original barrier option", referenceValue, "N/A");
        for (int i = 0; i < portfolios.length; i++) {
            replicationRow(names[i], portfolios[i], referenceValue);
        }
    }

    private static void replicationRow(final String name, final CompositeInstrument portfolio,
            final double referenceValue) {
        final double portfolioValue = portfolio.NPV();
        row(name, portfolioValue, DataFormatters.fixed(portfolioValue - referenceValue, 6));
    }

    private static void row(final String name, final double value, final String error) {
        System.out.printf("%-45s%-15s%-15s%n", name, DataFormatters.fixed(value, 6), error);
    }

    private static void heading(final String title) {
        System.out.println(DOUBLE_RULE);
        System.out.println(title);
        System.out.println(DOUBLE_RULE);
        System.out.printf("%-45s%-15s%-15s%n", "Option", "NPV", "Error");
        System.out.println(RULE);
    }
}
