/*
 Copyright (C) 2008 Daniel Kong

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

package org.jquantlib.samples;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.BlackKarasinski;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.FdG2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdHullWhiteSwaptionEngine;
import org.jquantlib.pricingengines.swaption.G2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * This example prices a few bermudan swaptions using different short-rate models calibrated to market swaptions.
 *
 * @see http://quantlib.org/reference/_bermudan_swaption_8cpp-example.html
 *
 * @author Daniel Kong
 */
public class BermudanSwaption implements Runnable {

    // Number of swaptions to be calibrated to...
    private static final int NUM_ROWS = 5;
    private static final int NUM_COLS = 5;

    private static final int[] SWAP_LENGTHS = { 1, 2, 3, 4, 5 };
    private static final double[] SWAPTION_VOLS = {
            0.1490, 0.1340, 0.1228, 0.1189, 0.1148,
            0.1290, 0.1201, 0.1146, 0.1108, 0.1040,
            0.1149, 0.1112, 0.1070, 0.1010, 0.0957,
            0.1047, 0.1021, 0.0980, 0.0951, 0.1270,
            0.1000, 0.0950, 0.0900, 0.1230, 0.1160 };

    private final List<BlackCalibrationHelper> swaptions = new ArrayList<BlackCalibrationHelper>();
    private final int otmTreeSteps;

    public BermudanSwaption() {
        this(300);
    }

    /**
     * @param otmTreeSteps steps of the G2 tree for the out-of-the-money swaption. The 300 of the default take much more
     *            time than all other results together.
     */
    public BermudanSwaption(final int otmTreeSteps) {
        this.otmTreeSteps = otmTreeSteps;
    }

