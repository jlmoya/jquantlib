/*
 Copyright (C) 2009 Ueli Hofstetter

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


/*!
 Copyright (C) 2006 Allen Kuo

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

/*  This example shows how to set up a term structure and price a simple
    forward-rate agreement.
 */


package org.jquantlib.samples;


import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.ActualActual.Convention;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.ForwardRateAgreement;
import org.jquantlib.instruments.Position;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.DataFormatters;

public class FRA implements Runnable {

    private static final int[] MONTHS_TO_START = { 1, 2, 3, 6, 9 };

    public static void main(final String[] args) {
        new FRA().run();
    }

    @Override
    public void run() {

        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        /*********************
         ***  MARKET DATA  ***
         *********************/

        final RelinkableHandle<YieldTermStructure> euriborTermStructure = new RelinkableHandle<YieldTermStructure>();
        final IborIndex euribor3m = new Euribor3M(euriborTermStructure);

        final Date todaysDate = new Date(23, Month.May, 2006);
        new Settings().setEvaluationDate(todaysDate);

        final Calendar calendar = euribor3m.fixingCalendar();
        final int fixingDays = euribor3m.fixingDays();
        final Date settlementDate = calendar.advance(todaysDate, fixingDays, TimeUnit.Days);

        System.out.println();
        System.out.println("Today: "+ todaysDate.weekday() + ", " + todaysDate);

        System.out.println("Settlement date: " + settlementDate.weekday() + ", " + settlementDate);

        // 3 month term FRA quotes (index refers to monthsToStart)
        final double threeMonthFraQuote [] = new double[10];
        threeMonthFraQuote[1]=0.030;
        threeMonthFraQuote[2]=0.031;
        threeMonthFraQuote[3]=0.032;
        threeMonthFraQuote[6]=0.033;
        threeMonthFraQuote[9]=0.034;

        /********************
         ***    QUOTES    ***
         ********************/

        // SimpleQuote stores a value which can be manually changed;
        // other Quote subclasses could read the value from a database
        // or some kind of data feed.

        final SimpleQuote fra1x4Rate = new SimpleQuote(threeMonthFraQuote[1]);
        final SimpleQuote fra2x5Rate = new SimpleQuote(threeMonthFraQuote[2]);
        final SimpleQuote fra3x6Rate = new SimpleQuote(threeMonthFraQuote[3]);
        final SimpleQuote fra6x9Rate = new SimpleQuote(threeMonthFraQuote[6]);
        final SimpleQuote fra9x12Rate = new SimpleQuote(threeMonthFraQuote[9]);

        final RelinkableHandle<Quote> h1x4 = new RelinkableHandle<Quote>(fra1x4Rate);
        final RelinkableHandle<Quote> h2x5 = new RelinkableHandle<Quote>(fra2x5Rate);
        final RelinkableHandle<Quote> h3x6 = new RelinkableHandle<Quote>(fra3x6Rate);
        final RelinkableHandle<Quote> h6x9 = new RelinkableHandle<Quote>(fra6x9Rate);
        final RelinkableHandle<Quote> h9x12 = new RelinkableHandle<Quote>(fra9x12Rate);

        /*********************
         ***  RATE HELPERS ***
         *********************/

        // RateHelpers are built from the above quotes together with
        // other instrument dependant infos.  Quotes are passed in
        // relinkable handles which could be relinked to some other
        // data source later.

        final DayCounter fraDayCounter = euribor3m.dayCounter();
        final BusinessDayConvention convention = euribor3m.businessDayConvention();
        final boolean endOfMonth = euribor3m.endOfMonth();

        final RateHelper fra1x4  = new FraRateHelper(h1x4,  1,  4, fixingDays, calendar, convention, endOfMonth, fraDayCounter);
        final RateHelper fra2x5  = new FraRateHelper(h2x5,  2,  5, fixingDays, calendar, convention, endOfMonth, fraDayCounter);
        final RateHelper fra3x6  = new FraRateHelper(h3x6,  3,  6, fixingDays, calendar, convention, endOfMonth, fraDayCounter);
        final RateHelper fra6x9  = new FraRateHelper(h6x9,  6,  9, fixingDays, calendar, convention, endOfMonth, fraDayCounter);
        final RateHelper fra9x12 = new FraRateHelper(h9x12, 9, 12, fixingDays, calendar, convention, endOfMonth, fraDayCounter);

        /*********************
         **  CURVE BUILDING **
         *********************/

        // Any DayCounter would be fine.
        // ActualActual::ISDA ensures that 30 years is 30.0
        final DayCounter termStructureDayCounter = new ActualActual(Convention.ISDA);

        // A FRA curve
        final RateHelper[] fraInstruments = { fra1x4, fra2x5, fra3x6, fra6x9, fra9x12 };
        final YieldTermStructure fraTermStructure = new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                Discount.class, LogLinear.class, IterativeBootstrap.class,
                settlementDate, fraInstruments, termStructureDayCounter);

        /***********************
         ***  construct FRA's ***
         ***********************/

        euriborTermStructure.linkTo(fraTermStructure);

        System.out.println();
        System.out.println("Test FRA construction, NPV calculation, and FRA purchase");
        System.out.println();
        price(euribor3m, settlementDate, threeMonthFraQuote, 0.0);

        System.out.println();
        System.out.println();
        System.out.println("Now take a 100 basis-point upward shift in FRA quotes and examine NPV");
        System.out.println();

        final double bpsShift = 0.01;
        for (final int months : MONTHS_TO_START) {
            threeMonthFraQuote[months] += bpsShift;
        }
        fra1x4Rate.setValue(threeMonthFraQuote[1]);
        fra2x5Rate.setValue(threeMonthFraQuote[2]);
        fra3x6Rate.setValue(threeMonthFraQuote[3]);
        fra6x9Rate.setValue(threeMonthFraQuote[6]);
        fra9x12Rate.setValue(threeMonthFraQuote[9]);
        price(euribor3m, settlementDate, threeMonthFraQuote, bpsShift);
    }

    /** Prices long FRAs whose strikes are the quotes before a shift of the market. */
    private static void price(final IborIndex index, final Date settlementDate, final double[] quotes,
            final double shift) {
        final double notional = 100.0;
        final String sign = shift == 0.0 ? "zero" : "positive";
        for (final int months : MONTHS_TO_START) {
            final Date valueDate = index.fixingCalendar().advance(settlementDate, new Period(months, TimeUnit.Months),
                    index.businessDayConvention());
            final double strike = quotes[months] - shift;
            final ForwardRateAgreement fra =
                    new ForwardRateAgreement(index, valueDate, Position.Long, strike, notional);

            System.out.println(shift == 0.0
                    ? "3m Term FRA, Months to Start: " + months
                    : "3m Term FRA, 100 notional, Months to Start = " + months);
            System.out.println("strike FRA rate: " + DataFormatters.rate(strike));
            System.out.println("FRA 3m forward rate: " + fra.forwardRate());
            System.out.println("FRA market quote: " + DataFormatters.rate(quotes[months]));
            System.out.println("FRA amount [should be " + sign + "]: " + DataFormatters.number(fra.amount()));
            System.out.println("FRA NPV [should be " + sign + "]: " + DataFormatters.number(fra.NPV()));
            System.out.println();
        }
    }

}
