/*
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.samples;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatFloatSwaption;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.MarkovFunctional;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BasketGeneratingEngine.CalibrationBasketType;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dFloatFloatSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;

/**
 * Calibrates the GSR and Markov functional models and prices Bermudan swaptions.
 * See QuantLib v1.44.1, Examples/Gaussian1dModels/Gaussian1dModels.cpp.
 */
public class Gaussian1dModels implements Runnable {

    private static final double FORWARD_6M = 0.025;
    private static final double OIS = 0.02;
    private static final double VOLATILITY = 0.20;
    private static final double STRIKE = 0.04;
    private static final double REVERSION = 0.01;

    public static void main(final String[] args) {
        new Gaussian1dModels().run();
    }

    private static void paragraph(final String... lines) {
        System.out.println();
        for (final String line : lines) {
            System.out.println(line);
        }
    }

    private static void printBasket(final List<BlackCalibrationHelper> basket) {
        System.out.printf(Locale.ROOT, "%n%-20s%-20s%-20s%-14s%-12s%-14s%n",
                "Expiry", "Maturity", "Nominal", "Rate", "Pay/Rec", "Market ivol");
        System.out.println("=".repeat(98));
        for (final BlackCalibrationHelper item : basket) {
            final SwaptionHelper helper = (SwaptionHelper) item;
            final var swap = helper.underlying();
            final var swaption = helper.swaption();
            System.out.printf(Locale.ROOT, "%-20s%-20s%-20.6f%-14.6f%-12s%-14.6f%n",
                    swaption.exercise().date(0), swap.fixedSchedule().endDate(), swap.nominal(), swap.fixedRate(),
                    swaption.type() == VanillaSwap.Type.Payer ? "Payer" : "Receiver",
                    helper.volatility().currentLink().value());
        }
    }

    private static void printModelCalibration(final List<BlackCalibrationHelper> basket, final Array volatility) {
        System.out.printf(Locale.ROOT, "%n%-20s%-14s%-20s%-20s%-14s%-14s%n",
                "Expiry", "Model sigma", "Model price", "market price", "Model ivol", "Market ivol");
        System.out.println("=".repeat(100));
        for (int i = 0; i < basket.size(); ++i) {
            final SwaptionHelper helper = (SwaptionHelper) basket.get(i);
            final double value = helper.modelValue();
            System.out.printf(Locale.ROOT, "%-20s%-14.6f%-20.6f%-20.6f%-14.6f%-14.6f%n",
                    helper.swaption().exercise().date(0), volatility.get(i), value, helper.marketValue(),
                    helper.impliedVolatility(value, 1e-6, 1000, 0.0, 2.0), helper.volatility().currentLink().value());
        }
        if (volatility.size() > basket.size()) {
            System.out.printf(Locale.ROOT, "%20s%.6f%n", "", volatility.last());
        }
    }

    private static double[] constant(final int size, final double value) {
        final double[] values = new double[size];
        Arrays.fill(values, value);
        return values;
    }

    @Override
    public void run() {
        paragraph("Gaussian1dModel Examples");
        paragraph("This is some example code showing how to use the GSR ",
                "(Gaussian short rate) and Markov Functional model.");

        final Date refDate = new Date(30, Month.April, 2014);
        new Settings().setEvaluationDate(refDate.clone());
        paragraph("The evaluation date for this example is set to " + refDate);
        paragraph("We assume a multicurve setup, for simplicity with flat yield ",
                "term structures. The discounting curve is an Eonia curve at",
                "a level of " + OIS + " and the forwarding curve is an Euribor 6m curve",
                "at a level of " + FORWARD_6M);
        paragraph("For the volatility we assume a flat swaption volatility at " + VOLATILITY);
        paragraph("We consider a standard 10y bermudan payer swaption ",
                "with yearly exercises at a strike of " + STRIKE);
        paragraph("The model is a one factor Hull White model with piecewise ",
                "volatility adapted to our exercise dates.");
        paragraph("The reversion is just kept constant at a level of " + REVERSION);
        paragraph("The model's curve is set to the 6m forward curve. Note that ",
                "the model adapts automatically to other curves where appropriate ",
                "(e.g. if an index requires a different forwarding curve) or ",
                "where explicitly specified (e.g. in a swaption pricing engine).");

        final Example example = new Example(refDate);
        example.standardSwaption();
        example.amortizingSwaption();
        example.callableBond();
        example.cmsSwaption();
        paragraph("That was it. Thank you for running this demo. Bye.");
    }

