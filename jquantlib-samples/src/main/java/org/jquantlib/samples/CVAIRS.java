/*
 Copyright (C) 2015 Jose Aparicio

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
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.CounterpartyAdjSwapEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * This example reproduces Table 2 on page 11 of <i>A Formula for Interest Rate Swaps Valuation under Counterparty Risk
 * in presence of Netting Agreements</i>, Damiano Brigo and Massimo Masetti; May 4, 2005
 *
 * @see http://quantlib.org/reference/_c_v_a_i_r_s_8cpp-example.html
 */
public class CVAIRS implements Runnable {

    private static final int[] TENORS = { 5, 10, 15, 20, 25, 30 };

    // rates ignoring counterparty risk:
    private static final double[] RATES = { .03249, .04074, .04463, .04675, .04775, .04811 };

    private static final int[] DEFAULT_TENORS = { 0, 12, 36, 60, 84, 120, 180, 240, 300, 360 }; // months

    // Three risk levels:
    private static final double[] INTENSITIES_LOW =
            { 0.0036, 0.0036, 0.0065, 0.0099, 0.0111, 0.0177, 0.0177, 0.0177, 0.0177, 0.0177 };
    private static final double[] INTENSITIES_MEDIUM =
            { 0.0202, 0.0202, 0.0231, 0.0266, 0.0278, 0.0349, 0.0349, 0.0349, 0.0349, 0.0349 };
    private static final double[] INTENSITIES_HIGH =
            { 0.0534, 0.0534, 0.0564, 0.06, 0.0614, 0.0696, 0.0696, 0.0696, 0.0696, 0.0696 };

    private static final double BLACK_VOL = 0.15;

    public static void main(final String[] args) {
        new CVAIRS().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        final Calendar calendar = new Target();
        // must be a business day
        final Date todaysDate = calendar.adjust(new Date(10, Month.March, 2004));
        new Settings().setEvaluationDate(todaysDate);

        final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        final IborIndex yieldIndex = new Euribor3M();

        final RateHelper[] swapHelpers = new RateHelper[TENORS.length];
        for (int i = 0; i < TENORS.length; i++) {
            swapHelpers[i] = new SwapRateHelper(new Handle<Quote>(new SimpleQuote(RATES[i])),
                    new Period(TENORS[i], TimeUnit.Years), new Target(), Frequency.Quarterly,
                    BusinessDayConvention.ModifiedFollowing, dayCounter, yieldIndex);
        }

        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> swapTS =
                new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(Discount.class, LogLinear.class,
                        IterativeBootstrap.class, 2, new Target(), swapHelpers, dayCounter);
        swapTS.enableExtrapolation();
        final Handle<YieldTermStructure> discountCurve = new Handle<YieldTermStructure>(swapTS);

        final PricingEngine riskFreeEngine = new DiscountingSwapEngine(discountCurve);

        // The last argument is the recovery rate of the counterparty.
        final PricingEngine[] riskyEngines = {
                riskyEngine(discountCurve, todaysDate, INTENSITIES_LOW, 0.4),
                riskyEngine(discountCurve, todaysDate, INTENSITIES_MEDIUM, 0.35),
                riskyEngine(discountCurve, todaysDate, INTENSITIES_HIGH, 0.3) };

        /// SWAP RISKY REPRICE----------------------------------------------

        System.out.println();
        System.out.println("-- Correction in the contract fix rate in bp --");
        // The paper plots correction to be substracted, here is printed
        // with its sign
        final IborIndex swapIndex = new Euribor3M(discountCurve);
        for (int i = 0; i < TENORS.length; i++) {
            final VanillaSwap riskySwap = new MakeVanillaSwap(new Period(TENORS[i], TimeUnit.Years), swapIndex,
                    RATES[i], new Period(0, TimeUnit.Days))
                    .withSettlementDays(2)
                    .withFixedLegDayCount(dayCounter)
                    .withFixedLegTenor(new Period(Frequency.Quarterly))
                    .withFixedLegConvention(BusinessDayConvention.ModifiedFollowing)
                    .withFixedLegTerminationDateConvention(BusinessDayConvention.ModifiedFollowing)
                    .withFixedLegCalendar(calendar)
                    .withFloatingLegCalendar(calendar)
                    .withNominal(100.0)
                    .withType(VanillaSwap.Type.Payer)
                    .value();

            riskySwap.setPricingEngine(riskFreeEngine);
            // should recover the input here:
            final double nonRiskyFair = riskySwap.fairRate();
            System.out.printf("%4d   | %s %%  ", TENORS[i], DataFormatters.fixed(nonRiskyFair * 100.0, 3));
            for (final PricingEngine engine : riskyEngines) {
                riskySwap.setPricingEngine(engine);
                final double correction = 10000.0 * (riskySwap.fairRate() - nonRiskyFair);
                System.out.printf(" | %6s", DataFormatters.fixed(correction, 2));
            }
            System.out.println();
        }
        System.out.println();

        clock.stopClock();
        clock.log();
    }

    private static PricingEngine riskyEngine(final Handle<YieldTermStructure> discountCurve, final Date todaysDate,
            final double[] intensities, final double recoveryRate) {
        final Date[] dates = new Date[DEFAULT_TENORS.length];
        for (int i = 0; i < dates.length; i++) {
            dates[i] = new Target().advance(todaysDate, new Period(DEFAULT_TENORS[i], TimeUnit.Months));
        }
        final InterpolatedHazardRateCurve<BackwardFlat> defaultIntensity =
                new InterpolatedHazardRateCurve<BackwardFlat>(BackwardFlat.class, dates, intensities,
                        new Actual360(), new Target());
        defaultIntensity.enableExtrapolation();
        return new CounterpartyAdjSwapEngine(discountCurve, BLACK_VOL,
                new Handle<DefaultProbabilityTermStructure>(defaultIntensity), recoveryRate);
    }
}
