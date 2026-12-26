/*
 Copyright (C) 2007 Richard Gomes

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
 Copyright (C) 2005, 2006, 2007 StatPro Italia srl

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


import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.methods.lattices.AdditiveEQPBinomialTree;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.methods.lattices.JarrowRudd;
import org.jquantlib.methods.lattices.Joshi4;
import org.jquantlib.methods.lattices.LeisenReimer;
import org.jquantlib.methods.lattices.Tian;
import org.jquantlib.methods.lattices.Trigeorgis;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticBlackVasicekEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.BaroneAdesiWhaleyApproximationEngine;
import org.jquantlib.pricingengines.vanilla.BatesEngine;
import org.jquantlib.pricingengines.vanilla.BinomialVanillaEngine;
import org.jquantlib.pricingengines.vanilla.BjerksundStenslandApproximationEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.IntegralEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCAmericanEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCEuropeanEngine;
import org.jquantlib.pricingengines.vanilla.QdFpAmericanEngine;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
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
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * Calculates equity option values with a number of methods
 *
 * @see http://quantlib.org/reference/_equity_option_8cpp-example.html
 *
 * @author Richard Gomes
 */
public class EquityOptions implements Runnable {

    private static final String NOT_AVAILABLE = "N/A";

    private VanillaOption europeanOption;
    private VanillaOption bermudanOption;
    private VanillaOption americanOption;