    /** The instruments share the curves, schedules and successive recalibrations of the same GSR model. */
    private static final class Example {
        private final Target calendar = new Target();
        private final Thirty360 fixedDayCount = new Thirty360(Thirty360.Convention.BondBasis);
        private final Handle<YieldTermStructure> forwardCurve = new Handle<>(
                new FlatForward(0, calendar, new Handle<>(new SimpleQuote(FORWARD_6M)), new Actual365Fixed()));
        private final Handle<YieldTermStructure> oisCurve = new Handle<>(
                new FlatForward(0, calendar, new Handle<>(new SimpleQuote(OIS)), new Actual365Fixed()));
        private final Euribor6M euribor6m = new Euribor6M(forwardCurve);
        private final Handle<SwaptionVolatilityStructure> swaptionVol = new Handle<>(new ConstantSwaptionVolatility(
                0, calendar, BusinessDayConvention.ModifiedFollowing, new Handle<>(new SimpleQuote(VOLATILITY)),
                new Actual365Fixed()));
        private final EuriborSwapIsdaFixA swapBase = new EuriborSwapIsdaFixA(
                new Period(10, TimeUnit.Years), forwardCurve, oisCurve);
        private final Schedule fixedSchedule;
        private final Schedule floatingSchedule;
        private final List<Date> exerciseDates = new ArrayList<>();
        private final BermudanExercise exercise;
        private final Gsr gsr;
        private final Gaussian1dSwaptionEngine swaptionEngine;
        private final Gaussian1dNonstandardSwaptionEngine nonstandardEngine;
        private final LevenbergMarquardt method = new LevenbergMarquardt();
        private final EndCriteria endCriteria = new EndCriteria(1000, 10, 1e-8, 1e-8, 1e-8);

        Example(final Date refDate) {
            final Date start = calendar.advance(refDate, 2, TimeUnit.Days);
            final Date maturity = calendar.advance(start, 10, TimeUnit.Years);
            final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
            fixedSchedule = new Schedule(start, maturity, new Period(1, TimeUnit.Years), calendar,
                    convention, convention, DateGeneration.Rule.Forward, false);
            floatingSchedule = new Schedule(start, maturity, new Period(6, TimeUnit.Months), calendar,
                    convention, convention, DateGeneration.Rule.Forward, false);

            for (int i = 1; i < 10; ++i) {
                exerciseDates.add(calendar.advance(fixedSchedule.date(i), -2, TimeUnit.Days));
            }
            exercise = new BermudanExercise(exerciseDates.toArray(Date[]::new), false);
            final List<Date> stepDates = exerciseDates.subList(0, exerciseDates.size() - 1);
            gsr = new Gsr(forwardCurve, stepDates, constant(stepDates.size() + 1, 0.01), REVERSION);
            swaptionEngine = new Gaussian1dSwaptionEngine(gsr, 64, 7.0, true, false, oisCurve);
            nonstandardEngine = new Gaussian1dNonstandardSwaptionEngine(
                    gsr, 64, 7.0, true, false, new Handle<>(), oisCurve);
        }

        private void calibrateGsr(final List<BlackCalibrationHelper> basket) {
            for (final BlackCalibrationHelper helper : basket) {
                helper.setPricingEngine(swaptionEngine);
            }
            gsr.calibrateVolatilitiesIterative(basket, method, endCriteria);
        }

        private List<BlackCalibrationHelper> matchingBasket(final NonstandardSwaption swaption) {
            return swaption.calibrationBasket(swapBase, swaptionVol.currentLink(),
                    CalibrationBasketType.MaturityStrikeByDeltaGamma);
        }

