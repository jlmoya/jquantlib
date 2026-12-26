/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.CHFCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.currencies.Europe.TRYCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.GBPLibor;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyBasisSwap;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyFixedVsFloatingSwap;
import org.jquantlib.instruments.ConstNotionalCrossCurrencySwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.Switzerland;
import org.jquantlib.time.calendars.Turkey;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of the C++ {@code test-suite} files {@code constnotionalcrosscurrencyswap.cpp},
 * {@code constnotionalcrosscurrencybasisswap.cpp} and {@code constnotionalcrosscurrencyfixedvsfloatingswap.cpp}, with
 * their curves, expected values and tolerances.
 */
public class ConstNotionalCrossCurrencySwapPricingTest {

    // pairs of date and discount factor

    private static final String CHF_DISCOUNT = """
            2018-09-11 1.0  2018-09-14 0.99998  2018-09-20 0.99975
            2018-09-27 0.99945  2018-10-04 0.99910  2018-10-15 0.99855
            2018-11-13 0.99700  2018-12-13 0.99540  2019-01-14 0.99360
            2019-02-13 0.99190  2019-03-13 0.99030  2019-06-13 0.98430
            2019-09-13 0.97800  2020-03-13 0.96500  2020-09-14 0.95200
            2021-09-13 0.92700  2022-09-13 0.90300  2023-09-13 0.88000
            2025-09-15 0.83600  2028-09-13 0.77300  2030-09-13 0.73400
            2033-09-13 0.67800  2038-09-13 0.59600  2043-09-14 0.52800
            2048-09-14 0.46800  2058-09-13 0.36700  2068-09-13 0.29700
            """;

    private static final String USD_DISCOUNT = """
            2018-09-11 1  2018-09-14 0.99994666951096  2018-09-20 0.999627719221066
            2018-09-27 0.999254084816959  2018-10-04 0.998837020905631  2018-10-15 0.998176132423265
            2018-11-13 0.99644587210048  2018-12-13 0.994644668243218  2019-01-14 0.992596634984033
            2019-02-13 0.990636503861861  2019-03-13 0.988809127958345  2019-06-13 0.982417991680868
            2019-09-13 0.975723193871552  2020-03-13 0.96219213956104  2020-09-14 0.948588232418325
            2021-09-13 0.92279636773464  2022-09-13 0.898345201557914  2023-09-13 0.874715322269088
            2025-09-15 0.828658611114833  2028-09-13 0.763030152740947  2030-09-13 0.722238847877756
            2033-09-13 0.664460629674362  2038-09-13 0.580288693473926  2043-09-14 0.510857007600479
            2048-09-14 0.44941525649436  2058-09-13 0.352389176933952  2068-09-13 0.28183300653329
            """;

    private static final String USD_PROJECTION = """
            2018-09-11 1  2018-12-13 0.994134145990132  2018-12-19 0.993695776146116
            2019-03-20 0.987047992958673  2019-06-19 0.980016364694049  2019-09-18 0.972708376777628
            2019-12-18 0.965277162951128  2020-03-18 0.957799302363697  2020-09-14 0.943264331984248
            2021-09-13 0.914816470778467  2022-09-13 0.88764714641623  2023-09-13 0.861475671008934
            2024-09-13 0.835944798717806  2025-09-15 0.810833947617338  2026-09-14 0.78631849267276
            2027-09-13 0.762267648509673  2028-09-13 0.738613627359076  2029-09-13 0.715502378943932
            2030-09-13 0.693380472578176  2033-09-13 0.631097994110912  2038-09-13 0.540797634630251
            2043-09-14 0.465599237331079  2048-09-14 0.402119473746341  2058-09-13 0.303129773289934
            2068-09-13 0.23210070222569
            """;

    private static final String GBP_DISCOUNT = """
            2018-09-11 1  2018-09-14 0.99994666951096  2018-09-20 0.999627719221066
            2018-09-27 0.999254084816959  2018-10-04 0.998837020905631  2018-10-15 0.998176132423265
            2018-11-13 0.99644587210048  2018-12-13 0.994644668243218  2019-01-14 0.992596634984033
            2019-02-13 0.990636503861861  2019-03-13 0.988809127958345  2019-06-13 0.982417991680868
            2019-09-13 0.975723193871552  2020-03-13 0.96219213956104  2020-09-14 0.948588232418325
            2021-09-13 0.92279636773464  2022-09-13 0.898345201557914  2023-09-13 0.874715322269088
            2025-09-15 0.828658611114833  2028-09-13 0.763030152740947  2030-09-13 0.722238847877756
            2033-09-13 0.664460629674362  2038-09-13 0.580288693473926  2043-09-14 0.510857007600479
            2048-09-14 0.44941525649436  2058-09-13 0.352389176933952  2068-09-13 0.28183300653329
            """;

