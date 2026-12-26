/*
 Copyright (C) 2008 Florent Grenier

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

/*  This example shows how to set up a term structure and then price
    some simple bonds. The last part is dedicated to peripherical
    computations such as "Yield to Price" or "Price to Yield"
 */

package org.jquantlib.samples;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.IborCouponPricer;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.FloatingRateBond;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.samples.util.StopClock;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FixedRateBondHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/**
 * Prices a zero-coupon, a fixed-rate and a floating-rate bond on bootstrapped curves
 *
 * @see http://quantlib.org/reference/_bonds_8cpp-example.html
 *
 * @author Zahid Hussain
 */
public class Bonds implements Runnable {

    private static final String RULE = "-".repeat(48);

    public static void main(final String[] args) {
        new Bonds().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final StopClock clock = new StopClock();
        clock.startClock();

        final Calendar calendar = new Target();
        final Date settlementDate = new Date(18, Month.September, 2008);
        final int settlementDays = 3;

        final Date todaysDate = calendar.advance(settlementDate, -settlementDays, TimeUnit.Days);
        new Settings().setEvaluationDate(todaysDate);

        System.out.println();
        System.out.println("Today: " + todaysDate.weekday() + ", " + todaysDate);
        System.out.println("Settlement date: " + settlementDate.weekday() + ", " + settlementDate);

        // The term structures use their day counter internally to
        // convert between dates and times; it's not required to equal
        // the day counter of the bonds.  In fact, a regular day
        // counter is probably more appropriate.
        final DayCounter termStructureDayCounter = new Actual365Fixed();

        final YieldTermStructure bondDiscountingTermStructure =
                bondCurve(todaysDate, settlementDays, calendar, termStructureDayCounter);
        final YieldTermStructure depoSwapTermStructure =
                depoSwapCurve(todaysDate, calendar, termStructureDayCounter);

        /***********
         * PRICING *
         ***********/

        final RelinkableHandle<YieldTermStructure> discountingTermStructure =
                new RelinkableHandle<YieldTermStructure>();
        final RelinkableHandle<YieldTermStructure> forecastingTermStructure =
                new RelinkableHandle<YieldTermStructure>();

        // Common data
        final double faceAmount = 100;

        // Pricing engine
        final PricingEngine bondEngine = new DiscountingBondEngine(discountingTermStructure);

        // Zero coupon bond
        final ZeroCouponBond zeroCouponBond = new ZeroCouponBond(settlementDays, new Target(), faceAmount,
                new Date(15, Month.August, 2013), BusinessDayConvention.Following, 116.92,
                new Date(15, Month.August, 2003));
        zeroCouponBond.setPricingEngine(bondEngine);

        // Fixed 4.5% bond
        final Schedule fixedBondSchedule = new Schedule(new Date(15, Month.May, 2007), new Date(15, Month.May, 2017),
                new Period(Frequency.Annual), new Target(), BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);
        final FixedRateBond fixedRateBond = new FixedRateBond(settlementDays, faceAmount, fixedBondSchedule,
                new double[] { 0.045 }, new ActualActual(ActualActual.Convention.Bond),
                BusinessDayConvention.ModifiedFollowing, 100.0, new Date(15, Month.May, 2007));
        fixedRateBond.setPricingEngine(bondEngine);

        // Floating rate bond (6M Euribor + 0.1%)
        final IborIndex euribor6m = new Euribor(new Period(6, TimeUnit.Months), forecastingTermStructure);
        euribor6m.addFixing(new Date(18, Month.October, 2007), 0.026);
        euribor6m.addFixing(new Date(17, Month.April, 2008), 0.028);

        final Schedule floatingBondSchedule = new Schedule(new Date(21, Month.October, 2005),
                new Date(21, Month.October, 2010), new Period(Frequency.Semiannual), new Target(),
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward,
                true);
        final FloatingRateBond floatingRateBond = new FloatingRateBond(settlementDays, faceAmount,
                floatingBondSchedule, euribor6m, new Actual360(), BusinessDayConvention.ModifiedFollowing, 2,
                new Array(1).fill(1.0),   // Gearings
                new Array(1).fill(0.001), // Spreads
                new Array(0),             // Caps
                new Array(0),             // Floors
                false,                    // Fixing in arrears
                100.0, new Date(21, Month.October, 2005));
        floatingRateBond.setPricingEngine(bondEngine);

        // optionLet volatilities
        final double volatility = 0.0;
        final Handle<OptionletVolatilityStructure> vol = new Handle<OptionletVolatilityStructure>(
                new ConstantOptionletVolatility(settlementDays, calendar, BusinessDayConvention.ModifiedFollowing,
                        volatility, new Actual365Fixed()));

        // Coupon pricers
        final IborCouponPricer pricer = new BlackIborCouponPricer(vol);
        PricerSetter.setCouponPricer(floatingRateBond.cashflows(), pricer);

        forecastingTermStructure.linkTo(depoSwapTermStructure);
        discountingTermStructure.linkTo(bondDiscountingTermStructure);

        System.out.println();

        // write column headings
        row("                 ", "ZC", "Fixed", "Floating");
        System.out.println(RULE);

        row("Net present value", amount(zeroCouponBond.NPV()), amount(fixedRateBond.NPV()),
                amount(floatingRateBond.NPV()));
        row("Clean price", amount(zeroCouponBond.cleanPrice()), amount(fixedRateBond.cleanPrice()),
                amount(floatingRateBond.cleanPrice()));
        row("Dirty price", amount(zeroCouponBond.dirtyPrice()), amount(fixedRateBond.dirtyPrice()),
                amount(floatingRateBond.dirtyPrice()));
        row("Accrued coupon", amount(zeroCouponBond.accruedAmount()), amount(fixedRateBond.accruedAmount()),
                amount(floatingRateBond.accruedAmount()));
        row("Previous coupon", "N/A", rate(fixedRateBond.previousCouponRate()),
                rate(floatingRateBond.previousCouponRate()));
        row("Next coupon", "N/A", rate(fixedRateBond.nextCouponRate()), rate(floatingRateBond.nextCouponRate()));

        final DayCounter yieldDayCounter = new Actual360();
        final double floatingYield =
                floatingRateBond.yield(yieldDayCounter, Compounding.Compounded, Frequency.Annual);
        row("Yield", rate(zeroCouponBond.yield(yieldDayCounter, Compounding.Compounded, Frequency.Annual)),
                rate(fixedRateBond.yield(yieldDayCounter, Compounding.Compounded, Frequency.Annual)),
                rate(floatingYield));

        System.out.println();

        // Other computations
        System.out.println("Sample indirect computations (for the floating rate bond): ");
        System.out.println(RULE);
        System.out.println("Yield to Clean Price: " + amount(floatingRateBond.cleanPrice(floatingYield,
                yieldDayCounter, Compounding.Compounded, Frequency.Annual, settlementDate)));
        System.out.println("Clean Price to Yield: " + rate(floatingRateBond.yield(
                new Bond.Price(floatingRateBond.cleanPrice(), Bond.Price.Type.Clean), yieldDayCounter,
                Compounding.Compounded, Frequency.Annual, settlementDate)));
        System.out.println();

        clock.stopClock();
        clock.log();
    }