        private void standardSwaption() {
            final NonstandardSwap underlying = new NonstandardSwap(new VanillaSwap(VanillaSwap.Type.Payer, 1.0,
                    fixedSchedule, STRIKE, fixedDayCount, floatingSchedule, euribor6m, 0.0, new Actual360()));
            final NonstandardSwaption swaption = new NonstandardSwaption(underlying, exercise);
            swaption.setPricingEngine(nonstandardEngine);

            paragraph("The engine can generate a calibration basket in two modes.",
                    "The first one is called Naive and generates ATM swaptions adapted to",
                    "the exercise dates of the swaption and its maturity date");
            paragraph("The resulting basket looks as follows:");
            final List<BlackCalibrationHelper> atm = swaption.calibrationBasket(
                    swapBase, swaptionVol.currentLink(), CalibrationBasketType.Naive);
            printBasket(atm);

            paragraph("Let's calibrate our model to this basket. We use a specialized",
                    "calibration method calibrating the sigma function one by one to",
                    "the calibrating vanilla swaptions. The result of this is as follows:");
            calibrateGsr(atm);
            printModelCalibration(atm, gsr.volatility());
            paragraph("Finally we price our bermudan swaption in the calibrated model:");
            System.out.printf(Locale.ROOT, "%nBermudan swaption NPV (ATM calibrated GSR) = %.6f%n", swaption.NPV());

            paragraph("There is another mode to generate a calibration basket called",
                    "MaturityStrikeByDeltaGamma. This means that the maturity,",
                    "the strike and the nominal of the calibrating swaptions are",
                    "obtained matching the NPV, first derivative and second derivative",
                    "of the swap you will exercise into at at each bermudan call date.",
                    "The derivatives are taken with respect to the model's state variable.",
                    "Let's try this in our case.");
            final List<BlackCalibrationHelper> matched = matchingBasket(swaption);
            printBasket(matched);
            paragraph("The calibrated nominal is close to the exotics nominal.",
                    "The expiries and maturity dates of the vanillas are the same",
                    "as in the case above. The difference is the strike which",
                    "is now equal to the exotics strike.");
            paragraph("Let's see how this affects the exotics npv. The ", "recalibrated model is:");
            calibrateGsr(matched);
            printModelCalibration(matched, gsr.volatility());
            paragraph("And the bermudan's price becomes:");
            System.out.printf(Locale.ROOT, "%nBermudan swaption NPV (deal strike calibrated GSR) = %.6f%n",
                    swaption.NPV());
        }

        private void amortizingSwaption() {
            paragraph("We can do more complicated things, let's e.g. modify the",
                    "nominal schedule to be linear amortizing and see what",
                    "the effect on the generated calibration basket is:");
            final int years = fixedSchedule.size() - 1;
            final double[] fixedNominal = new double[years];
            final double[] floatingNominal = new double[years * 2];
            for (int i = 0; i < years; ++i) {
                fixedNominal[i] = 1.0 - (double) i / years;
                floatingNominal[2 * i] = floatingNominal[2 * i + 1] = fixedNominal[i];
            }
            final NonstandardSwap underlying = new NonstandardSwap(VanillaSwap.Type.Payer, fixedNominal,
                    floatingNominal, fixedSchedule, constant(years, STRIKE), fixedDayCount, floatingSchedule,
                    euribor6m, 1.0, 0.0, new Actual360());
            final NonstandardSwaption swaption = new NonstandardSwaption(underlying, exercise);
            swaption.setPricingEngine(nonstandardEngine);
            printBasket(matchingBasket(swaption));
            paragraph("The notional is weighted over the underlying exercised ",
                    "into and the maturity is adjusted downwards. The rate",
                    "on the other hand is not affected.");
        }

