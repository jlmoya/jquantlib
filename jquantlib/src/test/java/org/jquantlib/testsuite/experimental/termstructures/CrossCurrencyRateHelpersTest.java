/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.termstructures;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborCouponPricer;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.StubIborCoupon;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.fx.DiscountingMtMCrossCurrencyBasisSwapEngine;
import org.jquantlib.experimental.fx.FxResetCoupon;
import org.jquantlib.experimental.fx.MtMCrossCurrencyBasisSwap;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Bkbm2M;
import org.jquantlib.indexes.ibor.Bkbm3M;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.NewZealand;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of {@code test-suite/crosscurrencyratehelpers.cpp} v1.44.1 (30 test cases).
 *
 * <p>The curves are also compared with those of C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/crosscurrency_probe.cpp}.
 */
public class CrossCurrencyRateHelpersTest {

    private static final double BASIS_POINT = 1.0e-4;
    private static final double FX_SPOT = 1.25;
    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/crosscurrency");
    private static final Period THREE_MONTHS = new Period(3, TimeUnit.Months);
    private static final Period ONE_YEAR = new Period(1, TimeUnit.Years);
    private static final double TIGHT_TOL = 1.0e-12;
    private static final double LOOSE_TOL = 5.0e-4;

    private final boolean savedAtPar = IborCoupon.Settings.getInstance().usingAtParCoupons();
    private Date savedEvalDate;

