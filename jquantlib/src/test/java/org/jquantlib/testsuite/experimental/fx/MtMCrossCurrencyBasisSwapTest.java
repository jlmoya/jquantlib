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

/*
 Copyright (C) 2026 Kyrylo Protsenko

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

package org.jquantlib.testsuite.experimental.fx;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Asia.JPYCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.fx.DiscountingFxResetPricer;
import org.jquantlib.experimental.fx.DiscountingMtMCrossCurrencyBasisSwapEngine;
import org.jquantlib.experimental.fx.FxReset;
import org.jquantlib.experimental.fx.FxResetConvention;
import org.jquantlib.experimental.fx.FxResetCoupon;
import org.jquantlib.experimental.fx.FxResetNotionalExchange;
import org.jquantlib.experimental.fx.FxResetPricer;
import org.jquantlib.experimental.fx.MtMCrossCurrencyBasisSwap;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.JPYLibor;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyBasisSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.After;
import org.junit.Test;

/**
 * Port of {@code test-suite/mtmcrosscurrencybasisswap.cpp} (v1.44.1).
 */
public class MtMCrossCurrencyBasisSwapTest {

    private static final Currency EUR = new EURCurrency();
    private static final Currency USD = new USDCurrency();
    private static final Currency JPY = new JPYCurrency();
    private static final Period THREE_MONTHS = new Period(3, TimeUnit.Months);
    private static final double NOMINAL = 10000000.0;

    private final Settings settings = new Settings();
    private final Date savedEvaluationDate = settings.evaluationDate().clone();
    private final boolean savedEnforcing = settings.isEnforcesTodaysHistoricFixings();
    private final Calendar cal = new Target();

    @After
    public void restore() {
        settings.setEnforcesTodaysHistoricFixings(savedEnforcing);
        settings.setEvaluationDate(savedEvaluationDate);
        IndexManager.getInstance().clearHistories();
        ExchangeRateManager.getInstance().clear();
    }

    private static Handle<YieldTermStructure> flatCurve(final Date ref, final double r) {
        return new Handle<>(new FlatForward(ref, r, new Actual360()));
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static void addRate(final Currency source, final Currency target, final double rate, final Date d) {
        ExchangeRateManager.getInstance().add(new ExchangeRate(source, target, rate), d, d);
    }

    /** {@code QL_CHECK_CLOSE}, whose tolerance is in percent. */
    private static void close(final double expected, final double actual, final double percent) {
        assertTight(expected, actual, percent / 100.0 * Math.min(Math.abs(expected), Math.abs(actual)));
    }

    /** The base leg is paid. */
    private static MtMCrossCurrencyBasisSwap swap(final Schedule schedule, final double baseNominal,
            final Currency baseCurrency, final IborIndex baseIndex, final double baseSpread, final double quoteNominal,
            final Currency quoteCurrency, final IborIndex quoteIndex, final double quoteSpread,
            final boolean baseResets, final FxResetConvention convention) {
        return new MtMCrossCurrencyBasisSwap(MtMCrossCurrencyBasisSwap.Type.PayFxBaseCurrency, baseNominal,
                baseCurrency, schedule, baseIndex, baseSpread, 1.0, quoteNominal, quoteCurrency, schedule, quoteIndex,
                quoteSpread, 1.0, baseResets, convention.fixingDays(), convention.fixingCalendar());
    }

    private static List<FxResetCoupon> resetCoupons(final Leg leg) {
        return leg.stream().filter(FxResetCoupon.class::isInstance).map(FxResetCoupon.class::cast).toList();
    }

    private static List<FxResetNotionalExchange> resetExchanges(final Leg leg) {
        return leg.stream().filter(FxResetNotionalExchange.class::isInstance).map(FxResetNotionalExchange.class::cast)
                .toList();
    }

    /**
     * The market of 11 September 2018, which most cases use: dollars are the domestic currency, and one euro is worth
     * 1.10 of them.
     */
    private final class Market {

        private final Date today = new Date(11, Month.September, 2018);
        private final double spotFx = 1.10;
        private final Handle<YieldTermStructure> usdCurve;
        private final Handle<YieldTermStructure> eurCurve = flatCurve(today, 0.01);
        private final IborIndex usdIndex;
        private final IborIndex eurIndex = new Euribor(THREE_MONTHS, eurCurve);

        private Market() {
            this(0.02);
        }

        private Market(final double usdRate) {
            settings.setEvaluationDate(today);
            usdCurve = flatCurve(today, usdRate);
            usdIndex = new USDLibor(THREE_MONTHS, usdCurve);
        }

        private Schedule schedule(final Date start, final Period length, final DateGeneration.Rule rule) {
            return new Schedule(start, start.add(length), THREE_MONTHS, cal, BusinessDayConvention.ModifiedFollowing,
                    BusinessDayConvention.ModifiedFollowing, rule, false);
        }

        /** The dollar leg is the base leg, with a constant notional. */
        private MtMCrossCurrencyBasisSwap swap(final Schedule schedule, final double eurSpread) {
            return MtMCrossCurrencyBasisSwapTest.swap(schedule, NOMINAL, USD, usdIndex, 0.0, NOMINAL / spotFx, EUR,
                    eurIndex, eurSpread, false, new FxResetConvention());
        }

        private PricingEngine engine() {
            return engine(spotFx, new Date(), new Date());
        }

        private PricingEngine engine(final double fx, final Date npvDate, final Date fxSettlementDate) {
            return new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usdCurve, EUR, eurCurve, quote(fx), null,
                    new Date(), npvDate, fxSettlementDate);
        }

        private Date spotDate() {
            return cal.advance(today, new Period(2, TimeUnit.Days));
        }

        /** A single period of three months that started a month ago. */
        private Schedule periodInProgress() {
            return schedule(cal.advance(today, new Period(-1, TimeUnit.Months)), THREE_MONTHS,
                    DateGeneration.Rule.Forward);
        }

        private void addIndexFixings(final MtMCrossCurrencyBasisSwap swap, final double first, final double second) {
            for (int legNo = 0; legNo < 2; ++legNo) {
                for (final CashFlow cf : swap.leg(legNo)) {
                    if (cf instanceof final FloatingRateCoupon frc && frc.fixingDate().le(today)) {
                        frc.index().addFixing(frc.fixingDate(), legNo == 0 ? first : second, true);
                    }
                }
            }
        }
    }

