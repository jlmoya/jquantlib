/*
 Copyright (C) 2026 JQuantLib migration contributors.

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
 Copyright (C) 2011 Chris Kenyon
 Copyright (C) 2012 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.testsuite.instruments.bonds;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CPILeg;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.bonds.CPIBond;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.fail;

/** Port of {@code test-suite/inflationcpibond.cpp}. */
public class CPIBondTest {

    /** The indexes keep their fixings for the whole process, under their name. */
    @Before
    public void clearRpiHistoryBefore() {
        IndexManager.getInstance().clearHistory("UK RPI");
    }

    @After
    public void clearRpiHistoryAfter() {
        IndexManager.getInstance().clearHistory("UK RPI");
    }

    static final class CommonVars {

        final Calendar calendar;
        final BusinessDayConvention convention;
        final Date evaluationDate;
        final Period observationLag;
        final DayCounter dayCounter;

        final UKRPI ii;

        final Handle<YieldTermStructure> yTS;
        final RelinkableHandle<ZeroInflationTermStructure> cpiTS = new RelinkableHandle<>();

        CommonVars() {
            calendar = new UnitedKingdom();
            convention = BusinessDayConvention.ModifiedFollowing;
            final Date today = new Date(25, Month.November, 2009);
            evaluationDate = calendar.adjust(today);
            new Settings().setEvaluationDate(evaluationDate);
            dayCounter = new ActualActual(ActualActual.Convention.ISDA);

            ii = new UKRPI(Frequency.Monthly, false, false, cpiTS);

            final Schedule rpiSchedule = new MakeSchedule()
                    .from(new Date(1, Month.July, 2007))
                    .to(new Date(1, Month.September, 2009))
                    .withFrequency(Frequency.Monthly)
                    .schedule();
            final double[] fixData = {
                    206.1, 207.3, 208.0, 208.9, 209.7, 210.9,    // 2007-07..2007-12
                    209.8, 211.4, 212.1, 214.0, 215.1, 216.8,    // 2008-01..2008-06
                    216.5, 217.2, 218.4, 217.7, 216.0, 212.9,    // 2008-07..2008-12
                    210.1, 211.4, 211.3, 211.5, 212.8, 213.4,    // 2009-01..2009-06
                    213.4, 213.4, 214.4                          // 2009-07..2009-09
            };
            for (int i = 0; i < rpiSchedule.size(); ++i) {
                ii.addFixing(rpiSchedule.date(i), fixData[i]);
            }

            final FlatForward nominal =
                    new FlatForward(evaluationDate, 0.05, dayCounter);
            yTS = new Handle<YieldTermStructure>(nominal);

            observationLag = new Period(2, TimeUnit.Months);

            final Date[] zciisD = {
                    new Date(25, Month.November, 2010),
                    new Date(25, Month.November, 2011),
                    new Date(26, Month.November, 2012),
                    new Date(25, Month.November, 2013),
                    new Date(25, Month.November, 2014),
                    new Date(25, Month.November, 2015),
                    new Date(25, Month.November, 2016),
                    new Date(25, Month.November, 2017),
                    new Date(25, Month.November, 2018),
                    new Date(25, Month.November, 2019),
                    new Date(25, Month.November, 2021),
                    new Date(25, Month.November, 2024),
                    new Date(26, Month.November, 2029),
                    new Date(27, Month.November, 2034),
                    new Date(25, Month.November, 2039),
                    new Date(25, Month.November, 2049),
                    new Date(25, Month.November, 2059),
            };
            final double[] zciisR = {
                    3.0495, 2.93, 2.9795, 3.029, 3.1425,
                    3.211, 3.2675, 3.3625, 3.405, 3.48,
                    3.576, 3.649, 3.751, 3.77225, 3.77,
                    3.734, 3.714,
            };

            final List<ZeroCouponInflationSwapHelper> helpers = new ArrayList<>();
            for (int i = 0; i < zciisD.length; ++i) {
                final Quote q = new SimpleQuote(zciisR[i] / 100.0);
                final var qh = new Handle<Quote>(q);
                helpers.add(new ZeroCouponInflationSwapHelper(
                        qh, observationLag, zciisD[i],
                        calendar, convention, dayCounter, ii,
                        CPI.InterpolationType.Flat));
            }

            final Date baseDate = ii.lastFixingDate();
            cpiTS.linkTo(new PiecewiseZeroInflationCurve<>(Linear.class, evaluationDate, baseDate,
                    ii.frequency(), dayCounter, helpers));
        }
    }