        private void callableBond() {
            paragraph("You can also price exotic bond's features. If you have e.g. a",
                    "bermudan callable fixed bond you can set up the call right ",
                    "as a swaption to enter into a one leg swap with notional",
                    "reimbursement at maturity.",
                    "The exercise should then be written as a rebated exercise",
                    "paying the notional in case of exercise.");
            paragraph("The calibration basket looks like this:");

            // Zero the floating leg and repay principal at maturity.
            final int years = fixedSchedule.size() - 1;
            final NonstandardSwap underlying = new NonstandardSwap(VanillaSwap.Type.Receiver, constant(years, 1.0),
                    new double[2 * years], fixedSchedule, constant(years, STRIKE), fixedDayCount, floatingSchedule,
                    euribor6m, 1.0, 0.0, new Actual360(), false, true);
            final RebatedExercise call = new RebatedExercise(exercise, -1.0, 2, calendar, BusinessDayConvention.Following);
            final NonstandardSwaption swaption = new NonstandardSwaption(underlying, call);
            final RelinkableHandle<Quote> oas = new RelinkableHandle<>(new SimpleQuote(0.0));
            // Omitting the discount curve makes the engine use the model's 6m curve.
            swaption.setPricingEngine(new Gaussian1dNonstandardSwaptionEngine(gsr, 64, 7.0, true, false, oas));
            final List<BlackCalibrationHelper> basket = matchingBasket(swaption);
            printBasket(basket);
            paragraph("Note that nominals are not exactly 1.0 here. This is",
                    "because we do our bond discounting on 6m level while",
                    "the swaptions are still discounted on OIS level.",
                    "(You can try this by changing the OIS level to the ",
                    "6m level, which will produce nominals near 1.0).",
                    "The npv of the call right is (after recalibrating the model)");
            calibrateGsr(basket);
            System.out.printf(Locale.ROOT, "%nBond's bermudan call right npv = %.6f%n", swaption.NPV());

            paragraph("Up to now, no credit spread is included in the pricing.",
                    "We can do so by specifying an oas in the pricing engine.",
                    "Let's set the spread level to 100bp and regenerate",
                    "the calibration basket.");
            oas.linkTo(new SimpleQuote(0.01));
            final List<BlackCalibrationHelper> adjusted = matchingBasket(swaption);
            printBasket(adjusted);
            paragraph("The adjusted basket takes the credit spread into account.",
                    "This is consistent to a hedge where you would have a",
                    "margin on the float leg around 100bp,too.");
            paragraph("The npv becomes:");
            calibrateGsr(adjusted);
            System.out.printf(Locale.ROOT, "%nBond's bermudan call right npv (oas = 100bp) = %.6f%n", swaption.NPV());
        }

        private void cmsSwaption() {
            paragraph("The next instrument we look at is a CMS 10Y vs Euribor ",
                    "6M swaption. The maturity is again 10 years and the option",
                    "is exercisable on a yearly basis");
            final FloatFloatSwap underlying = new FloatFloatSwap(VanillaSwap.Type.Payer, 1.0, 1.0,
                    fixedSchedule, swapBase, fixedDayCount, floatingSchedule, euribor6m, new Actual360(),
                    false, false, 1.0, 0.0, Constants.NULL_REAL, Constants.NULL_REAL, 1.0, 0.0010);
            final FloatFloatSwaption swaption = new FloatFloatSwaption(underlying, exercise);
            swaption.setPricingEngine(new Gaussian1dFloatFloatSwaptionEngine(
                    gsr, 64, 7.0, true, false, new Handle<>(), oisCurve, true));

            paragraph("Since the underlying is quite exotic already, we start with",
                    "pricing this using the LinearTsrPricer for CMS coupon estimation");
            CashFlows.setCouponPricer(underlying.leg(0),
                    new LinearTsrPricer(swaptionVol, new Handle<>(new SimpleQuote(REVERSION))));
            CashFlows.setCouponPricer(underlying.leg(1), new BlackIborCouponPricer());
            underlying.setPricingEngine(new DiscountingSwapEngine(oisCurve));
            System.out.printf(Locale.ROOT, "Underlying CMS Swap NPV = %.6f%n", underlying.NPV());
            System.out.printf(Locale.ROOT, "       CMS     Leg  NPV = %.6f%n", underlying.legNPV(0));
            System.out.printf(Locale.ROOT, "       Euribor Leg  NPV = %.6f%n", underlying.legNPV(1));

            paragraph("We generate a naive calibration basket and calibrate ", "the GSR model to it:");
            final List<BlackCalibrationHelper> basket = swaption.calibrationBasket(
                    swapBase, swaptionVol.currentLink(), CalibrationBasketType.Naive);
            calibrateGsr(basket);
            printBasket(basket);
            printModelCalibration(basket, gsr.volatility());
            paragraph("The npv of the bermudan swaption is");
            System.out.printf(Locale.ROOT, "%nFloat swaption NPV (GSR) = %.6f%n", swaption.NPV());
            paragraph("In this case it is also interesting to look at the ", "underlying swap npv in the GSR model.");
            System.out.printf(Locale.ROOT, "%nFloat swap NPV (GSR) = %.6f%n", swaption.result("underlyingValue"));
            paragraph("Not surprisingly, the underlying is priced differently",
                    "compared to the LinearTsrPricer, since a different",
                    "smile is implied by the GSR model.");
            markovFunctional(swaption, basket);
        }

