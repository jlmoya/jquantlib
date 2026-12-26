/*
 Copyright (C) 2008 Allen Kuo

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
import org.jquantlib.cashflow.Callability;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.callablebonds.CallableFixedRateBond;
import org.jquantlib.experimental.callablebonds.TreeCallableFixedRateBondEngine;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.Compounding;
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
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.UnitedStates;
import org.jquantlib.util.DataFormatters;

/**
 * This example sets up a callable fixed rate bond with a Hull White pricing engine and compares to Bloomberg's Hull
 * White price/yield calculations.
 *
 * @see http://quantlib.org/reference/_callable_bonds_8cpp-example.html
 */
public class CallableBonds implements Runnable {

    private static final double REVERSION_PARAMETER = 0.03;
    private static final int GRID_INTERVALS = 40;

    public static void main(final String[] args) {
        new CallableBonds().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        final Date today = new Date(16, Month.October, 2007);
        new Settings().setEvaluationDate(today);

        System.out.println();
        System.out.println("Pricing a callable fixed rate bond using");
        System.out.println("Hull White model w/ reversion parameter = 0.03");
        System.out.println("BAC4.65 09/15/12  ISIN: US06060WBJ36");
        System.out.println("roughly five year tenor, quarterly coupon and call dates");
        System.out.println("reference date is : " + today);
        System.out.println();

        // Bloomberg OAS1: "N" model (Hull White)
        // varying volatility parameter
        //
        // The curve entered into Bloomberg OAS1 is a flat curve,
        // at constant yield = 5.5%, semiannual compounding.
        // Assume here OAS1 curve uses an ACT/ACT day counter,
        // as documented in PFC1 as a "default" in the latter case.
        final Handle<YieldTermStructure> termStructure = new Handle<YieldTermStructure>(new FlatForward(today,
                new Handle<Quote>(new SimpleQuote(0.055)), new ActualActual(ActualActual.Convention.Bond),
                Compounding.Compounded, Frequency.Semiannual));

        // set up the call schedule
        final CallabilitySchedule callSchedule = new CallabilitySchedule();
        final double callPrice = 100.0;
        final int numberOfCallDates = 24;
        Date callDate = new Date(15, Month.September, 2006);
        for (int i = 0; i < numberOfCallDates; i++) {
            callSchedule.add(new Callability(new Callability.Price(callPrice, Callability.Price.Type.Clean),
                    Callability.Type.Call, callDate));
            callDate = new NullCalendar().advance(callDate, 3, TimeUnit.Months);
        }

        // set up the callable bond
        final Date dated = new Date(16, Month.September, 2004);
        final Date issue = dated;
        final Date maturity = new Date(15, Month.September, 2012);
        final int settlementDays = 3; // Bloomberg OAS1 settle is Oct 19, 2007
        final Calendar bondCalendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final double coupon = 0.0465;
        final Frequency frequency = Frequency.Quarterly;
        final double redemption = 100.0;
        final double faceAmount = 100.0;

        // The 30/360 day counter Bloomberg uses for this bond cannot
        // reproduce the US Bond/ISMA (constant) cashflows used in PFC1.
        // Therefore use ActAct(Bond)
        final DayCounter bondDayCounter = new ActualActual(ActualActual.Convention.Bond);

        // PFC1 shows no indication dates are being adjusted
        // for weekends/holidays for vanilla bonds
        final BusinessDayConvention accrualConvention = BusinessDayConvention.Unadjusted;
        final BusinessDayConvention paymentConvention = BusinessDayConvention.Unadjusted;

        final Schedule schedule = new Schedule(dated, maturity, new Period(frequency), bondCalendar,
                accrualConvention, accrualConvention, DateGeneration.Rule.Backward, false);

        final CallableFixedRateBond callableBond = new CallableFixedRateBond(settlementDays, faceAmount, schedule,
                new double[] { coupon }, bondDayCounter, paymentConvention, redemption, issue, callSchedule);

        // output price/yield results for varying volatility parameter
        price(callableBond, termStructure, Constants.QL_EPSILON, bondDayCounter, frequency, "96.50 / 5.47");
        price(callableBond, termStructure, 0.01, bondDayCounter, frequency, "95.68 / 5.66");
        price(callableBond, termStructure, 0.03, bondDayCounter, frequency, "92.34 / 6.49");
        price(callableBond, termStructure, 0.06, bondDayCounter, frequency, "87.16 / 7.83");
        price(callableBond, termStructure, 0.12, bondDayCounter, frequency, "77.31 / 10.65");

        clock.stopClock();
        clock.log();
    }

    private static void price(final CallableFixedRateBond bond, final Handle<YieldTermStructure> termStructure,
            final double sigma, final DayCounter dayCounter, final Frequency frequency, final String bloomberg) {
        final HullWhite model = new HullWhite(termStructure, REVERSION_PARAMETER, sigma);
        bond.setPricingEngine(new TreeCallableFixedRateBondEngine(model, GRID_INTERVALS));
        final double yield = bond.yield(dayCounter, Compounding.Compounded, frequency, 1.0e-8, 1000);

        System.out.println("sigma/vol (%) = " + DataFormatters.fixed(100.0 * sigma, 2));
        System.out.println("QuantLib price/yld (%)  " + DataFormatters.fixed(bond.cleanPrice(), 2) + " / "
                + DataFormatters.fixed(100.0 * yield, 2));
        System.out.println("Bloomberg price/yld (%) " + bloomberg);
        System.out.println();
    }
}