    public static void main(final String[] args) {
        new EquityOptions().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        // set up dates
        final Calendar calendar = new Target();
        final Date todaysDate = new Date(15, Month.May, 1998);
        final Date settlementDate = new Date(17, Month.May, 1998);
        new Settings().setEvaluationDate(todaysDate);

        // our options
        final Option.Type type = Option.Type.Put;
        final double underlying = 36;
        final double strike = 40;
        final double dividendYield = 0.00;
        /*@Rate*/final double riskFreeRate = 0.06;
        final double volatility = 0.20;
        final Date maturity = new Date(17, Month.May, 1999);
        final DayCounter dayCounter = new Actual365Fixed();

        System.out.println();
        System.out.println("Option type = " + type);
        System.out.println("Maturity = " + maturity);
        System.out.println("Underlying price = " + DataFormatters.number(underlying));
        System.out.println("Strike = " + DataFormatters.number(strike));
        System.out.println("Risk-free interest rate = " + DataFormatters.rate(riskFreeRate));
        System.out.println("Dividend yield = " + DataFormatters.rate(dividendYield));
        System.out.println("Volatility = " + DataFormatters.rate(volatility));
        System.out.println();
        System.out.println();

        // write column headings
        row("Method", "European", "Bermudan", "American");

        final Date[] exerciseDates = new Date[4];
        for (int i = 1; i <= exerciseDates.length; i++) {
            exerciseDates[i - 1] = settlementDate.add(new Period(3 * i, TimeUnit.Months));
        }

        // bootstrap the yield/dividend/vol curves
        final Handle<Quote> underlyingH = new Handle<Quote>(new SimpleQuote(underlying));
        final Handle<YieldTermStructure> flatTermStructure = new Handle<YieldTermStructure>(
                new FlatForward(settlementDate, riskFreeRate, dayCounter));
        final Handle<YieldTermStructure> flatDividendTS = new Handle<YieldTermStructure>(
                new FlatForward(settlementDate, dividendYield, dayCounter));
        final Handle<BlackVolTermStructure> flatVolTS = new Handle<BlackVolTermStructure>(
                new BlackConstantVol(settlementDate, calendar, volatility, dayCounter));
        final Payoff payoff = new PlainVanillaPayoff(type, strike);
        final BlackScholesMertonProcess bsmProcess =
                new BlackScholesMertonProcess(underlyingH, flatDividendTS, flatTermStructure, flatVolTS);

        // options
        europeanOption = new VanillaOption(payoff, new EuropeanExercise(maturity));
        bermudanOption = new VanillaOption(payoff, new BermudanExercise(exerciseDates));
        americanOption = new VanillaOption(payoff, new AmericanExercise(settlementDate, maturity));

        // Analytic formulas:

        // Black-Scholes for European
        european("Black-Scholes", new AnalyticEuropeanEngine(bsmProcess));

        // Vasicek rates model for European
        final double a = 0.3;
        final double b = 0.3;
        final double sigmaR = 0.15;
        final double riskPremium = 0.0;
        final double correlation = 0.5;
        final Vasicek vasicekProcess = new Vasicek(riskFreeRate, a, b, sigmaR, riskPremium);
        european("Black Vasicek Model", new AnalyticBlackVasicekEngine(bsmProcess, vasicekProcess, correlation));

        // semi-analytic Heston for European
        final double variance = volatility * volatility;
        final HestonProcess hestonProcess = new HestonProcess(flatTermStructure, flatDividendTS, underlyingH,
                variance, 1.0, variance, 0.001, 0.0);
        european("Heston semi-analytic", new AnalyticHestonEngine(new HestonModel(hestonProcess)));

        // semi-analytic Bates for European
        final BatesProcess batesProcess = new BatesProcess(flatTermStructure, flatDividendTS, underlyingH,
                variance, 1.0, variance, 0.001, 0.0, 1e-14, 1e-14, 1e-14);
        european("Bates semi-analytic", new BatesEngine(new BatesModel(batesProcess)));

        // Barone-Adesi and Whaley approximation for American
        american("Barone-Adesi/Whaley", new BaroneAdesiWhaleyApproximationEngine(bsmProcess));

        // Bjerksund and Stensland approximation for American
        american("Bjerksund/Stensland", new BjerksundStenslandApproximationEngine(bsmProcess));

        // QD+ fixed-point engine for American
        american("QD+ fixed-point (fast)",
                new QdFpAmericanEngine(bsmProcess, QdFpAmericanEngine.fastScheme()));
        american("QD+ fixed-point (accurate)",
                new QdFpAmericanEngine(bsmProcess, QdFpAmericanEngine.accurateScheme()));
        american("QD+ fixed-point (high precision)",
                new QdFpAmericanEngine(bsmProcess, QdFpAmericanEngine.highPrecisionScheme()));

        // Integral
        european("Integral", new IntegralEngine(bsmProcess));

        // Finite differences
        int timeSteps = 801;
        all("Finite differences", new FdBlackScholesVanillaEngine(bsmProcess, timeSteps, timeSteps - 1));

        // Binomial methods
        all("Binomial Jarrow-Rudd",
                new BinomialVanillaEngine<JarrowRudd>(JarrowRudd.class, bsmProcess, timeSteps));
        all("Binomial Cox-Ross-Rubinstein",
                new BinomialVanillaEngine<CoxRossRubinstein>(CoxRossRubinstein.class, bsmProcess, timeSteps));
        all("Additive equiprobabilities", new BinomialVanillaEngine<AdditiveEQPBinomialTree>(
                AdditiveEQPBinomialTree.class, bsmProcess, timeSteps));
        all("Binomial Trigeorgis",
                new BinomialVanillaEngine<Trigeorgis>(Trigeorgis.class, bsmProcess, timeSteps));
        all("Binomial Tian", new BinomialVanillaEngine<Tian>(Tian.class, bsmProcess, timeSteps));
        all("Binomial Leisen-Reimer",
                new BinomialVanillaEngine<LeisenReimer>(LeisenReimer.class, bsmProcess, timeSteps));
        all("Binomial Joshi", new BinomialVanillaEngine<Joshi4>(Joshi4.class, bsmProcess, timeSteps));

        // Monte Carlo Method: MC (crude)
        timeSteps = 1;
        final long mcSeed = 42;
        european("MC (crude)", new MakeMCEuropeanEngine(bsmProcess)
                .withSteps(timeSteps)
                .withAbsoluteTolerance(0.02)
                .withSeed(mcSeed)
                .value());

        // Monte Carlo Method: QMC (Sobol)
        final int nSamples = 32768; // 2^15
        european("QMC (Sobol)", new MakeMCEuropeanEngine(bsmProcess)
                .withLowDiscrepancy()
                .withSteps(timeSteps)
                .withSamples(nSamples)
                .value());

        // Monte Carlo Method: MC (Longstaff Schwartz)
        american("MC (Longstaff Schwartz)", new MakeMCAmericanEngine(bsmProcess)
                .withSteps(100)
                .withAntitheticVariate()
                .withCalibrationSamples(4096)
                .withAbsoluteTolerance(0.02)
                .withSeed(mcSeed)
                .value());

        clock.stopClock();
        clock.log();
    }

    private void european(final String method, final PricingEngine engine) {
        row(method, value(europeanOption, engine), NOT_AVAILABLE, NOT_AVAILABLE);
    }

    private void american(final String method, final PricingEngine engine) {
        row(method, NOT_AVAILABLE, NOT_AVAILABLE, value(americanOption, engine));
    }

    private void all(final String method, final PricingEngine engine) {
        row(method, value(europeanOption, engine), value(bermudanOption, engine), value(americanOption, engine));
    }

    private static String value(final VanillaOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        return DataFormatters.fixed(option.NPV(), 6);
    }

    private static void row(final String method, final String european, final String bermudan,
            final String american) {
        System.out.printf("%-35s%-14s%-14s%-14s%n", method, european, bermudan, american);
    }
}