    private static final String GBP_PROJECTION = """
            2018-09-11 1  2018-12-13 0.994134145990132  2018-12-19 0.993695776146116
            2019-03-20 0.987047992958673  2019-06-19 0.980016364694049  2019-09-18 0.972708376777628
            2019-12-18 0.965277162951128  2020-03-18 0.957799302363697  2020-09-14 0.943264331984248
            2021-09-13 0.914816470778467  2022-09-13 0.88764714641623  2023-09-13 0.861475671008934
            2024-09-13 0.835944798717806  2025-09-15 0.810833947617338  2026-09-14 0.78631849267276
            2027-09-13 0.762267648509673  2028-09-13 0.738613627359076  2029-09-13 0.715502378943932
            2030-09-13 0.693380472578176  2033-09-13 0.631097994110912  2038-09-13 0.540797634630251
            2043-09-14 0.465599237331079  2048-09-14 0.402119473746341  2058-09-13 0.303129773289934
            2068-09-13 0.23210070222569
            """;

    private static final String TRY_DISCOUNT = """
            2018-09-11 1  2018-10-15 0.979316826759248  2018-11-13 0.959997676372812
            2018-12-13 0.939987819768341  2019-01-14 0.917879348095857  2019-02-13 0.897309447005875
            2019-03-13 0.878377243062539  2019-09-13 0.76374502801031  2020-09-14 0.595566112318217
            2021-09-13 0.483132147134316  2022-09-13 0.402466076327945  2023-09-13 0.345531820837392
            2024-09-13 0.298070398810781  2025-09-13 0.264039803303106  2026-09-13 0.237813130821584
            2027-09-13 0.216456097559999  2028-09-13 0.200289181912326  2033-09-13 0.122659501286113
            """;