    @Test
    public void testCleanPrice() {
        final CommonVars common = new CommonVars();

        final double notional = 1_000_000.0;
        final double[] fixedRates = { 0.1 };
        final DayCounter fixedDayCount = new Actual365Fixed();
        final BusinessDayConvention fixedPaymentConvention =
                BusinessDayConvention.ModifiedFollowing;
        final UKRPI fixedIndex = common.ii;
        final Period contractObservationLag = new Period(3, TimeUnit.Months);
        final CPI.InterpolationType observationInterpolation =
                CPI.InterpolationType.Flat;
        final int settlementDays = 3;

        final double baseCPI = 206.1;
        final Date startDate = new Date(2, Month.October, 2007);
        final Date endDate = new Date(2, Month.October, 2052);
        final Schedule fixedSchedule = new MakeSchedule()
                .from(startDate)
                .to(endDate)
                .withTenor(new Period(6, TimeUnit.Months))
                .withCalendar(new UnitedKingdom())
                .withConvention(BusinessDayConvention.Unadjusted)
                .backwards()
                .schedule();

        final CPIBond bond = new CPIBond(settlementDays, notional,
                baseCPI, contractObservationLag, fixedIndex,
                observationInterpolation, fixedSchedule,
                fixedRates, fixedDayCount, fixedPaymentConvention);

        final DiscountingBondEngine engine =
                new DiscountingBondEngine(common.yTS);
        bond.setPricingEngine(engine);

        final double storedDirtyPrice = 396.47045891;
        final double calculatedDirty = bond.dirtyPrice();
        final double tolerance = 1.0e-8;
        if (Math.abs(calculatedDirty - storedDirtyPrice) > tolerance) {
            fail("failed to reproduce expected CPI-bond dirty price"
                    + "\n  expected:   " + storedDirtyPrice
                    + "\n  calculated: " + calculatedDirty
                    + "\n  diff:       " + Math.abs(calculatedDirty - storedDirtyPrice));
        }

        final double storedCleanPrice = 394.79676679;
        final double calculatedClean = bond.cleanPrice();
        if (Math.abs(calculatedClean - storedCleanPrice) > tolerance) {
            fail("failed to reproduce expected CPI-bond clean price"
                    + "\n  expected:   " + storedCleanPrice
                    + "\n  calculated: " + calculatedClean
                    + "\n  diff:       " + Math.abs(calculatedClean - storedCleanPrice));
        }
    }

    @Test
    public void testCPILegWithoutBaseCPI() {
        final CommonVars common = new CommonVars();

        final double notional = 1_000_000.0;
        final double[] fixedRates = { 0.1 };
        final DayCounter fixedDayCount = new Actual365Fixed();
        final BusinessDayConvention fixedPaymentConvention =
                BusinessDayConvention.ModifiedFollowing;
        final Calendar fixedPaymentCalendar = new UnitedKingdom();
        final Period contractObservationLag = new Period(3, TimeUnit.Months);
        final CPI.InterpolationType observationInterpolation = CPI.InterpolationType.Flat;
        final int settlementDays = 3;
        final boolean growthOnly = false;
        final double baseCPI = 206.1;
        final Date baseDate = new Date(1, Month.July, 2007);
        final Date startDate = new Date(2, Month.October, 2007);
        final Date endDate = new Date(2, Month.October, 2052);

        final Schedule fixedSchedule = new MakeSchedule()
                .from(startDate)
                .to(endDate)
                .withTenor(new Period(6, TimeUnit.Months))
                .withCalendar(fixedPaymentCalendar)
                .withConvention(BusinessDayConvention.Unadjusted)
                .backwards()
                .schedule();

        final Leg legWithBaseDate = new CPILeg(
                        fixedSchedule, common.ii, Constants.NULL_REAL, contractObservationLag)
                .withSubtractInflationNominal(growthOnly)
                .withNotionals(notional)
                .withBaseDate(baseDate)
                .withFixedRates(fixedRates)
                .withPaymentDayCounter(fixedDayCount)
                .withObservationInterpolation(observationInterpolation)
                .withPaymentAdjustment(fixedPaymentConvention)
                .withPaymentCalendar(fixedPaymentCalendar)
                .Leg();

        final Leg legWithBaseCPI = new CPILeg(
                        fixedSchedule, common.ii, baseCPI, contractObservationLag)
                .withSubtractInflationNominal(growthOnly)
                .withNotionals(notional)
                .withFixedRates(fixedRates)
                .withPaymentDayCounter(fixedDayCount)
                .withObservationInterpolation(observationInterpolation)
                .withPaymentAdjustment(fixedPaymentConvention)
                .withPaymentCalendar(fixedPaymentCalendar)
                .Leg();

        final Date settlementDate = fixedPaymentCalendar.advance(
                common.evaluationDate,
                new Period(settlementDays, TimeUnit.Days),
                fixedPaymentConvention);

        final YieldTermStructure yTS = common.yTS.currentLink();
        final double npvWithBaseDate = CashFlows.npv(
                legWithBaseDate, yTS, false, settlementDate, settlementDate);
        final double accruedsBaseDate = CashFlows.accruedAmount(
                legWithBaseDate, false, settlementDate);

        final double npvWithBaseCPI = CashFlows.npv(
                legWithBaseCPI, yTS, false, settlementDate, settlementDate);
        final double accruedsBaseCPI = CashFlows.accruedAmount(
                legWithBaseCPI, false, settlementDate);

        final double cleanPriceWithBaseDate =
                (npvWithBaseDate - accruedsBaseDate) * 100.0 / notional;
        final double cleanPriceWithBaseCPI =
                (npvWithBaseCPI - accruedsBaseCPI) * 100.0 / notional;

        final double tolerance = 1.0e-8;
        if (Math.abs(cleanPriceWithBaseDate - cleanPriceWithBaseCPI) > tolerance) {
            fail("prices of CPI leg with base date and explicit base CPI fixing are not equal"
                    + "\n  clean npv of leg with baseDate:        " + cleanPriceWithBaseDate
                    + "\n  clean npv of leg with explicit baseCPI: " + cleanPriceWithBaseCPI);
        }
        final double storedPrice = 394.79676680;
        if (Math.abs(cleanPriceWithBaseDate - storedPrice) > tolerance) {
            fail("failed to reproduce expected CPI-bond clean price"
                    + "\n  expected:   " + storedPrice
                    + "\n  calculated: " + cleanPriceWithBaseDate
                    + "\n  diff:       " + Math.abs(cleanPriceWithBaseDate - storedPrice));
        }
    }
}
