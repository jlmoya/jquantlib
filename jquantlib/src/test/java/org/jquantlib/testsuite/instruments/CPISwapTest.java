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

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.testsuite.instruments;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.GBPLibor;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.CPISwap;
import org.jquantlib.instruments.ZeroCouponInflationSwap;
import org.jquantlib.instruments.bonds.CPIBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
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

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Port of {@code test-suite/inflationcpiswap.cpp}. */
public class CPISwapTest {

    /** Day, month, year and rate in percent. */
    private static final double[][] NOMINAL_DATA = {
            { 26, Month.November.value(), 2009, 0.475 },
            { 2, Month.December.value(), 2009, 0.47498 },
            { 29, Month.December.value(), 2009, 0.49988 },
            { 25, Month.February.value(), 2010, 0.59955 },
            { 18, Month.March.value(), 2010, 0.65361 },
            { 25, Month.May.value(), 2010, 0.82830 },
            { 16, Month.September.value(), 2010, 0.78960 },
            { 16, Month.December.value(), 2010, 0.93762 },
            { 17, Month.March.value(), 2011, 1.12037 },
            { 16, Month.June.value(), 2011, 1.31308 },
            { 22, Month.September.value(), 2011, 1.52011 },
            { 25, Month.November.value(), 2011, 1.78399 },
            { 26, Month.November.value(), 2012, 2.41170 },
            { 25, Month.November.value(), 2013, 2.83935 },
            { 25, Month.November.value(), 2014, 3.12888 },
            { 25, Month.November.value(), 2015, 3.34298 },
            { 25, Month.November.value(), 2016, 3.50632 },
            { 27, Month.November.value(), 2017, 3.63666 },
            { 26, Month.November.value(), 2018, 3.74723 },
            { 25, Month.November.value(), 2019, 3.83988 },
            { 25, Month.November.value(), 2021, 4.00508 },
            { 25, Month.November.value(), 2024, 4.16042 },
            { 26, Month.November.value(), 2029, 4.15577 },
            { 27, Month.November.value(), 2034, 4.04933 },
            { 25, Month.November.value(), 2039, 3.95217 },
            { 25, Month.November.value(), 2049, 3.80932 },
            { 25, Month.November.value(), 2059, 3.80849 },
            { 25, Month.November.value(), 2069, 3.72677 },
            { 27, Month.November.value(), 2079, 3.63082 },
    };
    private static final double[][] ZCIIS_DATA = {
            { 25, Month.November.value(), 2010, 3.0495 },
            { 25, Month.November.value(), 2011, 2.93 },
            { 26, Month.November.value(), 2012, 2.9795 },
            { 25, Month.November.value(), 2013, 3.029 },
            { 25, Month.November.value(), 2014, 3.1425 },
            { 25, Month.November.value(), 2015, 3.211 },
            { 25, Month.November.value(), 2016, 3.2675 },
            { 25, Month.November.value(), 2017, 3.3625 },
            { 25, Month.November.value(), 2018, 3.405 },
            { 25, Month.November.value(), 2019, 3.48 },
            { 25, Month.November.value(), 2021, 3.576 },
            { 25, Month.November.value(), 2024, 3.649 },
            { 26, Month.November.value(), 2029, 3.751 },
            { 27, Month.November.value(), 2034, 3.77225 },
            { 25, Month.November.value(), 2039, 3.77 },
            { 25, Month.November.value(), 2049, 3.734 },
            { 25, Month.November.value(), 2059, 3.714 },
    };

    private static final double FIXED_RATE = 0.1;
    private static final double BASE_CPI = 206.1;

    /** The indexes keep their fixings for the whole process, under their name. */
    @Before
    public void clearHistoryBefore() {
        IndexManager.getInstance().clearHistory("UK RPI");
    }

    @After
    public void clearHistoryAfter() {
        IndexManager.getInstance().clearHistory("UK RPI");
    }

    private static Date date(final double[] datum) {
        return new Date((int) datum[0], (int) datum[1], (int) datum[2]);
    }

    private static final class CommonVars {

        final Date evaluationDate;
        final UKRPI ii;
        final Handle<YieldTermStructure> nominalTS;
        final RelinkableHandle<ZeroInflationTermStructure> hcpi = new RelinkableHandle<>();

        CommonVars() {
            final Calendar calendar = new UnitedKingdom();
            evaluationDate = calendar.adjust(new Date(25, Month.November, 2009));
            new Settings().setEvaluationDate(evaluationDate);
            final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);

            ii = new UKRPI(hcpi);

