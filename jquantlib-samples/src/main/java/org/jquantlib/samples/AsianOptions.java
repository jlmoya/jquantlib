/*
 Copyright (C) 2025 Kareem Fareed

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

package org.jquantlib.samples;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.AnalyticContinuousGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.AnalyticDiscreteGeometricAveragePriceAsianEngine;
import org.jquantlib.pricingengines.asian.ContinuousArithmeticAsianLevyEngine;
import org.jquantlib.pricingengines.asian.FdBlackScholesAsianEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteArithmeticAPEngine;
import org.jquantlib.pricingengines.asian.MakeMCDiscreteGeometricAPEngine;
import org.jquantlib.pricingengines.asian.TurnbullWakemanAsianEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * This example demonstrates Asian option pricing using various methods available in QuantLib, including:
 * <ul>
 * <li>Discrete vs. Continuous averaging</li>
 * <li>Arithmetic vs. Geometric averaging</li>
 * <li>Multiple pricing engines (Analytic, Monte Carlo, PDE, Approximations)</li>
 * </ul>
 *
 * @see http://quantlib.org/reference/_asian_option_8cpp-example.html
 */
public class AsianOptions implements Runnable {

    private static final int SAMPLES = 10000;
    private static final long SEED = 42;

    public static void main(final String[] args) {
        new AsianOptions().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        // set up dates
        final Calendar calendar = new Target();
        final Date todaysDate = new Date(15, Month.November, 2025);
        final Date settlementDate = new Date(17, Month.November, 2025);
        new Settings().setEvaluationDate(todaysDate);

        // our options
        final Option.Type type = Option.Type.Put;
        final double underlying = 100;
        final double strike = 100;
        final double dividendYield = 0.03;
        final double riskFreeRate = 0.06;
        final double volatility = 0.20;
        final Date maturity = new Date(17, Month.November, 2026);
        final DayCounter dayCounter = new Actual365Fixed();

        System.out.println();
        System.out.println("Asian Option Pricing Example");
        System.out.println("=============================");
        System.out.println();
        System.out.println("Option type = " + type);
        System.out.println("Maturity = " + maturity);
        System.out.println("Underlying price = " + DataFormatters.number(underlying));
        System.out.println("Strike = " + DataFormatters.number(strike));
        System.out.println("Risk-free interest rate = " + DataFormatters.rate(riskFreeRate));
        System.out.println("Dividend yield = " + DataFormatters.rate(dividendYield));
        System.out.println("Volatility = " + DataFormatters.rate(volatility));
        System.out.println();

        // Set up fixing dates for discrete averaging (monthly fixings)
        final List<Date> fixingDates = new ArrayList<Date>();
        for (Date d = settlementDate; d.le(maturity); d = calendar.advance(d, 1, TimeUnit.Months)) {
            fixingDates.add(d);
        }
        System.out.println("Number of fixings: " + fixingDates.size());
        System.out.println();

        // Set up flat yield/dividend/vol curves
        final Handle<Quote> underlyingH = new Handle<Quote>(new SimpleQuote(underlying));
        final Handle<YieldTermStructure> flatTermStructure = new Handle<YieldTermStructure>(
                new FlatForward(settlementDate, riskFreeRate, dayCounter));
        final Handle<YieldTermStructure> flatDividendTS = new Handle<YieldTermStructure>(
                new FlatForward(settlementDate, dividendYield, dayCounter));
        final Handle<BlackVolTermStructure> flatVolTS = new Handle<BlackVolTermStructure>(
                new BlackConstantVol(settlementDate, calendar, volatility, dayCounter));
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type, strike);
        final BlackScholesMertonProcess bsmProcess =
                new BlackScholesMertonProcess(underlyingH, flatDividendTS, flatTermStructure, flatVolTS);
        final Exercise europeanExercise = new EuropeanExercise(maturity);