    public static void main(final String[] args) {
        new BermudanSwaption().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        final Date todaysDate = new Date(15, Month.February, 2002);
        final Calendar calendar = new Target();
        final Date settlementDate = new Date(19, Month.February, 2002);
        new Settings().setEvaluationDate(todaysDate);

        // flat yield term structure impling 1x5 swap at 5%
        final Handle<Quote> flatRate = new Handle<Quote>(new SimpleQuote(0.04875825));
        final Handle<YieldTermStructure> rhTermStructure = new Handle<YieldTermStructure>(
                new FlatForward(settlementDate, flatRate, new Actual365Fixed()));

        // Define the ATM/OTM/ITM swaps
        final BusinessDayConvention fixedLegConvention = BusinessDayConvention.Unadjusted;
        final BusinessDayConvention floatingLegConvention = BusinessDayConvention.ModifiedFollowing;
        final IborIndex indexSixMonths = new Euribor6M(rhTermStructure);

        final Date startDate =
                calendar.advance(settlementDate, new Period(1, TimeUnit.Years), floatingLegConvention);
        final Date maturity = calendar.advance(startDate, new Period(5, TimeUnit.Years), floatingLegConvention);
        final Schedule fixedSchedule = new Schedule(startDate, maturity, new Period(Frequency.Annual), calendar,
                fixedLegConvention, fixedLegConvention, DateGeneration.Rule.Forward, false);
        final Schedule floatSchedule = new Schedule(startDate, maturity, new Period(Frequency.Semiannual), calendar,
                floatingLegConvention, floatingLegConvention, DateGeneration.Rule.Forward, false);

        final double dummyFixedRate = 0.03;
        final VanillaSwap swap = payerSwap(fixedSchedule, dummyFixedRate, floatSchedule, indexSixMonths);
        swap.setPricingEngine(new DiscountingSwapEngine(rhTermStructure));
        final double fixedATMRate = swap.fairRate();
        final double fixedOTMRate = fixedATMRate * 1.2;
        final double fixedITMRate = fixedATMRate * 0.8;

        final VanillaSwap atmSwap = payerSwap(fixedSchedule, fixedATMRate, floatSchedule, indexSixMonths);
        final VanillaSwap otmSwap = payerSwap(fixedSchedule, fixedOTMRate, floatSchedule, indexSixMonths);
        final VanillaSwap itmSwap = payerSwap(fixedSchedule, fixedITMRate, floatSchedule, indexSixMonths);

        // List of times that have to be included in the timegrid
        final List<Double> times = new ArrayList<Double>();

        // defining the swaptions to be used in model calibration
        for (int i = 0; i < NUM_ROWS; i++) {
            final int j = NUM_COLS - i - 1; // 1x5, 2x4, 3x3, 4x2, 5x1
            final Handle<Quote> vol = new Handle<Quote>(new SimpleQuote(SWAPTION_VOLS[i * NUM_COLS + j]));
            final BlackCalibrationHelper helper = new SwaptionHelper(new Period(i + 1, TimeUnit.Years),
                    new Period(SWAP_LENGTHS[j], TimeUnit.Years), vol, indexSixMonths, indexSixMonths.tenor(),
                    indexSixMonths.dayCounter(), indexSixMonths.dayCounter(), rhTermStructure);
            helper.addTimesTo(times);
            swaptions.add(helper);
        }

        // Building time-grid
        final TimeGrid grid = new TimeGrid(times, 30);

        // defining the models
        final G2 modelG2 = new G2(rhTermStructure);
        final HullWhite modelHW = new HullWhite(rhTermStructure);
        final HullWhite modelHW2 = new HullWhite(rhTermStructure);
        final BlackKarasinski modelBK = new BlackKarasinski(rhTermStructure);

        // model calibrations

        System.out.println();
        System.out.println("G2 (analytic formulae) calibration");
        calibrateModel(modelG2, new G2SwaptionEngine(modelG2, 6.0, 16));
        System.out.println("calibrated to:");
        System.out.println("a     = " + parameter(modelG2, 0) + ", sigma = " + parameter(modelG2, 1));
        System.out.println("b     = " + parameter(modelG2, 2) + ", eta   = " + parameter(modelG2, 3));
        System.out.println("rho   = " + parameter(modelG2, 4));
        System.out.println();

        System.out.println("Hull-White (analytic formulae) calibration");
        calibrateModel(modelHW, new JamshidianSwaptionEngine(modelHW));
        printOneFactor(modelHW);

        System.out.println("Hull-White (numerical) calibration");
        calibrateModel(modelHW2, new TreeSwaptionEngine(modelHW2, grid));
        printOneFactor(modelHW2);

        System.out.println("Black-Karasinski (numerical) calibration");
        calibrateModel(modelBK, new TreeSwaptionEngine(modelBK, grid));
        printOneFactor(modelBK);

        final List<Date> bermudanDates = new ArrayList<Date>();
        for (final CashFlow cashFlow : swap.fixedLeg()) {
            bermudanDates.add(((Coupon) cashFlow).accrualStartDate());
        }
        final Exercise bermudanExercise = new BermudanExercise(bermudanDates.toArray(new Date[0]));

        // ATM Bermudan swaption pricing
        System.out.println("Payer bermudan swaption struck at " + percent(fixedATMRate) + " (ATM)");
        final Swaption atm = new Swaption(atmSwap, bermudanExercise);
        price("G2 (tree):      ", atm, new TreeSwaptionEngine(modelG2, 50));
        price("G2 (fdm) :      ", atm, new FdG2SwaptionEngine(modelG2));
        price("HW (tree):      ", atm, new TreeSwaptionEngine(modelHW, 50));
        price("HW (fdm) :      ", atm, new FdHullWhiteSwaptionEngine(modelHW));
        price("HW (num, tree): ", atm, new TreeSwaptionEngine(modelHW2, 50));
        price("HW (num, fdm) : ", atm, new FdHullWhiteSwaptionEngine(modelHW2));
        price("BK:             ", atm, new TreeSwaptionEngine(modelBK, 50));

        // OTM Bermudan swaption pricing
        System.out.println("Payer bermudan swaption struck at " + percent(fixedOTMRate) + " (OTM)");
        final Swaption otm = new Swaption(otmSwap, bermudanExercise);
        price("G2 (tree):       ", otm, new TreeSwaptionEngine(modelG2, otmTreeSteps));
        price("G2 (fdm) :       ", otm, new FdG2SwaptionEngine(modelG2));
        price("HW (tree):       ", otm, new TreeSwaptionEngine(modelHW, 50));
        price("HW (fdm) :       ", otm, new FdHullWhiteSwaptionEngine(modelHW));
        price("HW (num, tree):  ", otm, new TreeSwaptionEngine(modelHW2, 50));
        price("HW (num, fdm):   ", otm, new FdHullWhiteSwaptionEngine(modelHW2));
        price("BK:              ", otm, new TreeSwaptionEngine(modelBK, 50));

        // ITM Bermudan swaption pricing
        System.out.println("Payer bermudan swaption struck at " + percent(fixedITMRate) + " (ITM)");
        final Swaption itm = new Swaption(itmSwap, bermudanExercise);
        price("G2 (tree):       ", itm, new TreeSwaptionEngine(modelG2, 50));
        price("G2 (fdm) :       ", itm, new FdG2SwaptionEngine(modelG2));
        price("HW (tree):       ", itm, new TreeSwaptionEngine(modelHW, 50));
        price("HW (fdm) :       ", itm, new FdHullWhiteSwaptionEngine(modelHW));
        price("HW (num, tree):  ", itm, new TreeSwaptionEngine(modelHW2, 50));
        price("HW (num, fdm) :  ", itm, new FdHullWhiteSwaptionEngine(modelHW2));
        price("BK:              ", itm, new TreeSwaptionEngine(modelBK, 50));

        clock.stopClock();
        clock.log();
    }