            final Schedule rpiSchedule = new MakeSchedule()
                    .from(new Date(1, Month.July, 2007))
                    .to(new Date(1, Month.September, 2009))
                    .withFrequency(Frequency.Monthly)
                    .schedule();
            final double[] fixData = {
                    206.1, 207.3, 208.0, 208.9, 209.7, 210.9,
                    209.8, 211.4, 212.1, 214.0, 215.1, 216.8,
                    216.5, 217.2, 218.4, 217.7, 216.0, 212.9,
                    210.1, 211.4, 211.3, 211.5, 212.8, 213.4,
                    213.4, 213.4, 214.4 };
            for (int i = 0; i < rpiSchedule.size(); i++) {
                ii.addFixing(rpiSchedule.date(i), fixData[i], true);
            }

            final Date[] nominalDates = new Date[NOMINAL_DATA.length];
            final double[] nominalRates = new double[NOMINAL_DATA.length];
            for (int i = 0; i < NOMINAL_DATA.length; i++) {
                nominalDates[i] = date(NOMINAL_DATA[i]);
                nominalRates[i] = NOMINAL_DATA[i][3] / 100.0;
            }
            nominalTS = new Handle<YieldTermStructure>(
                    new InterpolatedZeroCurve<>(Linear.class, nominalDates, nominalRates, dayCounter));

            final List<ZeroCouponInflationSwapHelper> helpers = new ArrayList<>();
            for (final double[] datum : ZCIIS_DATA) {
                helpers.add(new ZeroCouponInflationSwapHelper(new Handle<Quote>(new SimpleQuote(datum[3] / 100.0)),
                        new Period(2, TimeUnit.Months), date(datum), calendar, BusinessDayConvention.ModifiedFollowing,
                        dayCounter, ii, CPI.InterpolationType.Flat));
            }
            final PiecewiseZeroInflationCurve<Linear> curve = new PiecewiseZeroInflationCurve<>(Linear.class,
                    evaluationDate, ii.lastFixingDate(), ii.frequency(), dayCounter, helpers);
            curve.nodes();
            hcpi.linkTo(curve);
        }