        // Create Asian options. No fixing is in the past, so the running
        // sum and the running product are both zero.
        final DiscreteAveragingAsianOption discreteArithmeticOption = new DiscreteAveragingAsianOption(
                AverageType.Arithmetic, 0.0, 0, fixingDates, payoff, europeanExercise);
        final DiscreteAveragingAsianOption discreteGeometricOption = new DiscreteAveragingAsianOption(
                AverageType.Geometric, 0.0, 0, fixingDates, payoff, europeanExercise);
        final ContinuousAveragingAsianOption continuousArithmeticOption = new ContinuousAveragingAsianOption(
                AverageType.Arithmetic, settlementDate, payoff, europeanExercise);
        final ContinuousAveragingAsianOption continuousGeometricOption = new ContinuousAveragingAsianOption(
                AverageType.Geometric, payoff, europeanExercise);

        final PricingEngine controlVariateEngine = new MakeMCDiscreteArithmeticAPEngine(bsmProcess)
                .withSamples(SAMPLES)
                .withControlVariate()
                .withSeed(SEED)
                .value();
        // No averaging yet for fresh option
        final Handle<Quote> currentAverage = new Handle<Quote>(new SimpleQuote(0.0));

        heading("DISCRETE AVERAGING - GEOMETRIC AVERAGE");
        final double discreteGeometric = price("Analytic (Discrete Geometric)", discreteGeometricOption,
                new AnalyticDiscreteGeometricAveragePriceAsianEngine(bsmProcess));
        price("Monte Carlo (Discrete Geometric)", discreteGeometricOption,
                new MakeMCDiscreteGeometricAPEngine(bsmProcess).withSamples(SAMPLES).withSeed(SEED).value());

        heading("DISCRETE AVERAGING - ARITHMETIC AVERAGE");
        price("Monte Carlo (Discrete Arithmetic)", discreteArithmeticOption,
                new MakeMCDiscreteArithmeticAPEngine(bsmProcess).withSamples(SAMPLES).withSeed(SEED).value());
        final double controlVariate =
                price("MC with Control Variate", discreteArithmeticOption, controlVariateEngine);
        final double turnbullWakeman = price("Turnbull-Wakeman Approximation", discreteArithmeticOption,
                new TurnbullWakemanAsianEngine(bsmProcess));
        price("Finite Differences (PDE)", discreteArithmeticOption,
                new FdBlackScholesAsianEngine(bsmProcess, 100, 100, 50));

        heading("CONTINUOUS AVERAGING - GEOMETRIC AVERAGE");
        final double continuousGeometric = price("Analytic (Continuous Geometric)", continuousGeometricOption,
                new AnalyticContinuousGeometricAveragePriceAsianEngine(bsmProcess));

        heading("CONTINUOUS AVERAGING - ARITHMETIC AVERAGE");
        final double levy = price("Continuous Arithmetic Levy Engine", continuousArithmeticOption,
                new ContinuousArithmeticAsianLevyEngine(bsmProcess, currentAverage));

        heading("SUMMARY COMPARISON");
        System.out.println();
        System.out.println("Averaging Type          Method                              NPV");
        System.out.println("-".repeat(80));
        summary("Discrete Geometric", "Analytic", discreteGeometric);
        summary("Discrete Arithmetic", "Monte Carlo (Control Variate)", controlVariate);
        summary("Discrete Arithmetic", "Turnbull-Wakeman", turnbullWakeman);
        summary("Continuous Geometric", "Analytic", continuousGeometric);
        summary("Continuous Arithmetic", "Levy Engine", levy);
        System.out.println();

        clock.stopClock();
        clock.log();
    }

    private static void heading(final String title) {
        System.out.println();
        System.out.println(title);
        System.out.println("=".repeat(title.length()));
    }

    private static double price(final String method, final OneAssetOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        final double value = option.NPV();
        System.out.printf("%-40s%-16s%n", method, DataFormatters.fixed(value, 6));
        return value;
    }

    private static void summary(final String averaging, final String method, final double value) {
        System.out.printf("%-24s%-36s%s%n", averaging, method, DataFormatters.fixed(value, 6));
    }
}