    private static final double TOLERANCE = 0.01;

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final Calendar unitedStates = new UnitedStates(UnitedStates.Market.SETTLEMENT);
    private final boolean usingAtParCoupons = IborCoupon.Settings.getInstance().usingAtParCoupons();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(11, 9, 2018));
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static Handle<YieldTermStructure> curve(final String data) {
        final String[] f = data.strip().split("\\s+");
        final Date[] dates = new Date[f.length / 2];
        final double[] dfs = new double[f.length / 2];
        for (int i = 0; i < dates.length; ++i) {
            final String[] p = f[2 * i].split("-");
            dates[i] = new Date(Integer.parseInt(p[2]), Integer.parseInt(p[1]), Integer.parseInt(p[0]));
            dfs[i] = Double.parseDouble(f[2 * i + 1]);
        }
        return new Handle<YieldTermStructure>(
                new InterpolatedDiscountCurve<LogLinear>(LogLinear.class, dates, dfs, new Actual365Fixed()));
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static DiscountingConstNotionalCrossCurrencySwapEngine engine(final Currency foreign,
            final String foreignCurve, final double spotFx) {
        return new DiscountingConstNotionalCrossCurrencySwapEngine(new USDCurrency(), curve(USD_DISCOUNT), foreign,
                curve(foreignCurve), new Handle<Quote>(new SimpleQuote(spotFx)));
    }

    /** @param fx units of the leg's currency for one unit of the domestic currency */
    private static void checkLeg(final ConstNotionalCrossCurrencySwap swap, final int leg, final double npv,
            final double bps, final double fx) {
        assertEquals("Leg " + leg + " NPV", npv, swap.legNPV(leg), TOLERANCE);
        assertEquals("Leg " + leg + " BPS", bps, swap.legBPS(leg), TOLERANCE);
        assertEquals("Leg " + leg + " inCcyNPV", npv * fx, swap.inCcyLegNPV(leg), TOLERANCE * fx);
        assertEquals("Leg " + leg + " inCcyBPS", bps * fx, swap.inCcyLegBPS(leg), TOLERANCE * fx);
    }

    //
    // constnotionalcrosscurrencyswap.cpp
    //

    private static Schedule schedule(final Calendar calendar, final int tenorInMonths,
            final BusinessDayConvention convention, final DateGeneration.Rule rule) {
        final Date today = new Settings().evaluationDate().clone();
        return new Schedule(calendar.advance(today, 2, TimeUnit.Days), calendar.advance(today, years(5)),
                tenorInMonths == 12 ? years(1) : months(tenorInMonths), calendar, convention, convention, rule, false);
    }

    /** Adds the exchange of the notionals at the first date of the schedule and at the last payment. */
    private static Leg withNotionalExchanges(final Leg leg, final double nominal, final Date start) {
        final Date end = leg.get(leg.size() - 1).date();
        leg.add(0, new SimpleCashFlow(-nominal, start));
        leg.add(new SimpleCashFlow(nominal, end));
        return leg;
    }

    private static Leg fixedLeg(final Schedule schedule, final double nominal, final double rate,
            final Calendar calendar, final Date start) {
        return withNotionalExchanges(new FixedRateLeg(schedule, new Actual365Fixed()).withNotionals(nominal)
                .withCouponRates(rate).withPaymentAdjustment(BusinessDayConvention.Following)
                .withPaymentCalendar(calendar).Leg(), nominal, start);
    }

    private static Leg iborLeg(final Schedule schedule, final double nominal, final IborIndex index,
            final Calendar calendar, final Date start) {
        return withNotionalExchanges(new IborLeg(schedule, index).withNotionals(nominal)
                .withPaymentAdjustment(BusinessDayConvention.Following).withPaymentCalendar(calendar).Leg(), nominal,
                start);
    }

    @Test
    public void testFixFixXCCYSwapPricing() {
        QL.info("Test fix/fix cross-currency swap pricing against known results...");

        final double nominal = 125000000;
        final double spotFx = 1.22;
        final Calendar calendar = new JointCalendar(unitedStates, new Switzerland());
        final Schedule schedule = schedule(calendar, 3, BusinessDayConvention.Following,
                DateGeneration.Rule.Forward);
        final Date start = calendar.adjust(schedule.date(0), BusinessDayConvention.Following);
        final ConstNotionalCrossCurrencySwap swap = new ConstNotionalCrossCurrencySwap(
                fixedLeg(schedule, nominal, 0.0575, calendar, start), new USDCurrency(),
                fixedLeg(schedule, nominal * spotFx, 0.0201, calendar, start), new CHFCurrency());
        swap.setPricingEngine(engine(new CHFCurrency(), CHF_DISCOUNT, 1.0 / spotFx));

        assertEquals("NPV", -21108172.67, swap.NPV(), TOLERANCE);
        checkLeg(swap, 0, -17892458.36, -58317.61, 1.0);
        checkLeg(swap, 1, -3215714.30, 58542.62, spotFx);
    }

    @Test
    public void testFloatFixXCCYSwapPricing() {
        QL.info("Test float/fix cross-currency swap pricing against known results...");

        final double nominal = 10000000;
        final double spotFx = 6.4304;
        final Calendar calendar = new JointCalendar(unitedStates, new UnitedKingdom(), new Turkey());
        final Schedule fixedSchedule = schedule(calendar, 12, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward);
        final Schedule floatSchedule = schedule(calendar, 3, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward);
        final ConstNotionalCrossCurrencySwap swap = new ConstNotionalCrossCurrencySwap(
                fixedLeg(fixedSchedule, nominal * spotFx, 0.249, calendar,
                        calendar.adjust(fixedSchedule.date(0), BusinessDayConvention.ModifiedFollowing)),
                new TRYCurrency(),
                iborLeg(floatSchedule, nominal, new USDLibor(months(3), curve(USD_PROJECTION)), calendar,
                        calendar.adjust(floatSchedule.date(0), BusinessDayConvention.ModifiedFollowing)),
                new USDCurrency());
        swap.setPricingEngine(engine(new TRYCurrency(), TRY_DISCOUNT, 1.0 / spotFx));

        assertEquals("NPV", usingAtParCoupons ? 218961.99 : 218981.99, swap.NPV(), TOLERANCE);
        checkLeg(swap, 0, 77054.99, -2591.34, spotFx);
        checkLeg(swap, 1, usingAtParCoupons ? 141906.99 : 141926.99, 4730.19, 1.0);
    }

    @Test
    public void testFloatFloatXCCYSwapPricing() {
        QL.info("Test float/float cross-currency swap pricing against known results...");

        final double nominal = 125000000;
        final double spotFx = 1.35;
        final Calendar calendar = new JointCalendar(unitedStates, new UnitedKingdom());
        final Schedule schedule = schedule(calendar, 3, BusinessDayConvention.Following,
                DateGeneration.Rule.Forward);
        final Date start = calendar.adjust(schedule.date(0));
        final ConstNotionalCrossCurrencySwap swap = new ConstNotionalCrossCurrencySwap(
                iborLeg(schedule, nominal, new USDLibor(months(3), curve(USD_PROJECTION)), calendar, start),
                new USDCurrency(),
                iborLeg(schedule, nominal * spotFx, new GBPLibor(months(3), curve(GBP_PROJECTION)), calendar, start),
                new GBPCurrency());
        swap.setPricingEngine(engine(new GBPCurrency(), GBP_DISCOUNT, 1.0 / spotFx));

        assertEquals("NPV", 0.0, swap.NPV(), TOLERANCE);
        final double npv = usingAtParCoupons ? 1773829.64 : 1773772.22;
        checkLeg(swap, 0, -npv, -59127.58, 1.0);
        checkLeg(swap, 1, npv, 58317.61, spotFx);
    }

    //
    // constnotionalcrosscurrencybasisswap.cpp
    //

    /** A schedule of five years from two days after the evaluation date. */
    private static Schedule fiveYears(final Calendar calendar, final Period tenor) {
        final Date start = calendar.advance(calendar.adjust(new Settings().evaluationDate()), 2, TimeUnit.Days);
        return new Schedule(start, start.add(years(5)), tenor, calendar, BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Backward, false);
    }

    @Test
    public void testBasisXCCYSwapPricing() {
        QL.info("Test cross-currency basis-swap pricing against known results...");

        final double nominal = 10000000.0;
        final double spotFx = 1.0;
        final Schedule schedule = fiveYears(new JointCalendar(unitedStates, new UnitedKingdom()), months(3));
        final ConstNotionalCrossCurrencyBasisSwap swap = new ConstNotionalCrossCurrencyBasisSwap(nominal,
                new GBPCurrency(), schedule, new GBPLibor(months(3), curve(GBP_PROJECTION)), 0.0, 1.0,
                nominal * spotFx, new USDCurrency(), schedule, new USDLibor(months(3), curve(USD_PROJECTION)), 0.0,
                1.0);
        swap.setPricingEngine(engine(new GBPCurrency(), GBP_DISCOUNT, spotFx));

        assertTight("NPV", 0.0, swap.NPV(), TOLERANCE);
        assertTight("Leg 0 BPS", -4670.170509677384, swap.legBPS(0), TOLERANCE);
    }

    @Test
    public void testBasisONXCCYSwapPricing() {
        QL.info("Test cross-currency overnight-index basis-swap pricing against known results...");

        final double nominal = 10000000.0;
        final double spotFx = 1.0;
        final Schedule schedule = fiveYears(new JointCalendar(unitedStates, new UnitedKingdom()), months(3));
        final ConstNotionalCrossCurrencyBasisSwap swap = new ConstNotionalCrossCurrencyBasisSwap(nominal,
                new GBPCurrency(), schedule, new Sonia(curve(GBP_PROJECTION)), 0.0, 1.0, nominal * spotFx,
                new USDCurrency(), schedule, new Sofr(curve(USD_PROJECTION)), 0.0, 1.0,
                /* payPaymentLag */ 0, /* recPaymentLag */ 0,
                /* payCompoundSpread */ false, /* payLookbackDays */ 0, /* payObservationShift */ false,
                /* payLockoutDays */ 3, /* payAveragingMethod */ RateAveraging.Type.Compound,
                /* recCompoundSpread */ false, /* recLookbackDays */ 0, /* recObservationShift */ false,
                /* recLockoutDays */ 2, /* recAveragingMethod */ RateAveraging.Type.Compound,
                /* telescopicValueDates */ false);
        swap.setPricingEngine(engine(new GBPCurrency(), GBP_DISCOUNT, spotFx));

        assertEquals("NPV", 0.26367734931409, swap.NPV(), TOLERANCE);
        assertTight("Leg 0 BPS", -4670.170509677384, swap.legBPS(0), TOLERANCE);
    }

    //
    // constnotionalcrosscurrencyfixedvsfloatingswap.cpp
    //

    @Test
    public void testFixFloatXCCYSwapPricing() {
        QL.info("Test cross-currency fix/float swap pricing against known results...");

        final double nominal = 10000000.0;
        final double spotFx = 6.4304;
        final Calendar calendar = new JointCalendar(unitedStates, new UnitedKingdom(), new Turkey());
        final ConstNotionalCrossCurrencyFixedVsFloatingSwap swap = new ConstNotionalCrossCurrencyFixedVsFloatingSwap(
                VanillaSwap.Type.Payer, nominal * spotFx, new TRYCurrency(), fiveYears(calendar, years(1)), 0.249,
                new Actual360(), BusinessDayConvention.Following, 0, calendar, nominal, new USDCurrency(),
                fiveYears(calendar, months(3)), new USDLibor(months(3), curve(USD_PROJECTION)), 0.0,
                BusinessDayConvention.Following, 0, calendar);
        swap.setPricingEngine(engine(new TRYCurrency(), TRY_DISCOUNT, 1.0 / spotFx));

        assertEquals("NPV", usingAtParCoupons ? 129777.91 : 129767.99, swap.NPV(), TOLERANCE);
        checkLeg(swap, 0, -12286.45, -2628.39, spotFx);
        checkLeg(swap, 1, usingAtParCoupons ? 142064.36 : 142054.44, 4735.03, 1.0);
        assertEquals("Fair Fixed Rate", usingAtParCoupons ? 0.253937551076 : 0.253937173908, swap.fairRate(), 1e-10);
        assertEquals("Fair Spread", usingAtParCoupons ? -0.002740802104 : -0.002740592739, swap.fairSpread(), 1e-10);
    }
}