    /***************************************
     * BUILDING THE DISCOUNTING BOND CURVE *
     ***************************************/
    private static YieldTermStructure bondCurve(final Date todaysDate, final int settlementDays,
            final Calendar calendar, final DayCounter dayCounter) {

        // RateHelpers are built from the quotes together with
        // other instrument-dependent info.  Quotes are passed in
        // relinkable handles which could be relinked to some other
        // data source later.

        // Note that bootstrapping might not be the optimal choice for
        // bond curves, since it requires to select a set of bonds
        // with maturities that are not too close.  For alternatives,
        // see the FittedBondCurve example of QuantLib.

        final double redemption = 100.0;

        final Date[] issueDates = {
                new Date(15, Month.March, 2005),
                new Date(15, Month.June, 2005),
                new Date(30, Month.June, 2006),
                new Date(15, Month.November, 2002),
                new Date(15, Month.May, 1987) };

        final Date[] maturities = {
                new Date(31, Month.August, 2010),
                new Date(31, Month.August, 2011),
                new Date(31, Month.August, 2013),
                new Date(15, Month.August, 2018),
                new Date(15, Month.May, 2038) };

        final double[] couponRates = { 0.02375, 0.04625, 0.03125, 0.04000, 0.04500 };
        final double[] marketQuotes = { 100.390625, 106.21875, 100.59375, 101.6875, 102.140625 };

        final RateHelper[] bondHelpers = new RateHelper[marketQuotes.length];
        for (int i = 0; i < bondHelpers.length; i++) {
            final Schedule schedule = new Schedule(issueDates[i], maturities[i], new Period(Frequency.Semiannual),
                    calendar, BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted,
                    DateGeneration.Rule.Backward, false);
            bondHelpers[i] = new FixedRateBondHelper(
                    new RelinkableHandle<Quote>(new SimpleQuote(marketQuotes[i])), settlementDays, 100.0, schedule,
                    new double[] { couponRates[i] }, new ActualActual(ActualActual.Convention.Bond),
                    BusinessDayConvention.Unadjusted, redemption, issueDates[i]);
        }

        // The reference date of the term structure can be the
        // settlement date of the bonds (since, during pricing, it
        // won't be required to discount behind that date) but it can
        // also be today's date.  This allows one to calculate both
        // the price of the bond (based on the settlement date) and
        // the NPV, that is, the value as of today's date of holding
        // the bond and receiving its payments.
        return curve(todaysDate, bondHelpers, dayCounter);
    }