    @Before
    public void setUp() {
        savedEvalDate = new Settings().evaluationDate().clone();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedEvalDate);
        setAtPar(savedAtPar);
        ExchangeRateManager.getInstance().clear();
    }

    private static void setAtPar(final boolean atPar) {
        if (atPar) {
            IborCoupon.Settings.getInstance().createAtParCoupons();
        } else {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
    }

    private static final class XccyTestDatum {
        final int n;
        final TimeUnit units;
        final double basis;

        XccyTestDatum(final int n, final TimeUnit units, final double basis) {
            this.n = n;
            this.units = units;
            this.basis = basis;
        }
    }

    private static final class CommonVars {
        final int curveSettlementDays = 0;
        final int instrumentSettlementDays = 2;
        final BusinessDayConvention businessConvention = BusinessDayConvention.Following;
        final Calendar calendar = new Target();
        final Actual365Fixed dayCount = new Actual365Fixed();
        final boolean endOfMonth = false;

        final Date today;
        final Date instrumentSettlementDt;
        final Date curveSettlementDt;

        final IborIndex baseCcyIdx;
        final IborIndex quoteCcyIdx;
        final IborIndex baseOvernightIndex;
        final IborIndex quoteOvernightIndex;

        final RelinkableHandle<YieldTermStructure> baseCcyIdxHandle =
                new RelinkableHandle<YieldTermStructure>();
        final RelinkableHandle<YieldTermStructure> quoteCcyIdxHandle =
                new RelinkableHandle<YieldTermStructure>();

        final List<XccyTestDatum> basisData;

        CommonVars() {
            today = calendar.adjust(new Date(6, Month.September, 2013));
            new Settings().setEvaluationDate(today);

            instrumentSettlementDt =
                    calendar.advance(today, instrumentSettlementDays, TimeUnit.Days);
            curveSettlementDt =
                    calendar.advance(today, curveSettlementDays, TimeUnit.Days);

            baseCcyIdxHandle.linkTo(new FlatForward(curveSettlementDt, 0.007, dayCount));
            quoteCcyIdxHandle.linkTo(new FlatForward(curveSettlementDt, 0.015, dayCount));

            baseCcyIdx = new Euribor3M(baseCcyIdxHandle);
            quoteCcyIdx = new USDLibor(new Period(3, TimeUnit.Months), quoteCcyIdxHandle);
            baseOvernightIndex = new Eonia(baseCcyIdxHandle);
            quoteOvernightIndex = new Sofr(quoteCcyIdxHandle);

            basisData = new ArrayList<>();
            basisData.add(new XccyTestDatum( 1, TimeUnit.Years,  -14.5));
            basisData.add(new XccyTestDatum(18, TimeUnit.Months, -18.5));
            basisData.add(new XccyTestDatum( 2, TimeUnit.Years,  -20.5));
            basisData.add(new XccyTestDatum( 3, TimeUnit.Years,  -23.75));
            basisData.add(new XccyTestDatum( 4, TimeUnit.Years,  -25.5));
            basisData.add(new XccyTestDatum( 5, TimeUnit.Years,  -26.5));
            basisData.add(new XccyTestDatum( 7, TimeUnit.Years,  -26.75));
            basisData.add(new XccyTestDatum(10, TimeUnit.Years,  -26.25));
            basisData.add(new XccyTestDatum(15, TimeUnit.Years,  -24.75));
            basisData.add(new XccyTestDatum(20, TimeUnit.Years,  -23.25));
            basisData.add(new XccyTestDatum(30, TimeUnit.Years,  -20.50));
        }

        RateHelper constantNotionalXccyRateHelper(
                final XccyTestDatum q,
                final Handle<YieldTermStructure> collateralHandle,
                final boolean isFxBaseCurrencyCollateralCurrency,
                final boolean isBasisOnFxBaseCurrencyLeg) {
            final Handle<Quote> qh =
                    new Handle<Quote>(new SimpleQuote(q.basis * BASIS_POINT));
            final Period tenor = new Period(q.n, q.units);
            return new ConstNotionalCrossCurrencyBasisSwapRateHelper(
                    qh, tenor, instrumentSettlementDays, calendar, businessConvention,
                    endOfMonth, baseCcyIdx, quoteCcyIdx, collateralHandle,
                    isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg);
        }

        List<RateHelper> buildConstantNotionalXccyRateHelpers(
                final List<XccyTestDatum> data,
                final Handle<YieldTermStructure> collateralHandle,
                final boolean isFxBaseCurrencyCollateralCurrency,
                final boolean isBasisOnFxBaseCurrencyLeg) {
            final List<RateHelper> out = new ArrayList<>(data.size());
            for (final XccyTestDatum d : data) {
                out.add(constantNotionalXccyRateHelper(
                        d, collateralHandle, isFxBaseCurrencyCollateralCurrency,
                        isBasisOnFxBaseCurrencyLeg));
            }
            return out;
        }

        /** One leg of the proxy swap that must price to par, as a swap of its own. */
        Swap buildXccyBasisSwapLeg(final XccyTestDatum q, final IborIndex index, final double notional,
                final boolean withBasis, final boolean payer) {
            final Schedule schedule = new MakeSchedule().from(instrumentSettlementDt)
                    .to(instrumentSettlementDt.add(new Period(q.n, q.units))).withTenor(index.tenor())
                    .withCalendar(calendar).withConvention(businessConvention).endOfMonth(endOfMonth).backwards()
                    .schedule();
            final Leg leg = new IborLeg(schedule, index).withNotionals(notional)
                    .withSpreads(withBasis ? q.basis * BASIS_POINT : 0.0).Leg();
            final CashFlows cf = CashFlows.getInstance();
            leg.add(new SimpleCashFlow(-notional, cf.startDate(leg)));
            leg.add(new SimpleCashFlow(notional, cf.maturityDate(leg)));
            return new Swap(List.of(leg), new boolean[] { payer });
        }

        RateHelper resettingXccyRateHelper(
                final XccyTestDatum q,
                final Handle<YieldTermStructure> collateralHandle,
                final boolean isFxBaseCurrencyCollateralCurrency,
                final boolean isBasisOnFxBaseCurrencyLeg,
                final boolean isFxBaseCurrencyLegResettable,
                final Frequency paymentFrequency,
                final int paymentLag,
                final boolean useOvernightIndex,
                final Frequency quoteCcyPaymentFrequency) {
            final Handle<Quote> qh =
                    new Handle<Quote>(new SimpleQuote(q.basis * BASIS_POINT));
            final Period tenor = new Period(q.n, q.units);
            final IborIndex baseIndex = useOvernightIndex ? baseOvernightIndex : baseCcyIdx;
            final IborIndex quoteIndex = useOvernightIndex ? quoteOvernightIndex : quoteCcyIdx;
            return new MtMCrossCurrencyBasisSwapRateHelper(
                    qh, tenor, instrumentSettlementDays, calendar, businessConvention,
                    endOfMonth, baseIndex, quoteIndex, collateralHandle,
                    isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg,
                    isFxBaseCurrencyLegResettable, paymentFrequency, paymentLag, quoteCcyPaymentFrequency);
        }

        List<RateHelper> buildResettingXccyRateHelpers(
                final List<XccyTestDatum> data,
                final Handle<YieldTermStructure> collateralHandle,
                final boolean isFxBaseCurrencyCollateralCurrency,
                final boolean isBasisOnFxBaseCurrencyLeg,
                final boolean isFxBaseCurrencyLegResettable,
                final Frequency paymentFrequency,
                final int paymentLag,
                final boolean useOvernightIndex,
                final Frequency quoteCcyPaymentFrequency) {
            final List<RateHelper> out = new ArrayList<>(data.size());
            for (final XccyTestDatum d : data) {
                out.add(resettingXccyRateHelper(
                        d, collateralHandle, isFxBaseCurrencyCollateralCurrency,
                        isBasisOnFxBaseCurrencyLeg, isFxBaseCurrencyLegResettable,
                        paymentFrequency, paymentLag, useOvernightIndex, quoteCcyPaymentFrequency));
            }
            return out;
        }
    }

    /** The zero rates of C++ at the maturities of the helpers. */
    private static double[] expectedZeros(final String name, final String points, final String key) {
        final JSONArray rows = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray(points);
        final double[] zeros = new double[rows.length()];
        for (int i = 0; i < zeros.length; i++) {
            zeros[i] = rows.getJSONObject(i).getDouble(key);
        }
        return zeros;
    }

    private static YieldTermStructure buildBootstrap(
            final CommonVars vars,
            final List<RateHelper> instruments) {
        final RateHelper[] arr = instruments.toArray(new RateHelper[0]);
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve =
                new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                        Discount.class, LogLinear.class, IterativeBootstrap.class,
                        vars.curveSettlementDt, arr, vars.dayCount);
        curve.enableExtrapolation();
        return curve;
    }

    private static double zeroAtMaturity(
            final YieldTermStructure curve,
            final RateHelper helper,
            final org.jquantlib.daycounters.DayCounter dc) {
        final Date mat = helper.maturityDate();
        final InterestRate ir = curve.zeroRate(mat, dc, Compounding.Continuous);
        return ir.rate();
    }

    private void runConstNotionalCase(
            final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg,
            final String referenceCase) {
        final CommonVars vars = new CommonVars();
        final Handle<YieldTermStructure> collateralHandle =
                isFxBaseCurrencyCollateralCurrency ? vars.baseCcyIdxHandle : vars.quoteCcyIdxHandle;
        final List<RateHelper> instruments = vars.buildConstantNotionalXccyRateHelpers(
                vars.basisData, collateralHandle,
                isFxBaseCurrencyCollateralCurrency, isBasisOnFxBaseCurrencyLeg);
        final YieldTermStructure curve = buildBootstrap(vars, instruments);

        final DiscountingSwapEngine collateralEngine = new DiscountingSwapEngine(collateralHandle);
        final DiscountingSwapEngine foreignEngine = new DiscountingSwapEngine(new Handle<YieldTermStructure>(curve));
        final double[] expectedZeros = expectedZeros(referenceCase, "curve_points", "zero_continuous");
        assertEquals("number of helpers", expectedZeros.length, instruments.size());
        for (int i = 0; i < instruments.size(); i++) {
            final XccyTestDatum datum = vars.basisData.get(i);
            final String what = datum.n + " " + datum.units;
            assertEquals("zero rate at " + what, expectedZeros[i],
                    zeroAtMaturity(curve, instruments.get(i), vars.dayCount), TIGHT_TOL);

            final Swap baseLeg = vars.buildXccyBasisSwapLeg(datum, vars.baseCcyIdx, 1.0,
                    isBasisOnFxBaseCurrencyLeg, false);
            final Swap quoteLeg = vars.buildXccyBasisSwapLeg(datum, vars.quoteCcyIdx, FX_SPOT,
                    !isBasisOnFxBaseCurrencyLeg, true);
            baseLeg.setPricingEngine(isFxBaseCurrencyCollateralCurrency ? collateralEngine : foreignEngine);
            quoteLeg.setPricingEngine(isFxBaseCurrencyCollateralCurrency ? foreignEngine : collateralEngine);
            assertEquals("NPV of the par swap at " + what, 0.0, FX_SPOT * baseLeg.NPV() + quoteLeg.NPV(), TIGHT_TOL);
        }
    }

    /** @param referenceCase null if C++ has no reference for these terms */
    private void runResettingCase(
            final String referenceCase,
            final boolean isFxBaseCurrencyCollateralCurrency,
            final boolean isBasisOnFxBaseCurrencyLeg,
            final boolean isFxBaseCurrencyLegResettable,
            final Frequency paymentFrequency,
            final int paymentLag,
            final boolean useOvernightIndex,
            final Frequency quoteCcyPaymentFrequency) {
        final CommonVars vars = new CommonVars();
        final Handle<YieldTermStructure> collateralHandle =
                isFxBaseCurrencyCollateralCurrency ? vars.baseCcyIdxHandle : vars.quoteCcyIdxHandle;

        final List<RateHelper> resettingInstruments = vars.buildResettingXccyRateHelpers(
                vars.basisData, collateralHandle, isFxBaseCurrencyCollateralCurrency,
                isBasisOnFxBaseCurrencyLeg, isFxBaseCurrencyLegResettable,
                paymentFrequency, paymentLag, useOvernightIndex, quoteCcyPaymentFrequency);

        final List<RateHelper> constNotionalInstruments = vars.buildConstantNotionalXccyRateHelpers(
                vars.basisData, collateralHandle, isFxBaseCurrencyCollateralCurrency,
                isBasisOnFxBaseCurrencyLeg);

        final YieldTermStructure resettingCurve = buildBootstrap(vars, resettingInstruments);
        final YieldTermStructure constNotionalCurve = buildBootstrap(vars, constNotionalInstruments);

        final double[] expectedZeros =
                referenceCase == null ? null : expectedZeros(referenceCase, "zero_pairs", "zero_resetting");
        for (int i = 0; i < resettingInstruments.size(); i++) {
            final double zR = zeroAtMaturity(resettingCurve, resettingInstruments.get(i), vars.dayCount);
            final double zC = zeroAtMaturity(constNotionalCurve, resettingInstruments.get(i), vars.dayCount);
            assertTrue("too large difference between resetting and constant notional curve at i=" + i
                            + ": zR=" + zR + ", zC=" + zC,
                    Math.abs(zR - zC) <= LOOSE_TOL);
            if (expectedZeros != null) {
                assertEquals("zero rate of the resetting curve at i=" + i, expectedZeros[i], zR, TIGHT_TOL);
            }
        }
    }

    /** The curves bootstrapped on two sets of payment frequencies must agree. */
    private static void checkSameCurve(
            final Frequency firstFrequency, final Frequency firstQuoteFrequency,
            final Frequency secondFrequency, final Frequency secondQuoteFrequency) {
        final CommonVars vars = new CommonVars();
        final Handle<YieldTermStructure> collateralHandle = vars.quoteCcyIdxHandle;
        final List<RateHelper> first = vars.buildResettingXccyRateHelpers(vars.basisData, collateralHandle,
                false, true, false, firstFrequency, 0, false, firstQuoteFrequency);
        final List<RateHelper> second = vars.buildResettingXccyRateHelpers(vars.basisData, collateralHandle,
                false, true, false, secondFrequency, 0, false, secondQuoteFrequency);
        final YieldTermStructure firstCurve = buildBootstrap(vars, first);
        final YieldTermStructure secondCurve = buildBootstrap(vars, second);
        for (int i = 0; i < first.size(); i++) {
            assertEquals("zero rate at helper #" + i,
                    zeroAtMaturity(firstCurve, first.get(i), vars.dayCount),
                    zeroAtMaturity(secondCurve, first.get(i), vars.dayCount), TIGHT_TOL);
        }
    }

    /**
     * Bootstraps a curve on five fixed-vs-floating helpers and prices the corresponding swaps on it: the legs are
     * built here, one by one, and must net to zero.
     */
    private static void checkFixedVsFloatingSwapsPriceToPar(final boolean collateralOnFixedLeg, final int paymentLag) {
        final Date today = new Date(20, Month.March, 2030);
        new Settings().setEvaluationDate(today);

        final Actual365Fixed a365f = new Actual365Fixed();
        final Handle<YieldTermStructure> usdCollat =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.02, a365f));
        final Handle<YieldTermStructure> eurFwd =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.017, a365f));
        final IborIndex euribor3m = new Euribor3M(eurFwd);

        final int fixingDays = 5;
        final Calendar cal = new Target();
        final BusinessDayConvention bdc = BusinessDayConvention.Following;
        final boolean endOfMonth = true;
        final Frequency fixedFreq = Frequency.Annual;
        final Thirty360 fixedDC = new Thirty360(Thirty360.Convention.BondBasis);

        final int[] years = { 5, 7, 10, 15, 20 };
        final double[] quotes = { 0.018, 0.019, 0.022, 0.024, 0.028 };

        final RateHelper[] helpers = new RateHelper[years.length];
        for (int i = 0; i < years.length; i++) {
            helpers[i] = new ConstNotionalCrossCurrencySwapRateHelper(
                    new Handle<Quote>(new SimpleQuote(quotes[i])), new Period(years[i], TimeUnit.Years), fixingDays,
                    cal, bdc, endOfMonth, fixedFreq, fixedDC, euribor3m, usdCollat, collateralOnFixedLeg, paymentLag);
        }

        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve =
                new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(
                        Discount.class, LogLinear.class, IterativeBootstrap.class, today, helpers, a365f);
        curve.enableExtrapolation();
        final Handle<YieldTermStructure> curveHandle = new Handle<YieldTermStructure>(curve);

        final DiscountingSwapEngine fixedEngine =
                new DiscountingSwapEngine(collateralOnFixedLeg ? usdCollat : curveHandle);
        final DiscountingSwapEngine floatEngine =
                new DiscountingSwapEngine(collateralOnFixedLeg ? curveHandle : usdCollat);

        for (int i = 0; i < years.length; i++) {
            final Date settlement = cal.advance(today, fixingDays, TimeUnit.Days);
            final Date maturity = cal.advance(settlement, new Period(years[i], TimeUnit.Years), bdc, endOfMonth);

            final Schedule fixedSched = new Schedule(settlement, maturity, new Period(fixedFreq), cal, bdc, bdc,
                    DateGeneration.Rule.Forward, endOfMonth);
            final Schedule floatSched = new Schedule(settlement, maturity, euribor3m.tenor(),
                    cal, bdc, bdc, DateGeneration.Rule.Forward, false);

            final Leg fixedLeg = new FixedRateLeg(fixedSched, fixedDC).withNotionals(1.0).withCouponRates(quotes[i])
                    .withPaymentLag(paymentLag).withPaymentAdjustment(bdc).withPaymentCalendar(cal).Leg();
            final Leg floatLeg = new IborLeg(floatSched, euribor3m).withNotionals(1.0).withSpreads(0.0)
                    .withPaymentLag(paymentLag).withPaymentAdjustment(bdc).withPaymentCalendar(cal).Leg();

            final CashFlows cf = CashFlows.getInstance();
            final Date initialPaymentDate = cf.startDate(fixedLeg);
            final Date finalPaymentDate = cf.maturityDate(fixedLeg);
            for (final Leg leg : List.of(fixedLeg, floatLeg)) {
                leg.add(0, new SimpleCashFlow(-1.0, initialPaymentDate));
                leg.add(new SimpleCashFlow(1.0, finalPaymentDate));
            }

            final Swap fixedProxy = new Swap(List.of(fixedLeg), new boolean[] { true });
            final Swap floatProxy = new Swap(List.of(floatLeg), new boolean[] { false });
            fixedProxy.setPricingEngine(fixedEngine);
            floatProxy.setPricingEngine(floatEngine);

            // C++ checks an NPV of zero with this tolerance, on unit notionals
            assertEquals(years[i] + "Y swap", 0.0, fixedProxy.NPV() + floatProxy.NPV(), 1.0e-10);
        }
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Test
    public void testConstNotionalBasisSwapsWithCollateralInQuoteAndBasisInBaseCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalBasisSwapsWithCollateralInQuoteAndBasisInBaseCcy :::::");
        runConstNotionalCase(false, true, "constNotional_collat_quote_basis_base");
    }

    @Test
    public void testConstNotionalBasisSwapsWithCollateralInBaseAndBasisInQuoteCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalBasisSwapsWithCollateralInBaseAndBasisInQuoteCcy :::::");
        runConstNotionalCase(true, false, "constNotional_collat_base_basis_quote");
    }

    @Test
    public void testConstNotionalBasisSwapsWithCollateralAndBasisInBaseCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalBasisSwapsWithCollateralAndBasisInBaseCcy :::::");
        runConstNotionalCase(true, true, "constNotional_collat_base_basis_base");
    }

    @Test
    public void testConstNotionalBasisSwapsWithCollateralAndBasisInQuoteCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalBasisSwapsWithCollateralAndBasisInQuoteCcy :::::");
        runConstNotionalCase(false, false, "constNotional_collat_quote_basis_quote");
    }

    @Test
    public void testResettingBasisSwapsWithCollateralInQuoteAndBasisInBaseCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithCollateralInQuoteAndBasisInBaseCcy :::::");
        runResettingCase("resetting_collat_quote_basis_base", false, true, false, null, 0, false, null);
    }

    @Test
    public void testResettingBasisSwapsWithCollateralInBaseAndBasisInQuoteCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithCollateralInBaseAndBasisInQuoteCcy :::::");
        runResettingCase("resetting_collat_base_basis_quote", true, false, true, null, 0, false, null);
    }

    @Test
    public void testResettingBasisSwapsWithCollateralAndBasisInBaseCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithCollateralAndBasisInBaseCcy :::::");
        runResettingCase("resetting_collat_base_basis_base", true, true, true, null, 0, false, null);
    }

    @Test
    public void testResettingBasisSwapsWithCollateralAndBasisInQuoteCcy() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithCollateralAndBasisInQuoteCcy :::::");
        runResettingCase("resetting_collat_quote_basis_quote", false, false, false, null, 0, false, null);
    }

    @Test
    public void testResettingBasisSwapsWithArbitraryFreq() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithArbitraryFreq :::::");
        runResettingCase("resetting_arbitraryFreq", false, true, false, Frequency.Weekly, 0, false, null);
    }

    @Test
    public void testResettingBasisSwapsWithAsymmetricFrequencies() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithAsymmetricFrequencies :::::");
        runResettingCase(null, false, true, false, Frequency.Semiannual, 0, false, Frequency.Quarterly);
    }

    @Test
    public void testResettingBasisSwapsTreatNoFrequencyAsUnset() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsTreatNoFrequencyAsUnset :::::");
        checkSameCurve(null, null, Frequency.NoFrequency, Frequency.NoFrequency);
    }

    @Test
    public void testResettingBasisSwapsQuoteFrequencyDefaultsToBase() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsQuoteFrequencyDefaultsToBase :::::");
        checkSameCurve(Frequency.Semiannual, null, Frequency.Semiannual, Frequency.Semiannual);
    }

    @Test
    public void testResettingBasisSwapsWithPaymentLag() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithPaymentLag :::::");
        runResettingCase("resetting_paymentLag", false, true, false, null, 2, false, null);
    }

    @Test
    public void testResettingBasisSwapsWithOvernightIndex() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithOvernightIndex :::::");
        runResettingCase("resetting_overnightIndex", false, true, false, Frequency.Quarterly, 0, true, null);
    }

    @Test
    public void testResettingBasisSwapsWithOvernightIndexException() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testResettingBasisSwapsWithOvernightIndexException :::::");
        try {
            runResettingCase(null, false, true, false, null, 0, true, null);
            fail("expected an exception (overnight index requires payment frequency)");
        } catch (LibraryException expected) {
            // ok
        }
    }

    @Test
    public void testExceptionWhenInstrumentTenorShorterThanIndexFrequency() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testExceptionWhenInstrumentTenorShorterThanIndexFrequency :::::");
        final CommonVars vars = new CommonVars();
        final List<XccyTestDatum> data = new ArrayList<>();
        data.add(new XccyTestDatum(1, TimeUnit.Months, 10.0));
        final Handle<YieldTermStructure> collateralHandle =
                new Handle<YieldTermStructure>();
        try {
            vars.buildConstantNotionalXccyRateHelpers(data, collateralHandle, true, true);
            fail("expected an exception (1M tenor < 3M Euribor frequency)");
        } catch (LibraryException expected) {
            // ok
        }
    }

    @Test
    public void testConstNotionalCrossCurrencySwapRateHelperRelinking() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalCrossCurrencySwapRateHelperRelinking :::::");

        final Date savedToday = new Settings().evaluationDate().clone();
        try {
            final Date today = new Date(15, Month.January, 2026);
            new Settings().setEvaluationDate(today);

            final Actual365Fixed a365f = new Actual365Fixed();
            final Actual360 a360 = new Actual360();

            final RelinkableHandle<YieldTermStructure> usdCollat =
                    new RelinkableHandle<YieldTermStructure>();
            usdCollat.linkTo(new FlatForward(today, 0.02, a365f));

            final Handle<YieldTermStructure> eurFwd =
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.017, a365f));

            final IborIndex euribor3m = new Euribor3M(eurFwd);
            final Handle<Quote> q = new Handle<Quote>(new SimpleQuote(0.018));

            final ConstNotionalCrossCurrencySwapRateHelper h =
                    new ConstNotionalCrossCurrencySwapRateHelper(
                            q, new Period(5, TimeUnit.Years), 2, new Target(),
                            BusinessDayConvention.Following, true,
                            Frequency.Annual,
                            new Thirty360(Thirty360.Convention.BondBasis),
                            euribor3m, usdCollat, true);

            final RelinkableHandle<YieldTermStructure> bootstrapCurve =
                    new RelinkableHandle<YieldTermStructure>();
            bootstrapCurve.linkTo(new FlatForward(today, 0.02, a360));
            h.setTermStructure(bootstrapCurve.currentLink());

            final double oldQuote = h.impliedQuote();

            usdCollat.linkTo(new FlatForward(today, 0.03, a365f));
            final double newQuote = h.impliedQuote();

            assertTrue("oldQuote must be finite", !Double.isNaN(oldQuote) && !Double.isInfinite(oldQuote));
            assertTrue("newQuote must be finite", !Double.isNaN(newQuote) && !Double.isInfinite(newQuote));
            assertNotEquals("implied quote must react to collateral relink",
                    oldQuote, newQuote, 0.0);
        } finally {
            new Settings().setEvaluationDate(savedToday);
        }
    }

    @Test
    public void testConstNotionalHelperCollateralOnFixedLeg() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalHelperCollateralOnFixedLeg :::::");
        checkFixedVsFloatingSwapsPriceToPar(true, 0);
    }

    @Test
    public void testConstNotionalHelperCollateralOnFloatingLeg() {
        QL.info("::::: CrossCurrencyRateHelpersTest::"
                + "testConstNotionalHelperCollateralOnFloatingLeg :::::");
        checkFixedVsFloatingSwapsPriceToPar(false, 5);
    }

    /** The first Ibor coupon of a leg, also under the FX resets of the other swap. */
    private static IborCoupon firstIborCoupon(final Leg leg) {
        for (final CashFlow cf : leg) {
            if (cf instanceof final IborCoupon coupon) {
                return coupon;
            }
            if (cf instanceof final FxResetCoupon reset && reset.underlying() instanceof final IborCoupon coupon) {
                return coupon;
            }
        }
        return null;
    }

    private static void checkIndexedCouponMode(final Swap swap, final boolean expectedIndexed) {
        int checkedLegs = 0;
        for (int i = 0; i < 2; i++) {
            final IborCoupon coupon = firstIborCoupon(swap.leg(i));
            if (coupon != null) {
                ++checkedLegs;
                assertEquals(expectedIndexed, ((IborCouponPricer) coupon.pricer()).useIndexedCoupon());
            }
        }
        assertTrue(checkedLegs > 0);
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static Handle<YieldTermStructure> flat(final Date today, final double rate,
            final org.jquantlib.daycounters.DayCounter dc) {
        return new Handle<YieldTermStructure>(new FlatForward(today, rate, dc));
    }

    private static void checkCouponModes(final Boolean useIndexedCoupons, final boolean expectedIndexed) {
        final CommonVars vars = new CommonVars();
        final Handle<YieldTermStructure> collateral = vars.quoteCcyIdxHandle;
        final Period tenor = new Period(2, TimeUnit.Years);
        checkIndexedCouponMode(new ConstNotionalCrossCurrencyBasisSwapRateHelper(quote(-20.0 * BASIS_POINT), tenor,
                vars.instrumentSettlementDays, vars.calendar, vars.businessConvention, vars.endOfMonth,
                vars.baseCcyIdx, vars.quoteCcyIdx, collateral, false, true, Frequency.Semiannual, 0,
                Frequency.Semiannual, useIndexedCoupons).swap(), expectedIndexed);
        checkIndexedCouponMode(new MtMCrossCurrencyBasisSwapRateHelper(quote(-20.0 * BASIS_POINT), tenor,
                vars.instrumentSettlementDays, vars.calendar, vars.businessConvention, vars.endOfMonth,
                vars.baseCcyIdx, vars.quoteCcyIdx, collateral, false, true, false, Frequency.Semiannual, 0,
                Frequency.Semiannual, 0, new Calendar(), useIndexedCoupons).swap(), expectedIndexed);
        checkIndexedCouponMode(new ConstNotionalCrossCurrencySwapRateHelper(quote(0.01), tenor,
                vars.instrumentSettlementDays, vars.calendar, vars.businessConvention, vars.endOfMonth,
                Frequency.Annual, new Thirty360(Thirty360.Convention.BondBasis), vars.quoteCcyIdx, collateral, false,
                0, useIndexedCoupons).swap(), expectedIndexed);
    }

    @Test
    public void testIndexedCouponOverrides() {
        setAtPar(true);
        checkCouponModes(true, true);
        setAtPar(false);
        checkCouponModes(false, false);
        setAtPar(true);
        checkCouponModes(null, false);
        setAtPar(false);
        checkCouponModes(null, true);
    }

    private static List<FxResetCoupon> resetCoupons(final Leg leg) {
        return leg.stream().filter(FxResetCoupon.class::isInstance).map(FxResetCoupon.class::cast).toList();
    }

    @Test
    public void testMtMHelperMatchesStandaloneWithAsymmetricFxHolidays() {
        final Date today = new Date(3, Month.July, 2024);
        new Settings().setEvaluationDate(today);

        final Calendar legCalendar = new Target();
        final Calendar fxCalendar = new JointCalendar(new Target(),
                new UnitedStates(UnitedStates.Market.SETTLEMENT), JointCalendar.JointCalendarRule.JoinHolidays);
        final int settlementDays = 3;
        final int fixingDays = 2;
        final int paymentLag = 2;
        final BusinessDayConvention following = BusinessDayConvention.Following;
        final Date start = legCalendar.advance(today, settlementDays, TimeUnit.Days);
        assertEquals(new Date(8, Month.July, 2024), start);
        assertEquals(today, fxCalendar.advance(start, -fixingDays, TimeUnit.Days));
        // a TARGET business day but a US holiday: the FX calendar drives the reset, not that of the legs
        assertEquals(new Date(4, Month.July, 2024), legCalendar.advance(start, -fixingDays, TimeUnit.Days));

        final Actual365Fixed dayCount = new Actual365Fixed();
        final Handle<YieldTermStructure> usdCurve = flat(today, 0.030, dayCount);
        final IborIndex eurIndex = new Euribor3M(flat(today, 0.015, dayCount));
        final IborIndex usdIndex = new USDLibor(THREE_MONTHS, usdCurve);
        ExchangeRateManager.getInstance().add(new ExchangeRate(new EURCurrency(), new USDCurrency(), 1.25), today,
                today);

        final double basis = 10.0e-4;
        final MtMCrossCurrencyBasisSwapRateHelper helper = new MtMCrossCurrencyBasisSwapRateHelper(quote(basis),
                ONE_YEAR, settlementDays, legCalendar, following, false, eurIndex, usdIndex, usdCurve, false, false,
                false, Frequency.Quarterly, paymentLag, Frequency.Semiannual, fixingDays, fxCalendar);
        final YieldTermStructure eurDiscount = bootstrap(today, List.of(helper));
        eurDiscount.discount(helper.maturityDate());

        final MtMCrossCurrencyBasisSwap helperSwap = helper.swap();
        final BiFunction<Integer, Calendar, MtMCrossCurrencyBasisSwap> standalone = (days, calendar) -> {
            final MtMCrossCurrencyBasisSwap swap = new MtMCrossCurrencyBasisSwap(
                    MtMCrossCurrencyBasisSwap.Type.PayFxBaseCurrency, 1.0, new EURCurrency(),
                    helperSwap.fxBaseSchedule(), eurIndex, 0.0, 1.0, 1.0, new USDCurrency(),
                    helperSwap.fxQuoteSchedule(), usdIndex, 0.0, 1.0, false, days, calendar, paymentLag, paymentLag,
                    following, following);
            swap.setPricingEngine(new DiscountingMtMCrossCurrencyBasisSwapEngine(new USDCurrency(), usdCurve,
                    new EURCurrency(), new Handle<YieldTermStructure>(eurDiscount), quote(1.0), true));
            return swap;
        };
        final MtMCrossCurrencyBasisSwap same = standalone.apply(fixingDays, fxCalendar);
        final Leg helperLeg = helperSwap.resettingLeg();
        final Leg sameLeg = same.resettingLeg();
        assertEquals(sameLeg.size(), helperLeg.size());
        for (int i = 0; i < helperLeg.size(); i++) {
            assertEquals(sameLeg.get(i).date(), helperLeg.get(i).date());
            assertEquals(sameLeg.get(i).getClass(), helperLeg.get(i).getClass());
            if (helperLeg.get(i) instanceof final FxResetCoupon coupon) {
                assertEquals(((FxResetCoupon) sameLeg.get(i)).fxResetDate(), coupon.fxResetDate());
                assertEquals(((FxResetCoupon) sameLeg.get(i)).fxResetValueDate(), coupon.fxResetValueDate());
            }
        }
        final FxResetCoupon first = resetCoupons(helperLeg).get(0);
        assertEquals(today, first.fxResetDate());
        assertEquals(start, first.fxResetValueDate());
        assertEquals(same.NPV(), helperSwap.NPV(), TIGHT_TOL);
        assertEquals(same.fairFxQuoteSpread(), helperSwap.fairFxQuoteSpread(), TIGHT_TOL);
        assertEquals(basis, helperSwap.fairFxQuoteSpread(), 1.0e-10);

        // without days between fixing and start the first rate is forecast instead of the one observed today
        final MtMCrossCurrencyBasisSwap zeroLag = standalone.apply(0, new Calendar());
        assertEquals(start, resetCoupons(zeroLag.resettingLeg()).get(0).fxResetDate());
        assertTrue(Math.abs(zeroLag.fairFxQuoteSpread() - same.fairFxQuoteSpread()) > 1.0e-8);
    }

    @Test
    public void testConstNotionalHelperFloatingLegConvention() {
        final Date today = new Date(29, Month.July, 2026);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new WeekendsOnly();
        final Handle<YieldTermStructure> collateral = flat(today, 0.04, new Actual360());
        final OvernightIndex index =
                new OvernightIndex("ON", 2, new USDCurrency(), calendar, new Actual360(), collateral);
        assertEquals(BusinessDayConvention.Following, index.businessDayConvention());

        // 31 July 2027 is a Saturday
        final ConstNotionalCrossCurrencySwapRateHelper helper = overnightHelper(calendar, index, collateral);
        final Date expectedMaturity = new Date(30, Month.July, 2027);
        assertEquals(expectedMaturity, helper.maturityDate());
        assertEquals(expectedMaturity, helper.swap().fixedSchedule().endDate());
        assertEquals(expectedMaturity, helper.swap().floatSchedule().endDate());
        assertEquals(BusinessDayConvention.ModifiedFollowing, helper.swap().fixedPaymentBdc());
        assertEquals(BusinessDayConvention.ModifiedFollowing, helper.swap().floatPaymentBdc());
    }

    private static ConstNotionalCrossCurrencySwapRateHelper overnightHelper(final Calendar calendar,
            final IborIndex index, final Handle<YieldTermStructure> collateral) {
        return new ConstNotionalCrossCurrencySwapRateHelper(quote(0.0), ONE_YEAR, 2, calendar,
                BusinessDayConvention.ModifiedFollowing, false, Frequency.Semiannual, new Actual365Fixed(), index,
                collateral, false, 0, null, Frequency.Semiannual);
    }

    @Test
    public void testConstNotionalHelperIgnoresIndexFixingCalendar() {
        final Date today = new Date(1, Month.July, 2026);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new WeekendsOnly();
        final Handle<YieldTermStructure> collateral = flat(today, 0.04, new Actual360());
        final OvernightIndex weekendIndex =
                new OvernightIndex("ON weekend", 2, new USDCurrency(), calendar, new Actual360(), collateral);
        final OvernightIndex usIndex = new OvernightIndex("ON US", 2, new USDCurrency(),
                new UnitedStates(UnitedStates.Market.GOVERNMENTBOND), new Actual360(), collateral);
        // 3 July 2027 is a Saturday; the calendar of the index would move the end of the leg to the 6th
        final Date expectedMaturity = new Date(5, Month.July, 2027);
        assertTrue(usIndex.fixingCalendar().isHoliday(expectedMaturity));

        final ConstNotionalCrossCurrencySwapRateHelper weekendHelper =
                overnightHelper(calendar, weekendIndex, collateral);
        final ConstNotionalCrossCurrencySwapRateHelper usHelper = overnightHelper(calendar, usIndex, collateral);
        assertEquals(expectedMaturity, weekendHelper.swap().floatSchedule().endDate());
        assertEquals(expectedMaturity, usHelper.swap().floatSchedule().endDate());
        assertEquals(expectedMaturity, usHelper.swap().fixedSchedule().endDate());
        assertEquals(weekendHelper.maturityDate(), usHelper.maturityDate());
        assertFalse(Calendar.eq(usIndex.fixingCalendar(), weekendIndex.fixingCalendar()));
    }

    @Test
    public void testConstNotionalHelperFloatingPaymentFrequency() {
        final Date today = new Date(15, Month.July, 2026);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new Target();
        final Handle<YieldTermStructure> collateral = flat(today, 0.04, new Actual360());
        final IborIndex overnight =
                new OvernightIndex("ON", 0, new EURCurrency(), calendar, new Actual360(), collateral);
        final IborIndex euribor3m = new Euribor3M(collateral);
        final BiFunction<IborIndex, Frequency, ConstNotionalCrossCurrencySwapRateHelper> make =
                (index, frequency) -> new ConstNotionalCrossCurrencySwapRateHelper(quote(0.01), ONE_YEAR, 2, calendar,
                        BusinessDayConvention.Following, false, Frequency.Annual, new Actual365Fixed(), index,
                        collateral, false, 0, null, frequency);

        assertThrows(LibraryException.class, () -> make.apply(overnight, null));
        assertEquals(3, make.apply(overnight, Frequency.Semiannual).swap().floatSchedule().size());
        assertEquals(2, make.apply(overnight, Frequency.Semiannual).swap().fixedSchedule().size());
        assertEquals(5, make.apply(euribor3m, null).swap().floatSchedule().size());
        assertEquals(3, make.apply(euribor3m, Frequency.Semiannual).swap().floatSchedule().size());
        assertEquals(5, make.apply(euribor3m, Frequency.NoFrequency).swap().floatSchedule().size());
    }

    @Test
    public void testPaymentLagDoesNotDelayNotionalExchanges() {
        final Date today = new Date(15, Month.July, 2026);
        new Settings().setEvaluationDate(today);
        final IborIndex euribor3m = new Euribor3M(flat(today, 0.017, new Actual365Fixed()));
        final ConstNotionalCrossCurrencySwapRateHelper helper = new ConstNotionalCrossCurrencySwapRateHelper(
                quote(0.02), THREE_MONTHS, 2, new Target(), BusinessDayConvention.Following, false,
                Frequency.Quarterly, new Actual360(), euribor3m, flat(today, 0.02, new Actual365Fixed()), false, 2);

        final Date effective = new Date(17, Month.July, 2026);
        final Date maturity = new Date(19, Month.October, 2026);
        final Date couponPayment = new Date(21, Month.October, 2026);
        for (int i = 0; i < 2; i++) {
            assertEquals(List.of(effective, maturity, couponPayment),
                    helper.swap().leg(i).stream().map(CashFlow::date).toList());
        }
        assertEquals(effective, helper.earliestDate());
        assertEquals(maturity, helper.maturityDate());
        assertEquals(couponPayment, helper.latestDate());
    }

    @Test
    public void testBasisHelpersWithPaymentLagMatchUnderlyingSwaps() {
        final CommonVars vars = new CommonVars();
        final Period tenor = new Period(5, TimeUnit.Years);
        final YieldTermStructure bootstrapped = vars.baseCcyIdxHandle.currentLink();

        final ConstNotionalCrossCurrencyBasisSwapRateHelper constant =
                new ConstNotionalCrossCurrencyBasisSwapRateHelper(quote(-20.0 * BASIS_POINT), tenor,
                        vars.instrumentSettlementDays, vars.calendar, vars.businessConvention, vars.endOfMonth,
                        vars.baseCcyIdx, vars.quoteCcyIdx, vars.quoteCcyIdxHandle, false, true, null, 2);
        constant.setTermStructure(bootstrapped);
        assertEquals(constant.swap().fairPaySpread(), constant.impliedQuote(), TIGHT_TOL);

        final MtMCrossCurrencyBasisSwapRateHelper resetting = new MtMCrossCurrencyBasisSwapRateHelper(
                quote(-20.0 * BASIS_POINT), tenor, vars.instrumentSettlementDays, vars.calendar,
                vars.businessConvention, vars.endOfMonth, vars.baseCcyIdx, vars.quoteCcyIdx, vars.quoteCcyIdxHandle,
                false, true, false, null, 2);
        resetting.setTermStructure(bootstrapped);
        assertEquals(resetting.swap().fairFxBaseSpread(), resetting.impliedQuote(), TIGHT_TOL);
    }

    private static YieldTermStructure bootstrap(final Date today, final List<? extends RateHelper> helpers) {
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve =
                new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(Discount.class, LogLinear.class,
                        IterativeBootstrap.class, today, helpers.toArray(new RateHelper[0]), new Actual365Fixed());
        curve.enableExtrapolation();
        return curve;
    }

    /**
     * The market of the cases with an interpolated index in a broken period: a swap over nine months that starts on 29
     * May 2026 ends on 28 February 2027, so its backward quarterly schedule has a short first period.
     */
    private static final class StubMarket {
        final Date today = new Date(27, Month.May, 2026);
        final Calendar calendar = new NewZealand();
        final Handle<YieldTermStructure> usd;
        final IborIndex bkbm2m;
        final IborIndex bkbm3m;
        final IborIndex sofr;
        final StubIndexSelection interpolated;
        final StubIndexSelection none = new StubIndexSelection();

        StubMarket() {
            new Settings().setEvaluationDate(today);
            usd = flat(today, 0.015, new Actual360());
            bkbm2m = new Bkbm2M(flat(today, 0.02, new Actual365Fixed()));
            bkbm3m = new Bkbm3M(flat(today, 0.04, new Actual365Fixed()));
            sofr = new Sofr(usd);
            interpolated = new StubIndexSelection(StubIndexSelection.Convention.Interpolated,
                    List.of(bkbm2m, bkbm3m));
        }

        void checkStubCoupon(final Leg leg) {
            final StubIborCoupon coupon = (StubIborCoupon) firstIborCoupon(leg);
            assertNotNull(coupon);
            final Date fixingDate = coupon.fixingDate();
            final Date target = coupon.accrualEndDate();
            final Date shortMaturity = bkbm2m.maturityDate(coupon.accrualStartDate());
            final Date longMaturity = bkbm3m.maturityDate(coupon.accrualStartDate());
            assertTrue(shortMaturity.lt(target) && target.lt(longMaturity));
            final double shortRate = bkbm2m.fixing(fixingDate);
            final double longRate = bkbm3m.fixing(fixingDate);
            final double weight = (double) target.sub(shortMaturity) / longMaturity.sub(shortMaturity);
            assertEquals(shortRate + (longRate - shortRate) * weight, coupon.indexFixing(), 1.0e-14);
            assertTrue(Math.abs(coupon.indexFixing() - longRate) > 1.0e-4);
        }

        /** Bootstraps on swaps over six, nine and twelve months, with quotes that decrease by {@code step}. */
        YieldTermStructure checkBootstrap(final BiFunction<Double, Integer, RateHelper> make, final double first,
                final double step) {
            final List<RateHelper> helpers = List.of(make.apply(first, 6), make.apply(first + step, 9),
                    make.apply(first + 2.0 * step, 12));
            final YieldTermStructure curve = bootstrap(today, helpers);
            curve.discount(1.0);
            for (final RateHelper helper : helpers) {
                assertEquals(helper.quote().currentLink().value(), helper.impliedQuote(), 1.0e-10);
            }
            return curve;
        }

        /** The stub indexes change the curve at the end of the swap with the broken period. */
        void checkCurves(final Function<StubIndexSelection, BiFunction<Double, Integer, RateHelper>> make) {
            final Date brokenPillar = make.apply(interpolated).apply(-7.0e-4, 9).maturityDate();
            final YieldTermStructure withStub = checkBootstrap(make.apply(interpolated), -5.0e-4, -2.0e-4);
            final YieldTermStructure plain = checkBootstrap(make.apply(none), -5.0e-4, -2.0e-4);
            assertTrue(Math.abs(withStub.discount(brokenPillar) - plain.discount(brokenPillar)) > 1.0e-6);
        }

        MtMCrossCurrencyBasisSwapRateHelper resetting(final double basis, final int months, final boolean baseIsSofr,
                final boolean baseResets, final StubIndexSelection baseStubs, final StubIndexSelection quoteStubs) {
            return new MtMCrossCurrencyBasisSwapRateHelper(quote(basis), new Period(months, TimeUnit.Months), 2,
                    calendar, BusinessDayConvention.ModifiedFollowing, false, baseIsSofr ? sofr : bkbm3m,
                    baseIsSofr ? bkbm3m : sofr, usd, baseIsSofr, true, baseResets, Frequency.Quarterly, 0,
                    Frequency.Quarterly, 0, new Calendar(), true, baseStubs, quoteStubs);
        }

        ConstNotionalCrossCurrencyBasisSwapRateHelper constant(final double basis, final int months,
                final boolean baseIsSofr, final StubIndexSelection baseStubs, final StubIndexSelection quoteStubs) {
            return new ConstNotionalCrossCurrencyBasisSwapRateHelper(quote(basis),
                    new Period(months, TimeUnit.Months), 2, calendar, BusinessDayConvention.ModifiedFollowing, false,
                    baseIsSofr ? sofr : bkbm3m, baseIsSofr ? bkbm3m : sofr, usd, baseIsSofr, true,
                    Frequency.Quarterly, 0, Frequency.Quarterly, true, false, baseStubs, quoteStubs);
        }
    }

    @Test
    public void testResettingBasisSwapsWithInterpolatedStubIndex() {
        final StubMarket m = new StubMarket();
        for (final boolean baseResets : new boolean[] {false, true}) {
            m.checkStubCoupon(m.resetting(-7.0e-4, 9, false, baseResets, m.interpolated, m.none).swap().leg(0));
            m.checkCurves(stubs -> (basis, months) -> m.resetting(basis, months, false, baseResets, stubs, m.none));
        }
    }

    @Test
    public void testConstNotionalBasisSwapsWithInterpolatedStubIndex() {
        final StubMarket m = new StubMarket();
        m.checkStubCoupon(m.constant(-7.0e-4, 9, false, m.interpolated, m.none).swap().leg(0));
        m.checkCurves(stubs -> (basis, months) -> m.constant(basis, months, false, stubs, m.none));
    }

    @Test
    public void testBasisSwapsWithQuoteLegStubIndex() {
        final StubMarket m = new StubMarket();
        for (final boolean baseResets : new boolean[] {false, true}) {
            m.checkStubCoupon(m.resetting(-7.0e-4, 9, true, baseResets, m.none, m.interpolated).swap().leg(1));
            m.checkBootstrap((basis, months) -> m.resetting(basis, months, true, baseResets, m.none, m.interpolated),
                    -5.0e-4, -2.0e-4);
        }
        m.checkStubCoupon(m.constant(-7.0e-4, 9, true, m.none, m.interpolated).swap().leg(1));
        m.checkBootstrap((basis, months) -> m.constant(basis, months, true, m.none, m.interpolated), -5.0e-4,
                -2.0e-4);
    }

    @Test
    public void testFixedVsFloatingSwapsWithFloatLegStubIndex() {
        final StubMarket m = new StubMarket();
        final BiFunction<Double, Integer, RateHelper> make =
                (rate, months) -> new ConstNotionalCrossCurrencySwapRateHelper(quote(rate),
                        new Period(months, TimeUnit.Months), 2, m.calendar, BusinessDayConvention.ModifiedFollowing,
                        false, Frequency.Quarterly, new Actual365Fixed(), m.bkbm3m, m.usd, true, 0, true, null,
                        m.interpolated);
        m.checkStubCoupon(((ConstNotionalCrossCurrencySwapRateHelper) make.apply(0.032, 9)).swap().leg(1));
        m.checkBootstrap(make, 0.030, 0.002);
    }
}
