/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.bonds.ConvertibleFixedCouponBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.pricingengines.BinomialConvertibleEngine;
import org.jquantlib.processes.BlackProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/** The case {@code testRegression} of test-suite/convertiblebonds.cpp. */
public class ConvertibleBondAdditionalTest {

    /** With this volatility the values on the tree grow beyond the largest number; the engine has to say so. */
    @Test
    public void testRegression() {
        QL.info("Testing fixed-coupon convertible bond in known regression case...");

        final Date savedDate = new Settings().evaluationDate().clone();
        final Date tomorrow = new Date(24, Month.December, 2008);
        new Settings().setEvaluationDate(tomorrow.clone());
        try {
            final Handle<Quote> u = new Handle<Quote>(new SimpleQuote(2.9084382818797443));

            final Date[] dates = {
                new Date(29, Month.December, 2008),
                new Date(5, Month.January, 2009),
                new Date(29, Month.January, 2009),
                new Date(27, Month.February, 2009),
                new Date(30, Month.March, 2009),
                new Date(29, Month.June, 2009),
                new Date(29, Month.December, 2009),
                new Date(29, Month.December, 2010),
                new Date(29, Month.December, 2011),
                new Date(31, Month.December, 2012),
                new Date(30, Month.December, 2013),
                new Date(29, Month.December, 2014),
                new Date(29, Month.December, 2015),
                new Date(29, Month.December, 2016),
                new Date(29, Month.December, 2017),
                new Date(31, Month.December, 2018),
                new Date(30, Month.December, 2019),
                new Date(29, Month.December, 2020),
                new Date(29, Month.December, 2021),
                new Date(29, Month.December, 2022),
                new Date(29, Month.December, 2023),
                new Date(29, Month.December, 2028),
                new Date(29, Month.December, 2033),
                new Date(29, Month.December, 2038),
                new Date(31, Month.December, 2199)
            };
            final double[] forwards = {
                0.0025999342800, 0.0025999342800, 0.0053123275500, 0.0197049598721, 0.0220524845296,
                0.0217076395643, 0.0230349627478, 0.0087631647476, 0.0219084299499, 0.0244798766219,
                0.0267885498456, 0.0266922867562, 0.0271052126386, 0.0268829891648, 0.0264594744498,
                0.0273450367424, 0.0294852614749, 0.0285556119719, 0.0305557764659, 0.0292244738422,
                0.0263917004194, 0.0239626970243, 0.0216417108090, 0.0228343838422, 0.0228343838422
            };
            final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(
                    new InterpolatedForwardCurve<BackwardFlat>(BackwardFlat.class, dates, forwards, new Actual360()));

            final Handle<BlackVolTermStructure> sigma = new Handle<BlackVolTermStructure>(
                    new BlackConstantVol(tomorrow, new NullCalendar(), 21.685235548092248,
                            new Thirty360(Thirty360.Convention.BondBasis)));

            final BlackProcess process = new BlackProcess(u, r, sigma);

            final Handle<Quote> spread = new Handle<Quote>(new SimpleQuote(0.11498700678012874));

            final Date issueDate = new Date(23, Month.July, 2008);
            final Date maturityDate = new Date(1, Month.August, 2013);
            final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
            final Schedule schedule = new MakeSchedule()
                    .from(issueDate)
                    .to(maturityDate)
                    .withTenor(new Period(6, TimeUnit.Months))
                    .withCalendar(calendar)
                    .withConvention(BusinessDayConvention.Unadjusted)
                    .schedule();
            final int settlementDays = 3;
            final Exercise exercise = new EuropeanExercise(maturityDate);
            final double conversionRatio = 100.0 / 20.3175;
            final double[] coupons = new double[schedule.size() - 1];
            Arrays.fill(coupons, 0.05);
            final DayCounter dayCounter = new Thirty360(Thirty360.Convention.BondBasis);
            final double redemption = 100.0;

            final ConvertibleFixedCouponBond bond = new ConvertibleFixedCouponBond(exercise, conversionRatio,
                    new CallabilitySchedule(), issueDate, settlementDays, coupons, dayCounter, schedule, redemption);
            bond.setPricingEngine(new BinomialConvertibleEngine<CoxRossRubinstein>(CoxRossRubinstein.class, process,
                    600, spread, new DividendSchedule()));

            try {
                final double x = bond.NPV();
                fail("INF result was not detected: " + x + " returned");
            } catch (final LibraryException expected) {
                assertEquals("floating-point overflow on tree grid", expected.getMessage());
            }
        } finally {
            new Settings().setEvaluationDate(savedDate);
        }
    }
}