    /******************************************
     * BUILDING THE EURIBOR FORECASTING CURVE *
     ******************************************/
    private static YieldTermStructure depoSwapCurve(final Date todaysDate, final Calendar calendar,
            final DayCounter dayCounter) {

        final int fixingDays = 2;
        final List<RateHelper> instruments = new ArrayList<RateHelper>();

        // 6m deposit
        final double d6mQuote = 0.03385;
        instruments.add(new DepositRateHelper(new Handle<Quote>(new SimpleQuote(d6mQuote)),
                new Period(6, TimeUnit.Months), fixingDays, calendar, BusinessDayConvention.ModifiedFollowing, true,
                new Actual360()));

        // swaps, fixed vs 6m
        final int[] swapYears = { 2, 3, 5, 10, 15 };
        final double[] swapQuotes = { 0.0295, 0.0323, 0.0359, 0.0412, 0.0433 };
        final IborIndex swFloatingLegIndex = new Euribor6M();
        for (int i = 0; i < swapYears.length; i++) {
            instruments.add(new SwapRateHelper(new Handle<Quote>(new SimpleQuote(swapQuotes[i])),
                    new Period(swapYears[i], TimeUnit.Years), calendar, Frequency.Annual,
                    BusinessDayConvention.Unadjusted, new Thirty360(Thirty360.Convention.European),
                    swFloatingLegIndex));
        }

        // The start of the curve can be today's date or spot, depending on your preferences.
        // Here we're picking spot (mostly because we picked today's date for the bond curve).
        final Date spotDate = calendar.advance(todaysDate, fixingDays, TimeUnit.Days);
        return curve(spotDate, instruments.toArray(new RateHelper[0]), dayCounter);
    }

    private static YieldTermStructure curve(final Date referenceDate, final RateHelper[] instruments,
            final DayCounter dayCounter) {
        return new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(Discount.class, LogLinear.class,
                IterativeBootstrap.class, referenceDate, instruments, dayCounter);
    }

    private static String amount(final double x) {
        return DataFormatters.fixed(x, 2);
    }

    private static String rate(final double x) {
        return DataFormatters.fixed(x * 100.0, 2) + " %";
    }

    private static void row(final String name, final String zeroCoupon, final String fixed, final String floating) {
        System.out.printf("%18s%10s%10s%10s%n", name, zeroCoupon, fixed, floating);
    }
}