        /** The swap of the first and of the last test, with its past fixings. */
        CPISwap swap(final boolean subtractInflationNominal, final Schedule fixedSchedule) {
            final Schedule floatSchedule = schedule(BusinessDayConvention.ModifiedFollowing);
            final IborIndex floatIndex = new GBPLibor(new Period(6, TimeUnit.Months), nominalTS);
            final CPISwap swap = new CPISwap(CPISwap.Type.Payer, 1000000.0, subtractInflationNominal, 0.0,
                    new Actual365Fixed(), floatSchedule, BusinessDayConvention.ModifiedFollowing, 0, floatIndex,
                    FIXED_RATE, BASE_CPI, new Actual365Fixed(), fixedSchedule, BusinessDayConvention.ModifiedFollowing,
                    new Period(3, TimeUnit.Months), ii, CPI.InterpolationType.Flat, Constants.NULL_REAL);

            final double[] floatFix = { 0.06255, 0.05975, 0.0637, 0.018425, 0.0073438, -1, -1 };
            final double[] cpiFix = { 211.4, 217.2, 211.4, 213.4, -2, -2 };
            for (int i = 0; i < floatSchedule.size(); i++) {
                if (floatSchedule.date(i).lt(evaluationDate)) {
                    floatIndex.addFixing(floatSchedule.date(i), floatFix[i], true);
                }
                if (swap.cpiLeg().get(i) instanceof final CPICoupon coupon
                        && coupon.fixingDate().lt(evaluationDate.sub(new Period(1, TimeUnit.Months)))) {
                    ii.addFixing(coupon.fixingDate(), cpiFix[i], true);
                }
            }
            swap.setPricingEngine(new DiscountingSwapEngine(nominalTS));
            return swap;
        }
    }

    private static Schedule schedule(final BusinessDayConvention convention) {
        return new MakeSchedule()
                .from(new Date(2, Month.October, 2007))
                .to(new Date(2, Month.October, 2052))
                .withTenor(new Period(6, TimeUnit.Months))
                .withCalendar(new UnitedKingdom())
                .withConvention(convention)
                .backwards()
                .schedule();
    }

    @Test
    public void consistency() {
        final CommonVars common = new CommonVars();
        final CPISwap swap = common.swap(true, schedule(BusinessDayConvention.Unadjusted));

        double inflationLegNPV = 0.0;
        for (int i = 0; i < swap.leg(0).size(); i++) {
            final CashFlow flow = swap.leg(0).get(i);
            if (flow.date().gt(common.evaluationDate)) {
                inflationLegNPV += flow.amount() * common.nominalTS.currentLink().discount(flow.date());
            }
            if (swap.cpiLeg().get(i) instanceof final CPICoupon coupon) {
                assertTight("coupon " + i, FIXED_RATE * (coupon.indexFixing() / BASE_CPI), coupon.rate(), 1e-8);
            }
        }
        assertTight("inflation leg", inflationLegNPV, swap.legNPV(0), 1e-5);
        assertEquals("stored value", 1.0, swap.NPV() / 4191797.54,
                IborCoupon.Settings.getInstance().usingAtParCoupons() ? 1e-5 : 3e-5);
    }

    @Test
    public void zciisconsistency() {
        final CommonVars common = new CommonVars();

        final double nominal = 1000000.0;
        final Date endDate = new Date(25, Month.November, 2059);
        final Calendar calendar = new UnitedKingdom();
        final BusinessDayConvention paymentConvention = BusinessDayConvention.ModifiedFollowing;
        final Period observationLag = new Period(2, TimeUnit.Months);
        final CPI.InterpolationType interpolation = CPI.InterpolationType.Flat;
        final double quote = 0.03714;
        final PricingEngine engine = new DiscountingSwapEngine(common.nominalTS);

        final ZeroCouponInflationSwap zciis = new ZeroCouponInflationSwap(ZeroCouponInflationSwap.Type.Payer, nominal,
                common.evaluationDate, endDate, calendar, paymentConvention,
                new ActualActual(ActualActual.Convention.ISDA), quote, common.ii, observationLag, interpolation);
        zciis.setPricingEngine(engine);
        assertTight("zero-coupon inflation swap", 0.0, zciis.NPV(), 1e-3);

        final Schedule oneDate = new Schedule(List.of(endDate), calendar, paymentConvention);
        final double baseCPI = CPI.laggedFixing(common.ii, common.evaluationDate, observationLag, interpolation);
        final CPISwap swap = new CPISwap(CPISwap.Type.Payer, nominal * Math.pow(1.0 + quote, 50), true, 0.0,
                new DayCounter(), oneDate, paymentConvention, 0, null, 0.0, baseCPI, new DayCounter(), oneDate,
                paymentConvention, observationLag, common.ii, interpolation, nominal);
        swap.setPricingEngine(engine);
        assertTight("CPI swap", 0.0, swap.NPV(), 1e-3);

        for (int i = 0; i < 2; i++) {
            assertTight("leg " + i, zciis.legNPV(i), swap.legNPV(i), 1e-3);
        }
    }

    @Test
    public void cpibondconsistency() {
        final CommonVars common = new CommonVars();
        final Schedule fixedSchedule = schedule(BusinessDayConvention.Unadjusted);
        final CPISwap swap = common.swap(false, fixedSchedule);

        final CPIBond bond = new CPIBond(1, 1000000.0, BASE_CPI, new Period(3, TimeUnit.Months), common.ii,
                CPI.InterpolationType.Flat, fixedSchedule, new double[] { FIXED_RATE }, new Actual365Fixed(),
                BusinessDayConvention.ModifiedFollowing);
        bond.setPricingEngine(new DiscountingBondEngine(common.nominalTS));

        assertTight(swap.legNPV(0), bond.NPV(), 1e-5);
    }

    /** A swap of one payment on each leg, neither of which has a basis point value. */
    private static CPISwap onePayment(final CommonVars common, final double nominal, final Date endDate) {
        final Calendar calendar = new UnitedKingdom();
        final BusinessDayConvention paymentConvention = BusinessDayConvention.ModifiedFollowing;
        final Period observationLag = new Period(2, TimeUnit.Months);
        final CPI.InterpolationType interpolation = CPI.InterpolationType.Flat;
        final Schedule oneDate = new Schedule(List.of(endDate), calendar, paymentConvention);
        final double baseCPI = CPI.laggedFixing(common.ii, common.evaluationDate, observationLag, interpolation);
        final CPISwap swap = new CPISwap(CPISwap.Type.Payer, nominal, true, 0.0, new DayCounter(), oneDate,
                paymentConvention, 0, null, 0.1, baseCPI, new DayCounter(), oneDate, paymentConvention,
                observationLag, common.ii, interpolation);
        swap.setPricingEngine(new DiscountingSwapEngine(common.nominalTS));
        return swap;
    }

    private static void assertNoFairRateAndSpread(final CPISwap swap) {
        assertEquals("result not available", assertThrows(LibraryException.class, swap::fairRate).getMessage());
        assertEquals("result not available", assertThrows(LibraryException.class, swap::fairSpread).getMessage());
    }

    @Test
    public void testZeroBpsFairRateAndSpread() {
        final CPISwap swap = onePayment(new CommonVars(), 0.0, new Date(25, Month.November, 2059));

        assertFalse(swap.isExpired());
        assertEquals(0.0, swap.legBPS(0), 0.0);
        assertEquals(0.0, swap.legBPS(1), 0.0);
        assertNoFairRateAndSpread(swap);
    }

    @Test
    public void testExpiredSwapFairRateAndSpread() {
        final Date endDate = new Date(25, Month.November, 2059);
        final CPISwap swap = onePayment(new CommonVars(), 1000000.0, endDate);
        new Settings().setEvaluationDate(endDate.add(new Period(1, TimeUnit.Years)));

        assertTrue(swap.isExpired());
        assertNoFairRateAndSpread(swap);
    }
}