        private void markovFunctional(final FloatFloatSwaption swaption, final List<BlackCalibrationHelper> basket) {
            paragraph("This is exactly where the Markov functional model",
                    "comes into play, because it can calibrate to any",
                    "given underlying smile (as long as it is arbitrage",
                    "free). We try this now. Of course the usual use case",
                    "is not to calibrate to a flat smile as in our simple",
                    "example, still it should be possible, of course...");

            final List<Period> tenors = Collections.nCopies(exerciseDates.size(), new Period(10, TimeUnit.Years));
            final MarkovFunctional markov = new MarkovFunctional(forwardCurve, REVERSION, exerciseDates,
                    constant(exerciseDates.size() + 1, 0.01), swaptionVol, exerciseDates, tenors, swapBase,
                    new MarkovFunctional.ModelSettings().withYGridPoints(16));
            final Gaussian1dSwaptionEngine markovEngine = new Gaussian1dSwaptionEngine(
                    markov, 8, 5.0, true, false, oisCurve);
            swaption.setPricingEngine(new Gaussian1dFloatFloatSwaptionEngine(
                    markov, 16, 7.0, true, false, new Handle<>(), oisCurve, true));

            final double npv = swaption.NPV();
            paragraph("The option npv is the markov model is:");
            System.out.printf(Locale.ROOT, "%nFloat swaption NPV (Markov) = %.6f%n", npv);
            paragraph("This is not too far from the GSR price.");
            paragraph("More interesting is the question how well the Markov",
                    "model did its job to match our input smile. For this",
                    "we look at the underlying npv under the Markov model");
            System.out.printf(Locale.ROOT, "%nFloat swap NPV (Markov) = %.6f%n", swaption.result("underlyingValue"));
            paragraph("This is closer to our terminal swap rate model price.",
                    "A perfect match is not expected anyway, because the",
                    "dynamics of the underlying rate in the linear",
                    "model is different from the Markov model, of",
                    "course.");
            paragraph("The Markov model can not only calibrate to the",
                    "underlying smile, but has at the same time a",
                    "sigma function (similar to the GSR model) which",
                    "can be used to calibrate to a second instrument",
                    "set. We do this here to calibrate to our coterminal",
                    "ATM swaptions from above.");
            paragraph("This is a computationally demanding task, so",
                    "depending on your machine, this may take a",
                    "while now...");
            for (final BlackCalibrationHelper helper : basket) {
                helper.setPricingEngine(markovEngine);
            }
            markov.calibrate(basket, method, endCriteria);
            printModelCalibration(basket, markov.volatility());
            paragraph("Now let's have a look again at the underlying pricing.",
                    "It shouldn't have changed much, because the underlying",
                    "smile is still matched.");
            System.out.printf(Locale.ROOT, "%nFloat swap NPV (Markov) = %.6f%n", swaption.result("underlyingValue"));
            paragraph("This is close to the previous value as expected.");
            paragraph("As a final remark we note that the calibration to",
                    "coterminal swaptions is not particularly reasonable",
                    "here, because the european call rights are not",
                    "well represented by these swaptions.",
                    "Secondly, our CMS swaption is sensitive to the",
                    "correlation between the 10y swap rate and the",
                    "Euribor 6M rate. Since the Markov model is one factor",
                    "it will most probably underestimate the market value",
                    "by construction.");
        }
    }
}