    @Test
    public void testFairFxQuoteSpreadRepricesToZero() {
        final Market m = new Market();
        final Schedule sch = m.schedule(m.spotDate(), new Period(5, TimeUnit.Years), DateGeneration.Rule.Backward);
        final PricingEngine engine = m.engine();

        final MtMCrossCurrencyBasisSwap swap = m.swap(sch, 0.0);
        swap.setPricingEngine(engine);
        assertEquals("quote (EUR) leg should be resettable", 1, swap.resettingLegIndex());

        final MtMCrossCurrencyBasisSwap fair = m.swap(sch, swap.fairFxQuoteSpread());
        fair.setPricingEngine(engine);
        // C++ allows 0.01 on this notional of ten millions
        assertEquals(0.0, fair.NPV(), 1.0e-7);
    }

    @Test
    public void testRepricesToParOffHelperBootstrappedCurve() {
        final Date today = cal.adjust(new Date(6, Month.September, 2013));
        settings.setEvaluationDate(today);
        for (final boolean collateralInBase : new boolean[] {false, true}) {
            for (final boolean basisOnBase : new boolean[] {false, true}) {
                for (final boolean baseResets : new boolean[] {false, true}) {
                    checkRepricesToPar(today, collateralInBase, basisOnBase, baseResets);
                }
            }
        }
    }

    private void checkRepricesToPar(final Date today, final boolean collateralInBase, final boolean basisOnBase,
            final boolean baseResets) {
        final String flags = collateralInBase + " " + basisOnBase + " " + baseResets + " ";
        final Actual365Fixed dayCount = new Actual365Fixed();
        final BusinessDayConvention following = BusinessDayConvention.Following;
        final Handle<YieldTermStructure> eurForecast = new Handle<>(new FlatForward(today, 0.007, dayCount));
        final Handle<YieldTermStructure> usdForecast = new Handle<>(new FlatForward(today, 0.015, dayCount));
        final IborIndex eurIndex = new Euribor(THREE_MONTHS, eurForecast);
        final IborIndex usdIndex = new USDLibor(THREE_MONTHS, usdForecast);
        final int[] years = {1, 2, 5, 10, 30};
        final double[] basisPoints = {-14.5, -20.5, -26.5, -26.25, -20.50};

        final List<MtMCrossCurrencyBasisSwapRateHelper> helpers = new ArrayList<>();
        for (int i = 0; i < years.length; ++i) {
            helpers.add(new MtMCrossCurrencyBasisSwapRateHelper(quote(basisPoints[i] * 1.0e-4),
                    new Period(years[i], TimeUnit.Years), 2, cal, following, false, eurIndex, usdIndex,
                    collateralInBase ? eurForecast : usdForecast, collateralInBase, basisOnBase, baseResets, null, 0,
                    null, 2, cal));
        }
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> bootstrapped =
                new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class, today,
                        helpers.toArray(new RateHelper[0]), dayCount);
        bootstrapped.enableExtrapolation();
        final Handle<YieldTermStructure> resetting = new Handle<>(bootstrapped);
        final PricingEngine engine = new DiscountingMtMCrossCurrencyBasisSwapEngine(USD,
                collateralInBase ? resetting : usdForecast, EUR, collateralInBase ? eurForecast : resetting,
                quote(1.0));