    private static VanillaSwap payerSwap(final Schedule fixedSchedule, final double fixedRate,
            final Schedule floatSchedule, final IborIndex index) {
        final DayCounter fixedLegDayCounter = new Thirty360(Thirty360.Convention.European);
        return new VanillaSwap(VanillaSwap.Type.Payer, 1000.0, fixedSchedule, fixedRate, fixedLegDayCounter,
                floatSchedule, index, 0.0, index.dayCounter());
    }

    private void calibrateModel(final ShortRateModel model, final PricingEngine engine) {
        for (final BlackCalibrationHelper swaption : swaptions) {
            swaption.setPricingEngine(engine);
        }
        model.calibrate(swaptions, new LevenbergMarquardt(), new EndCriteria(400, 100, 1.0e-8, 1.0e-8, 1.0e-8));

        // Output the implied Black volatilities
        for (int i = 0; i < NUM_ROWS; i++) {
            final int j = NUM_COLS - i - 1; // 1x5, 2x4, 3x3, 4x2, 5x1
            final double market = SWAPTION_VOLS[i * NUM_COLS + j];
            final double npv = swaptions.get(i).modelValue();
            final double implied = swaptions.get(i).impliedVolatility(npv, 1e-4, 1000, 0.05, 0.50);
            final double difference = implied - market;
            System.out.println((i + 1) + "x" + SWAP_LENGTHS[j] + ": model " + percent(implied) + ", market "
                    + percent(market) + " (" + (difference < 0.0 ? "" : "+") + percent(difference) + ")");
        }
    }

    private static void printOneFactor(final ShortRateModel model) {
        System.out.println("calibrated to:");
        System.out.println("a = " + parameter(model, 0) + ", sigma = " + parameter(model, 1));
        System.out.println();
    }

    private static void price(final String method, final Swaption swaption, final PricingEngine engine) {
        swaption.setPricingEngine(engine);
        System.out.println(method + DataFormatters.number(swaption.NPV(), 5));
    }

    private static String parameter(final ShortRateModel model, final int i) {
        return DataFormatters.number(model.params().get(i), 5);
    }

    private static String percent(final double x) {
        return DataFormatters.fixed(x * 100.0, 5) + " %";
    }
}