        final Date settlement = cal.advance(today, new Period(2, TimeUnit.Days));
        for (int i = 0; i < years.length; ++i) {
            final Schedule schedule = new MakeSchedule().from(settlement)
                    .to(settlement.add(new Period(years[i], TimeUnit.Years))).withTenor(THREE_MONTHS)
                    .withCalendar(cal).withConvention(following).endOfMonth(false).backwards().schedule();
            final double basis = basisPoints[i] * 1.0e-4;
            final MtMCrossCurrencyBasisSwap swap = swap(schedule, 1.0, EUR, eurIndex, basisOnBase ? basis : 0.0, 1.0,
                    USD, usdIndex, basisOnBase ? 0.0 : basis, baseResets, new FxResetConvention(2, cal));
            swap.setPricingEngine(engine);
            assertEquals(flags + years[i] + "Y", 0.0, swap.NPV(), 1.0e-10);
        }

        for (int i = 0; i < years.length; ++i) {
            final MtMCrossCurrencyBasisSwapRateHelper helper = helpers.get(i);
            assertEquals(2, helper.fxResetFixingDays());
            assertTrue(Calendar.eq(cal, helper.fxResetFixingCalendar()));
            final MtMCrossCurrencyBasisSwap underlying = helper.swap();
            underlying.deepUpdate();
            final FxResetCoupon first = resetCoupons(underlying.resettingLeg()).get(0);
            assertEquals(cal.advance(first.fxResetValueDate(), -2, TimeUnit.Days), first.fxResetDate());
            assertEquals(flags + years[i] + "Y, fair spread", basisPoints[i] * 1.0e-4,
                    basisOnBase ? underlying.fairFxBaseSpread() : underlying.fairFxQuoteSpread(), 1.0e-10);
        }
    }

    @Test
    public void testFxResetObservationDatesAndProjection() {
        final Date today = new Date(1, Month.July, 2024);
        settings.setEvaluationDate(today);
        final Handle<YieldTermStructure> eurCurve = flatCurve(today, 0.01);
        final Handle<YieldTermStructure> usdCurve = flatCurve(today, 0.05);
        final Date start = new Date(8, Month.July, 2024);
        final Schedule sch = new Schedule(start, start.add(new Period(6, TimeUnit.Months)), THREE_MONTHS, cal,
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
        final FxResetConvention convention = new FxResetConvention(2,
                new JointCalendar(cal, new UnitedStates(UnitedStates.Market.SETTLEMENT)));

        final double spotFx = 1.10;
        final SimpleQuote spotQuote = new SimpleQuote(spotFx);
        final Handle<Quote> spotFxHandle = new Handle<>(spotQuote);
        final MtMCrossCurrencyBasisSwap swap = swap(sch, NOMINAL, EUR, new Euribor(THREE_MONTHS, eurCurve), 0.0,
                NOMINAL * spotFx, USD, new USDLibor(THREE_MONTHS, usdCurve), 0.0, false, convention);
        assertFalse(swap.fxResetFixingCalendar().empty());
        swap.setPricingEngine(
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usdCurve, EUR, eurCurve, spotFxHandle));
        final double automaticallyDatedNpv = swap.NPV();

        final List<FxResetCoupon> coupons = resetCoupons(swap.resettingLeg());
        final FxResetCoupon firstCoupon = coupons.get(0);
        final FxResetNotionalExchange firstExchange = resetExchanges(swap.resettingLeg()).get(0);
        assertEquals(new Date(3, Month.July, 2024), firstCoupon.fxResetDate());
        assertEquals(start, firstCoupon.fxResetValueDate());
        final Date spotFxSettleDate = convention.valueDate(today);
        assertEquals(new Date(3, Month.July, 2024), spotFxSettleDate);
        assertEquals(start, convention.valueDate(firstCoupon.fxResetDate()));
        assertNull(firstExchange.previousReset());
        assertNotNull(firstExchange.currentReset());
        assertEquals(firstCoupon.fxResetDate(), firstExchange.currentReset().fixingDate());
        assertEquals(firstCoupon.fxResetValueDate(), firstExchange.currentReset().valueDate());
        assertNull(firstCoupon.fxResetPricer());
        assertNull(firstExchange.fxResetPricer());

        final FxResetPricer pricer =
                new DiscountingFxResetPricer(EUR, USD, eurCurve, usdCurve, spotFxHandle, true, spotFxSettleDate);
        final YieldTermStructure eur = eurCurve.currentLink();
        final YieldTermStructure usd = usdCurve.currentLink();
        final double expectedForward = spotFx * usd.discount(spotFxSettleDate) / eur.discount(spotFxSettleDate)
                * eur.discount(start) / usd.discount(start);
        final double[] rates = swap.fxResetRates();
        final double[] notionals = swap.fxResetNotionals();
        assertEquals(coupons.size(), rates.length);
        assertEquals(coupons.size(), notionals.length);
        for (int i = 0; i < rates.length; ++i) {
            final double expectedRate = pricer.fxRate(coupons.get(i).fxReset());
            close(expectedRate, rates[i], 1.0e-10);
            close(NOMINAL * expectedRate, notionals[i], 1.0e-10);
        }
        close(expectedForward, rates[0], 1.0e-10);

        spotQuote.setValue(1.20);
        close(rates[0] * 1.20 / spotFx, swap.fxResetRates()[0], 1.0e-10);
        close(notionals[0] * 1.20 / spotFx, swap.fxResetNotionals()[0], 1.0e-10);
        spotQuote.setValue(spotFx);

        FxResetPricer.setFxResetPricer(swap.resettingLeg(), pricer);
        close(NOMINAL * expectedForward, firstCoupon.nominal(), 1.0e-10);

        // without a settlement date the engine takes the same one from the reset convention of the swap
        swap.setPricingEngine(new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usdCurve, EUR, eurCurve,
                quote(spotFx), null, new Date(), new Date(), spotFxSettleDate));
        assertTight(automaticallyDatedNpv, swap.NPV(), 1.0e-10 * NOMINAL);

        // the equivalent rate that settles on the reference date gives the same result
        final double referenceDateFx = spotFx * usd.discount(spotFxSettleDate) / eur.discount(spotFxSettleDate);
        swap.setPricingEngine(new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usdCurve, EUR, eurCurve,
                quote(referenceDateFx), null, new Date(), new Date(), today));
        assertTight(automaticallyDatedNpv, swap.NPV(), 1.0e-10 * NOMINAL);
    }

    @Test
    public void testResetFixingStateUsesEvaluationDate() {
        final Date today = new Date(1, Month.July, 2024);
        settings.setEvaluationDate(today);
        final Date spotDate = cal.advance(today, new Period(2, TimeUnit.Days));
        final double spotFx = 1.10;
        final DiscountingFxResetPricer pricer = new DiscountingFxResetPricer(EUR, USD, flatCurve(spotDate, 0.01),
                flatCurve(spotDate, 0.05), quote(spotFx), true, spotDate);
        final FxReset reset = new FxReset(today, spotDate);

        // the fixing of today is before the reference date of the curves, but it is forecast until it is published
        close(spotFx, pricer.fxRate(reset), 1.0e-12);

        addRate(EUR, USD, 1.25, today);
        close(1.25, pricer.fxRate(reset), 1.0e-12);

        ExchangeRateManager.getInstance().clear();
        settings.setEnforcesTodaysHistoricFixings(true);
        assertThrows(LibraryException.class, () -> pricer.fxRate(reset));
    }

    @Test
    public void testFxResetCouponUpdates() {
        final Date today = new Date(1, Month.July, 2024);
        settings.setEvaluationDate(today);
        final RelinkableHandle<YieldTermStructure> forecastCurve = new RelinkableHandle<>();
        forecastCurve.linkTo(new FlatForward(today, 0.01, new Actual360()));
        final Date start = cal.advance(today, new Period(2, TimeUnit.Days));
        final Schedule schedule = new Schedule(start, start.add(THREE_MONTHS), THREE_MONTHS, cal,
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
        final Leg leg = new IborLeg(schedule, new Euribor(THREE_MONTHS, forecastCurve)).withNotionals(1.0).Leg();
        final FloatingRateCoupon underlying = (FloatingRateCoupon) leg.get(0);

        final FxResetCoupon coupon = new FxResetCoupon(underlying, 1000000.0, new FxReset(start, start));
        final SimpleQuote spotQuote = new SimpleQuote(1.10);
        coupon.setFxResetPricer(new DiscountingFxResetPricer(USD, EUR, forecastCurve, forecastCurve,
                new Handle<Quote>(spotQuote), false));
        coupon.forwardFirstNotificationOnly();

        coupon.amount();
        final Flag flag = new Flag();
        coupon.addObserver(flag);
        spotQuote.setValue(1.11);
        assertTrue(flag.isUp());

        flag.lower();
        coupon.amount();
        forecastCurve.linkTo(new FlatForward(today, 0.02, new Actual360()));
        assertTrue(flag.isUp());

        coupon.rate();
        underlying.rate();
        assertTrue(coupon.isCalculated());
        assertTrue(underlying.isCalculated());
        coupon.deepUpdate();
        assertFalse(coupon.isCalculated());
        assertFalse(underlying.isCalculated());
    }

    @Test
    public void testKnownFxResetBeforeAccrualStart() {
        final Date today = new Date(5, Month.July, 2024);
        settings.setEvaluationDate(today);
        final Handle<YieldTermStructure> eurCurve = flatCurve(today, 0.01);
        final Handle<YieldTermStructure> usdCurve = flatCurve(today, 0.05);
        final IborIndex eurIndex = new Euribor(THREE_MONTHS, eurCurve);
        final IborIndex usdIndex = new USDLibor(THREE_MONTHS, usdCurve);

        final Date start = new Date(8, Month.July, 2024);
        final Schedule sch = new Schedule(start, start.add(new Period(6, TimeUnit.Months)), THREE_MONTHS, cal,
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
        final FxResetConvention convention = new FxResetConvention(2,
                new JointCalendar(cal, new UnitedStates(UnitedStates.Market.SETTLEMENT)));
        final Date fxFixingDate = new Date(3, Month.July, 2024);
        final double fixedFx = 1.25;
        addRate(EUR, USD, fixedFx, fxFixingDate);
        if (eurIndex.fixingDate(start).lt(today)) {
            eurIndex.addFixing(eurIndex.fixingDate(start), 0.01);
        }
        if (usdIndex.fixingDate(start).lt(today)) {
            usdIndex.addFixing(usdIndex.fixingDate(start), 0.05);
        }

        final MtMCrossCurrencyBasisSwap swap = swap(sch, NOMINAL, EUR, eurIndex, 0.0, NOMINAL * 1.10, USD, usdIndex,
                0.0, false, convention);
        swap.setPricingEngine(
                new DiscountingMtMCrossCurrencyBasisSwapEngine(USD, usdCurve, EUR, eurCurve, quote(1.10)));
        swap.NPV();

        final FxResetCoupon firstCoupon = resetCoupons(swap.resettingLeg()).get(0);
        assertEquals(fxFixingDate, firstCoupon.fxResetDate());
        assertEquals(start, firstCoupon.fxResetValueDate());
        FxResetPricer.setFxResetPricer(swap.resettingLeg(),
                new DiscountingFxResetPricer(EUR, USD, eurCurve, usdCurve, quote(1.10), true));
        close(NOMINAL * fixedFx, firstCoupon.nominal(), 1.0e-10);
    }

    @Test
    public void testResettableLegCashFlowsMatchLegResults() {
        final Market m = new Market();
        final Schedule sch = m.schedule(m.spotDate(), new Period(5, TimeUnit.Years), DateGeneration.Rule.Backward);
        final MtMCrossCurrencyBasisSwap swap = m.swap(sch, 10.0e-4);
        assertTrue(swap.fxResetFixingCalendar().empty());
        swap.setPricingEngine(m.engine());

        final double legNpv = swap.inCcyLegNPV(swap.resettingLegIndex());
        final Leg leg = swap.leg(swap.resettingLegIndex());
        FxResetPricer.setFxResetPricer(leg,
                new DiscountingFxResetPricer(USD, EUR, m.usdCurve, m.eurCurve, quote(m.spotFx), false));

        final YieldTermStructure usd = m.usdCurve.currentLink();
        final YieldTermStructure eur = m.eurCurve.currentLink();
        double npv = 0.0;
        for (final CashFlow cf : leg) {
            npv += cf.amount() * eur.discount(cf.date());
        }
        final List<FxResetCoupon> coupons = resetCoupons(leg);
        for (final FxResetCoupon coupon : coupons) {
            final Date reset = coupon.fxResetDate();
            close(NOMINAL * (1.0 / m.spotFx) * usd.discount(reset) / eur.discount(reset), coupon.nominal(), 1.0e-8);
        }
        final int exchangeCount = resetExchanges(leg).size();
        assertEquals("unexpected cash-flow type on the resettable leg", leg.size(), coupons.size() + exchangeCount);
        assertEquals(coupons.size() + 1, exchangeCount);
        assertTight(legNpv, npv, 1.0e-8 * NOMINAL);
    }

    @Test
    public void testSameDayResetUsesSpot() {
        final Market m = new Market();
        final MtMCrossCurrencyBasisSwap swap =
                m.swap(m.schedule(m.today, THREE_MONTHS, DateGeneration.Rule.Forward), 0.0);
        m.addIndexFixings(swap, 0.02, 0.01);
        swap.setPricingEngine(m.engine());
        swap.NPV();
        // the reset is made today, at the spot rate
        close(1.0 / m.spotFx, swap.fxResetRates()[0], 1.0e-10);
    }

    @Test
    public void testFxSettlementAndNpvDateConsistency() {
        final Market m = new Market(0.03);
        final Schedule sch = m.schedule(m.spotDate(), new Period(2, TimeUnit.Years), DateGeneration.Rule.Forward);
        final YieldTermStructure usd = m.usdCurve.currentLink();
        final YieldTermStructure eur = m.eurCurve.currentLink();

        final MtMCrossCurrencyBasisSwap referenceSwap = m.swap(sch, 15.0e-4);
        referenceSwap.setPricingEngine(m.engine());
        final double referenceNpv = referenceSwap.NPV();

        final Date fxSettlementDate = cal.advance(m.today, new Period(6, TimeUnit.Months));
        final double settlementFx = m.spotFx * eur.discount(fxSettlementDate) / usd.discount(fxSettlementDate);
        final MtMCrossCurrencyBasisSwap settlementSwap = m.swap(sch, 15.0e-4);
        settlementSwap.setPricingEngine(m.engine(settlementFx, new Date(), fxSettlementDate));
        final double tolerance = 1.0e-10 * NOMINAL;
        assertTight(referenceNpv, settlementSwap.NPV(), tolerance);

        final Date npvDate = cal.advance(m.today, new Period(9, TimeUnit.Months));
        final MtMCrossCurrencyBasisSwap forwardNpvSwap = m.swap(sch, 15.0e-4);
        forwardNpvSwap.setPricingEngine(m.engine(m.spotFx, npvDate, new Date()));
        final double domesticNpvDateDiscount = usd.discount(npvDate);
        assertTight(referenceNpv, forwardNpvSwap.NPV() * domesticNpvDateDiscount, tolerance);
        close(domesticNpvDateDiscount, forwardNpvSwap.npvDateDiscount(), 1.0e-10);
    }

    @Test
    public void testSeasonedResetPeriodNeedsExchangeRate() {
        final Market m = new Market();
        final Schedule sch = m.schedule(new Date(11, Month.August, 2018), new Period(6, TimeUnit.Months),
                DateGeneration.Rule.Forward);
        final MtMCrossCurrencyBasisSwap swap = swap(sch, NOMINAL, USD, m.usdIndex, 0.0, NOMINAL / m.spotFx, EUR,
                m.eurIndex, 0.0, true, new FxResetConvention());
        swap.setPricingEngine(m.engine());
        assertThrows(LibraryException.class, swap::NPV);
    }

    @Test
    public void testSeasonedTriangulatedResetMatchesConstantNotional() {
        final Market m = new Market();
        final Schedule sch = m.periodInProgress();
        final double eurBasis = 25 * 1.0e-4;
        final double realisedFx = 0.92; // euros per dollar at the past reset, deliberately not 1/1.10
        final MtMCrossCurrencyBasisSwap mtm = m.swap(sch, eurBasis);
        m.addIndexFixings(mtm, 0.021, 0.012);
        final double usdGbp = 0.80;
        for (final FxResetCoupon coupon : resetCoupons(mtm.resettingLeg())) {
            final Date reset = coupon.accrualStartDate();
            if (reset.le(m.today)) {
                addRate(USD, new GBPCurrency(), usdGbp, reset);
                addRate(new GBPCurrency(), EUR, realisedFx / usdGbp, reset);
            }
        }
        mtm.setPricingEngine(m.engine());

        final ConstNotionalCrossCurrencyBasisSwap ref = new ConstNotionalCrossCurrencyBasisSwap(NOMINAL, USD, sch,
                m.usdIndex, 0.0, 1.0, NOMINAL * realisedFx, EUR, sch, m.eurIndex, eurBasis, 1.0);
        ref.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(USD, m.usdCurve, EUR, m.eurCurve,
                quote(m.spotFx)));
        assertTight(ref.NPV(), mtm.NPV(), 1.0e-6 * NOMINAL);
    }

    @Test
    public void testSeasonedEurUsdMarketExchangeRate() {
        final Market m = new Market();
        final Schedule sch = m.periodInProgress();
        final double basis = 20 * 1.0e-4; // on the euro leg, which has a constant notional
        final double marketFx = 1.10; // dollars per euro
        final double realizedUsdNotional = NOMINAL * marketFx;
        final MtMCrossCurrencyBasisSwap mtm = swap(sch, NOMINAL, EUR, m.eurIndex, basis, realizedUsdNotional, USD,
                m.usdIndex, 0.0, false, new FxResetConvention());
        m.addIndexFixings(mtm, 0.011, 0.021);
        for (final FxResetCoupon coupon : resetCoupons(mtm.resettingLeg())) {
            if (coupon.accrualStartDate().le(m.today)) {
                addRate(EUR, USD, marketFx, coupon.accrualStartDate());
            }
        }
        mtm.setPricingEngine(m.engine());

        final ConstNotionalCrossCurrencyBasisSwap ref = new ConstNotionalCrossCurrencyBasisSwap(NOMINAL, EUR, sch,
                m.eurIndex, basis, 1.0, realizedUsdNotional, USD, sch, m.usdIndex, 0.0, 1.0);
        ref.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(USD, m.usdCurve, EUR, m.eurCurve,
                quote(marketFx)));
        assertTight(ref.NPV(), mtm.NPV(), 1.0e-6 * realizedUsdNotional);
    }

    @Test
    public void testSeasonedUsdJpyMarketExchangeRate() {
        final Market m = new Market();
        final Handle<YieldTermStructure> jpyCurve = flatCurve(m.today, 0.001);
        final IborIndex jpyIndex = new JPYLibor(THREE_MONTHS, jpyCurve);
        final Schedule sch = m.periodInProgress();
        final double jpyNotional = 1500000000.0;
        final double basis = 15 * 1.0e-4; // on the yen leg, which has a constant notional
        final double marketFx = 150.0; // yens per dollar
        final double realizedUsdNotional = jpyNotional / marketFx;
        final MtMCrossCurrencyBasisSwap mtm = swap(sch, realizedUsdNotional, USD, m.usdIndex, 0.0, jpyNotional, JPY,
                jpyIndex, basis, true, new FxResetConvention());
        m.addIndexFixings(mtm, 0.021, 0.0005);
        for (final FxResetCoupon coupon : resetCoupons(mtm.resettingLeg())) {
            if (coupon.accrualStartDate().le(m.today)) {
                addRate(USD, JPY, marketFx, coupon.accrualStartDate());
            }
        }
        mtm.setPricingEngine(new DiscountingMtMCrossCurrencyBasisSwapEngine(JPY, jpyCurve, USD, m.usdCurve,
                quote(marketFx)));

        final ConstNotionalCrossCurrencyBasisSwap ref = new ConstNotionalCrossCurrencyBasisSwap(realizedUsdNotional,
                USD, sch, m.usdIndex, 0.0, 1.0, jpyNotional, JPY, sch, jpyIndex, basis, 1.0);
        ref.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(JPY, jpyCurve, USD, m.usdCurve,
                quote(marketFx)));
        assertTight(ref.NPV(), mtm.NPV(), 1.0e-6 * jpyNotional);
    }

    @Test
    public void testSeasonedOvernightLegsMatchConstantNotional() {
        final Market m = new Market();
        final OvernightIndex usdIndex = new Sofr(m.usdCurve);
        final OvernightIndex eurIndex = new Estr(m.eurCurve);
        final Schedule sch = m.periodInProgress();
        final Date start = sch.startDate();
        final double eurBasis = 25 * 1.0e-4;
        final double realisedFx = 0.92; // euros per dollar at the past reset
        for (final OvernightIndex index : List.of(usdIndex, eurIndex)) {
            for (Date d = start; d.lt(m.today); d = d.add(1)) {
                if (index.fixingCalendar().isBusinessDay(d)) {
                    index.addFixing(d, index == usdIndex ? 0.021 : 0.012, true);
                }
            }
        }
        addRate(USD, EUR, realisedFx, start);

        final MtMCrossCurrencyBasisSwap mtm = swap(sch, NOMINAL, USD, usdIndex, 0.0, NOMINAL / m.spotFx, EUR, eurIndex,
                eurBasis, false, new FxResetConvention());
        mtm.setPricingEngine(m.engine());
        final ConstNotionalCrossCurrencyBasisSwap ref = new ConstNotionalCrossCurrencyBasisSwap(NOMINAL, USD, sch,
                usdIndex, 0.0, 1.0, NOMINAL * realisedFx, EUR, sch, eurIndex, eurBasis, 1.0);
        ref.setPricingEngine(new DiscountingConstNotionalCrossCurrencySwapEngine(USD, m.usdCurve, EUR, m.eurCurve,
                quote(m.spotFx)));
        assertTight(ref.NPV(), mtm.NPV(), 1.0e-6 * NOMINAL);

        // only the overnight fixings known so far count for the accrued amount
        final FxResetCoupon mtmCoupon = resetCoupons(mtm.resettingLeg()).get(0);
        final Coupon refCoupon =
                ref.leg(1).stream().filter(Coupon.class::isInstance).map(Coupon.class::cast).findFirst().orElseThrow();
        FxResetPricer.setFxResetPricer(mtm.resettingLeg(),
                new DiscountingFxResetPricer(USD, EUR, m.usdCurve, m.eurCurve, quote(m.spotFx), false));
        close(refCoupon.nominal(), mtmCoupon.nominal(), 1.0e-8);
        close(refCoupon.accruedAmount(m.today), mtmCoupon.accruedAmount(m.today), 1.0e-8);
        close(refCoupon.amount(), mtmCoupon.amount(), 1.0e-8);
    }

    @Test
    public void testResetExchangePaymentDates() {
        final Market m = new Market();
        // the dates of this schedule are not adjusted, and some fall on a weekend
        final Date start = new Date(15, Month.September, 2018); // a Saturday
        final Date end = start.add(new Period(1, TimeUnit.Years));
        final BusinessDayConvention preceding = BusinessDayConvention.Preceding;
        final Schedule sch = new Schedule(start, end, THREE_MONTHS, cal, BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Forward, false);
        final MtMCrossCurrencyBasisSwap swap = new MtMCrossCurrencyBasisSwap(
                MtMCrossCurrencyBasisSwap.Type.PayFxBaseCurrency, NOMINAL, USD, sch, m.usdIndex, 0.0, 1.0,
                NOMINAL / m.spotFx, EUR, sch, m.eurIndex, 0.0, 1.0, false, 0, new Calendar(), 2, 2, preceding,
                preceding);
        swap.setPricingEngine(m.engine());
        swap.NPV();

        final List<FxResetNotionalExchange> exchanges = resetExchanges(swap.resettingLeg());
        final List<FxResetCoupon> coupons = resetCoupons(swap.resettingLeg());
        assertEquals(coupons.size() + 1, exchanges.size());
        assertEquals(cal.adjust(start, preceding), exchanges.getFirst().date());
        assertEquals(cal.adjust(end, preceding), exchanges.getLast().date());
        for (final FxResetNotionalExchange exchange : exchanges.subList(1, exchanges.size() - 1)) {
            assertNotNull(exchange.currentReset());
            assertEquals(exchange.currentReset().valueDate(), exchange.date());
        }

        final List<CashFlow> constantExchanges =
                swap.constantLeg().stream().filter(SimpleCashFlow.class::isInstance).toList();
        assertEquals(2, constantExchanges.size());
        assertEquals(exchanges.getFirst().date(), constantExchanges.getFirst().date());
        assertEquals(exchanges.getLast().date(), constantExchanges.getLast().date());
        assertNotEquals(exchanges.getLast().date(), coupons.getLast().date());
    }
}
