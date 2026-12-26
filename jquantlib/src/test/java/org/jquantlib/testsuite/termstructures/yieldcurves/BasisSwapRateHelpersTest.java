/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIborCoupon;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.Oceania.NZDCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightOvernightBasisSwapRateHelper;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Bkbm1M;
import org.jquantlib.indexes.ibor.Bkbm3M;
import org.jquantlib.indexes.ibor.Bkbm6M;
import org.jquantlib.indexes.ibor.FedFunds;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.Utilities;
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
import org.jquantlib.time.calendars.NewZealand;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of C++ QuantLib v1.44.1 {@code test-suite/basisswapratehelpers.cpp}: the swaps that the helpers were made for are
 * fair on the curves bootstrapped from them.
 */
public class BasisSwapRateHelpersTest {

    /** C++ has the date of the day here. */
    private static final Date TODAY = new Date(15, Month.January, 2025);
    private static final double TOLERANCE = 1.0e-8;
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final DateGeneration.Rule BACKWARD = DateGeneration.Rule.Backward;
    private static final DateGeneration.Rule FORWARD = DateGeneration.Rule.Forward;
    private static final RateAveraging.Type SIMPLE = RateAveraging.Type.Simple;
    private static final RateAveraging.Type COMPOUND = RateAveraging.Type.Compound;
    private static final StubIndexSelection NO_STUBS = new StubIndexSelection();

    private final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
    private final Handle<Quote> tenBasisPoints = quote(0.0010);

    private record BasisSwapQuote(int years, double basis) {
        Period tenor() {
            return new Period(years, TimeUnit.Years);
        }
    }

    private static final List<BasisSwapQuote> QUOTES = List.of(new BasisSwapQuote(1, 0.0010),
            new BasisSwapQuote(2, 0.0012), new BasisSwapQuote(3, 0.0015), new BasisSwapQuote(5, 0.0015),
            new BasisSwapQuote(8, 0.0018), new BasisSwapQuote(10, 0.0020), new BasisSwapQuote(15, 0.0021),
            new BasisSwapQuote(20, 0.0021));

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void restoreParCoupons() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(Utilities.flatRate(rate, new Actual365Fixed()));
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private YieldTermStructure linearZeros(final Calendar calendar, final List<? extends RateHelper> helpers) {
        return new PiecewiseYieldCurve<ZeroYield, Linear, IterativeBootstrap>(ZeroYield.class, Linear.class,
                IterativeBootstrap.class, 0, calendar, helpers.toArray(new RateHelper[0]), new Actual365Fixed());
    }

    private Date spot() {
        return calendar.advance(new Settings().evaluationDate(), new Period(2, TimeUnit.Days));
    }

    private Schedule schedule(final Period tenor, final Period couponTenor) {
        return new MakeSchedule().from(spot()).to(spot().add(tenor)).withTenor(couponTenor).withCalendar(calendar)
                .withConvention(FOLLOWING).withRule(BACKWARD).schedule();
    }

    private static void checkFair(final int years, final Leg paid, final Leg received,
            final Handle<YieldTermStructure> discount) {
        final Swap swap = new Swap(paid, received);
        swap.setPricingEngine(new DiscountingSwapEngine(discount));
        assertEquals("NPV of the fair " + years + "-year swap", 0.0, swap.NPV(), TOLERANCE);
    }

    private void iborIborBootstrap(final boolean bootstrapBaseCurve, final int paymentLag) {
        final Handle<YieldTermStructure> known = flat(0.01);
        final Handle<YieldTermStructure> discount = flat(0.005);
        IborIndex baseIndex = bootstrapBaseCurve ? new USDLibor(months(3)) : new USDLibor(months(3), known);
        IborIndex otherIndex = bootstrapBaseCurve ? new USDLibor(months(6), known) : new USDLibor(months(6));

        final List<RateHelper> helpers = new ArrayList<>();
        for (final BasisSwapQuote q : QUOTES) {
            helpers.add(new IborIborBasisSwapRateHelper(quote(q.basis()), q.tenor(), 2, calendar, FOLLOWING, false,
                    baseIndex, otherIndex, discount, bootstrapBaseCurve, null, BACKWARD, paymentLag, NO_STUBS,
                    NO_STUBS));
        }
        final Handle<YieldTermStructure> bootstrapped = new Handle<>(linearZeros(calendar, helpers));
        if (bootstrapBaseCurve) {
            baseIndex = new USDLibor(months(3), bootstrapped);
        } else {
            otherIndex = new USDLibor(months(6), bootstrapped);
        }

        for (final BasisSwapQuote q : QUOTES) {
            final Leg leg1 = new IborLeg(schedule(q.tenor(), baseIndex.tenor()), baseIndex).withSpreads(q.basis())
                    .withNotionals(100.0).withPaymentLag(paymentLag).Leg();
            final Leg leg2 = new IborLeg(schedule(q.tenor(), otherIndex.tenor()), otherIndex).withNotionals(100.0)
                    .withPaymentLag(paymentLag).Leg();
            checkFair(q.years(), leg1, leg2, discount);
        }
    }

    private void overnightIborBootstrap(final boolean externalDiscountCurve, final boolean bootstrapBaseCurve,
            final int paymentLag) {
        overnightIborBootstrap(externalDiscountCurve, bootstrapBaseCurve, paymentLag, false, COMPOUND, false);
    }

    private void overnightIborBootstrap(final boolean externalDiscountCurve, final boolean bootstrapBaseCurve,
            final int paymentLag, final boolean linkDiscountCurveAfterConstruction,
            final RateAveraging.Type averagingMethod, final boolean telescopicValueDates) {
        final Handle<YieldTermStructure> known = flat(0.01);
        final RelinkableHandle<YieldTermStructure> discount = new RelinkableHandle<>();
        if (externalDiscountCurve && !linkDiscountCurveAfterConstruction) {
            discount.linkTo(Utilities.flatRate(0.005, new Actual365Fixed()));
        }
        OvernightIndex baseIndex = bootstrapBaseCurve ? new Sofr() : new Sofr(known);
        IborIndex otherIndex = bootstrapBaseCurve ? new USDLibor(months(6), known) : new USDLibor(months(6));

        final List<RateHelper> helpers = new ArrayList<>();
        for (final BasisSwapQuote q : QUOTES) {
            helpers.add(new OvernightIborBasisSwapRateHelper(quote(q.basis()), q.tenor(), 2, calendar, FOLLOWING,
                    false, baseIndex, otherIndex, discount, bootstrapBaseCurve, paymentLag, null, null, BACKWARD,
                    averagingMethod, telescopicValueDates, false, NO_STUBS));
        }
        final YieldTermStructure curve = linearZeros(calendar, helpers);
        if (linkDiscountCurveAfterConstruction) {
            curve.discount(helpers.get(helpers.size() - 1).pillarDate());
            discount.linkTo(Utilities.flatRate(0.005, new Actual365Fixed()));
        }
        final Handle<YieldTermStructure> bootstrapped = new Handle<>(curve);
        if (bootstrapBaseCurve) {
            baseIndex = new Sofr(bootstrapped);
        } else {
            otherIndex = new USDLibor(months(6), bootstrapped);
        }

        for (final BasisSwapQuote q : QUOTES) {
            final Schedule s = schedule(q.tenor(), otherIndex.tenor());
            final Leg leg1 = new OvernightLeg(s, baseIndex).withSpreads(q.basis()).withNotionals(100.0)
                    .withPaymentLag(paymentLag)
                    .withTelescopicValueDates(telescopicValueDates && averagingMethod == COMPOUND)
                    .withAveragingMethod(averagingMethod).leg();
            final Leg leg2 = new IborLeg(s, otherIndex).withNotionals(100.0).withPaymentLag(paymentLag).Leg();
            checkFair(q.years(), leg1, leg2, externalDiscountCurve ? discount : bootstrapped);
        }
    }

    private void overnightOvernightBootstrap(final boolean externalDiscountCurve, final boolean bootstrapBaseCurve,
            final boolean linkDiscountCurveAfterConstruction) {
        final List<BasisSwapQuote> quotes = List.of(new BasisSwapQuote(1, 0.0008), new BasisSwapQuote(2, 0.0010),
                new BasisSwapQuote(3, 0.0011), new BasisSwapQuote(5, 0.0013), new BasisSwapQuote(10, 0.0015));
        final int paymentLag = 2;
        final Handle<YieldTermStructure> known = flat(0.01);
        final RelinkableHandle<YieldTermStructure> discount = new RelinkableHandle<>();
        if (externalDiscountCurve && !linkDiscountCurveAfterConstruction) {
            discount.linkTo(Utilities.flatRate(0.005, new Actual365Fixed()));
        }
        OvernightIndex baseIndex = bootstrapBaseCurve ? new FedFunds() : new FedFunds(known);
        OvernightIndex otherIndex = bootstrapBaseCurve ? new Sofr(known) : new Sofr();

        final List<OvernightOvernightBasisSwapRateHelper> helpers = new ArrayList<>();
        for (final BasisSwapQuote q : quotes) {
            helpers.add(new OvernightOvernightBasisSwapRateHelper(quote(q.basis()), q.tenor(), 2, calendar, FOLLOWING,
                    false, baseIndex, otherIndex, discount, bootstrapBaseCurve, paymentLag, Frequency.Quarterly,
                    SIMPLE, COMPOUND, false, BACKWARD));
        }
        final Swap first = helpers.get(0).swap();
        assertEquals(SIMPLE, ((OvernightIndexedCoupon) first.leg(0).get(0)).averagingMethod());
        assertEquals(COMPOUND, ((OvernightIndexedCoupon) first.leg(1).get(0)).averagingMethod());
        assertEquals(4, first.leg(0).size());
        assertEquals(4, first.leg(1).size());

        final YieldTermStructure curve = linearZeros(calendar, helpers);
        final Handle<YieldTermStructure> bootstrapped = new Handle<>(curve);
        if (linkDiscountCurveAfterConstruction) {
            curve.discount(helpers.get(helpers.size() - 1).pillarDate());
            discount.linkTo(Utilities.flatRate(0.005, new Actual365Fixed()));
        }
        if (bootstrapBaseCurve) {
            baseIndex = new FedFunds(bootstrapped);
        } else {
            otherIndex = new Sofr(bootstrapped);
        }

        for (int i = 0; i < quotes.size(); ++i) {
            final BasisSwapQuote q = quotes.get(i);
            final Date maturity = calendar.advance(spot(), q.tenor(), FOLLOWING);
            final Schedule schedule = new MakeSchedule().from(spot()).to(maturity).withFrequency(Frequency.Quarterly)
                    .withCalendar(calendar).withConvention(FOLLOWING).withRule(FORWARD).schedule();
            final Leg baseLeg = new OvernightLeg(schedule, baseIndex).withNotionals(100.0).withSpreads(q.basis())
                    .withPaymentLag(paymentLag).withAveragingMethod(SIMPLE).leg();
            final Leg otherLeg = new OvernightLeg(schedule, otherIndex).withNotionals(100.0)
                    .withPaymentLag(paymentLag).withAveragingMethod(COMPOUND).leg();
            checkFair(q.years(), baseLeg, otherLeg, externalDiscountCurve ? discount : bootstrapped);
            assertEquals(q.basis(), helpers.get(i).impliedQuote(), TOLERANCE);
        }
    }

    @Test
    public void testIborIborBaseCurveBootstrap() {
        iborIborBootstrap(true, 0);
    }

    @Test
    public void testIborIborOtherCurveBootstrap() {
        iborIborBootstrap(false, 0);
    }

    @Test
    public void testIborIborBootstrapWithPaymentLag() {
        iborIborBootstrap(true, 2);
        iborIborBootstrap(false, 2);
    }

    @Test
    public void testBasisSwapRateHelpersRejectNullIndexes() {
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightIndex overnight = new Sofr(curve);
        final IborIndex ibor = new USDLibor(months(3), curve);
        assertThrows(LibraryException.class, () -> iborIbor(null, ibor, curve, null));
        assertThrows(LibraryException.class, () -> iborIbor(ibor, null, curve, null));
        assertThrows(LibraryException.class, () -> overnightIbor(null, ibor, curve, null, null));
        assertThrows(LibraryException.class, () -> overnightIbor(overnight, null, curve, null, null));
    }

    /** Two years, 10 basis points, the curve of the other index bootstrapped. */
    private IborIborBasisSwapRateHelper iborIbor(final IborIndex base, final IborIndex other,
            final Handle<YieldTermStructure> discount, final Boolean useIndexedCoupons) {
        return new IborIborBasisSwapRateHelper(tenBasisPoints, years(2), 2, calendar, FOLLOWING, false, base, other,
                discount, false, useIndexedCoupons, BACKWARD, 0, NO_STUBS, NO_STUBS);
    }

    private OvernightIborBasisSwapRateHelper overnightIbor(final OvernightIndex base, final IborIndex other,
            final Handle<YieldTermStructure> discount, final Frequency frequency, final Boolean useIndexedCoupons) {
        return new OvernightIborBasisSwapRateHelper(tenBasisPoints, years(2), 2, calendar, FOLLOWING, false, base,
                other, discount, false, 0, frequency, useIndexedCoupons, BACKWARD, COMPOUND, false, false, NO_STUBS);
    }

    private static IborCoupon firstIborCoupon(final Swap swap, final int leg) {
        return (IborCoupon) swap.leg(leg).get(0);
    }

    @Test
    public void testIborIborIndexedCouponOverride() {
        // spot is the last UK business day of the month, so the end-of-month rule
        // of the index makes the two dates below differ; other dates may not
        new Settings().setEvaluationDate(new Date(27, Month.January, 2010));
        final Handle<YieldTermStructure> curve = flat(0.01);
        final IborIndex baseIndex = new USDLibor(months(3), curve);
        final IborIndex otherIndex = new USDLibor(months(6), curve);

        // each helper is built against the opposite global setting, so the checks
        // below can only pass if the override wins
        IborCoupon.Settings.getInstance().createAtParCoupons();
        final IborIborBasisSwapRateHelper indexed = iborIbor(baseIndex, otherIndex, curve, true);
        IborCoupon.Settings.getInstance().createIndexedCoupons();
        final IborIborBasisSwapRateHelper atPar = iborIbor(baseIndex, otherIndex, curve, false);

        for (int i = 0; i < 2; ++i) {
            final IborCoupon indexedCoupon = firstIborCoupon(indexed.swap(), i);
            final IborCoupon atParCoupon = firstIborCoupon(atPar.swap(), i);
            assertEquals(indexedCoupon.fixingMaturityDate(), indexedCoupon.fixingEndDate());
            assertNotEquals(atParCoupon.fixingMaturityDate(), atParCoupon.fixingEndDate());
        }
    }

    @Test
    public void testOvernightIborDifferentPaymentFrequencies() {
        new Settings().setEvaluationDate(new Date(27, Month.January, 2010));
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightIndex overnightIndex = new Sofr(curve);
        final IborIndex iborIndex = new USDLibor(months(3), curve);

        // the overnight leg pays annually, the ibor leg at the tenor of its index
        final Swap annual = overnightIbor(overnightIndex, iborIndex, curve, Frequency.Annual, null).swap();
        final Swap single = overnightIbor(overnightIndex, iborIndex, curve, Frequency.NoFrequency, null).swap();
        assertEquals(2, annual.leg(0).size());
        assertEquals(8, annual.leg(1).size());
        assertEquals(1, single.leg(0).size());
        assertEquals(8, single.leg(1).size());
    }

    @Test
    public void testOvernightIborIndexedCouponOverride() {
        // see testIborIborIndexedCouponOverride for the choice of date
        new Settings().setEvaluationDate(new Date(27, Month.January, 2010));
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightIndex overnightIndex = new Sofr(curve);
        final IborIndex iborIndex = new USDLibor(months(3), curve);

        IborCoupon.Settings.getInstance().createAtParCoupons();
        final IborCoupon indexed =
                firstIborCoupon(overnightIbor(overnightIndex, iborIndex, curve, Frequency.Annual, true).swap(), 1);
        IborCoupon.Settings.getInstance().createIndexedCoupons();
        final IborCoupon atPar =
                firstIborCoupon(overnightIbor(overnightIndex, iborIndex, curve, Frequency.Annual, false).swap(), 1);
        assertEquals(indexed.fixingMaturityDate(), indexed.fixingEndDate());
        assertNotEquals(atPar.fixingMaturityDate(), atPar.fixingEndDate());
    }

    private static Date firstAccrualEnd(final Swap swap, final int leg) {
        return ((Coupon) swap.leg(leg).get(0)).accrualEndDate();
    }

    @Test
    public void testOvernightIborDateGenerationRule() {
        new Settings().setEvaluationDate(new Date(27, Month.January, 2010));
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightIndex overnightIndex = new Sofr(curve);
        // an annual index, so that both legs have the same stub
        final IborIndex iborIndex = new USDLibor(years(1), curve);

        // 18M against an annual frequency leaves a six-month stub
        final OvernightIborBasisSwapRateHelper backward = new OvernightIborBasisSwapRateHelper(tenBasisPoints,
                months(18), 2, calendar, FOLLOWING, false, overnightIndex, iborIndex, curve, false, 0,
                Frequency.Annual, null, BACKWARD, COMPOUND, false, false, NO_STUBS);
        final OvernightIborBasisSwapRateHelper forward = new OvernightIborBasisSwapRateHelper(tenBasisPoints,
                months(18), 2, calendar, FOLLOWING, false, overnightIndex, iborIndex, curve, false, 0,
                Frequency.Annual, null, FORWARD, COMPOUND, false, false, NO_STUBS);

        for (int i = 0; i < 2; ++i) {
            assertEquals(2, backward.swap().leg(i).size());
            assertEquals(2, forward.swap().leg(i).size());
            assertEquals(calendar.adjust(spot().add(months(6)), FOLLOWING), firstAccrualEnd(backward.swap(), i));
            assertEquals(calendar.adjust(spot().add(years(1)), FOLLOWING), firstAccrualEnd(forward.swap(), i));
        }
        final Date expectedMaturity = calendar.adjust(spot().add(months(18)), FOLLOWING);
        assertEquals(expectedMaturity, backward.maturityDate());
        assertEquals(expectedMaturity, forward.maturityDate());
    }

    @Test
    public void testOvernightIborBootstrapWithoutDiscountCurve() {
        overnightIborBootstrap(false, false, 0);
    }

    @Test
    public void testOvernightIborBootstrapWithDiscountCurve() {
        overnightIborBootstrap(true, false, 0);
    }

    @Test
    public void testOvernightIborBootstrapWithLateLinkedDiscountCurve() {
        overnightIborBootstrap(true, false, 0, true, COMPOUND, false);
    }

    @Test
    public void testOvernightIborBaseCurveBootstrapWithoutDiscountCurve() {
        overnightIborBootstrap(false, true, 0);
    }

    @Test
    public void testOvernightIborBaseCurveBootstrapWithDiscountCurve() {
        overnightIborBootstrap(true, true, 0);
    }

    @Test
    public void testOvernightIborBootstrapWithPaymentLag() {
        overnightIborBootstrap(false, false, 2);
        overnightIborBootstrap(true, false, 2);
        overnightIborBootstrap(false, true, 2);
        overnightIborBootstrap(true, true, 2);
    }

    private static void checkStub(final Swap swap, final IborIndex shorter, final IborIndex longer) {
        final StubIborCoupon stub = (StubIborCoupon) swap.leg(1).get(0);
        final Date fixingDate = stub.fixingDate();
        final Date target = stub.accrualEndDate();
        final Date shortMaturity = shorter.maturityDate(stub.accrualStartDate());
        final Date longMaturity = longer.maturityDate(stub.accrualStartDate());
        assertTrue(shortMaturity.lt(target) && target.lt(longMaturity));
        final double weight = (double) target.sub(shortMaturity) / longMaturity.sub(shortMaturity);
        final double expected = shorter.fixing(fixingDate)
                + (longer.fixing(fixingDate) - shorter.fixing(fixingDate)) * weight;
        assertEquals(expected, stub.indexFixing(), 1.0e-14);
    }

    private static void checkQuotes(final YieldTermStructure curve, final List<? extends RateHelper> helpers) {
        curve.discount(1.0);
        for (final RateHelper h : helpers) {
            assertEquals(h.quote().currentLink().value(), h.impliedQuote(), 1.0e-10);
        }
    }

    @Test
    public void testOvernightIborStubIndexBootstrap() {
        final Calendar newZealand = new NewZealand();
        final Handle<YieldTermStructure> shortForecastCurve = flat(0.02);
        final Handle<YieldTermStructure> iborForecastCurve = flat(0.04);
        final OvernightIndex overnight =
                new OvernightIndex("Nzionia", 0, new NZDCurrency(), newZealand, new Actual365Fixed());
        final IborIndex bkbm1m = new Bkbm1M(shortForecastCurve);
        final IborIndex bkbm3m = new Bkbm3M(iborForecastCurve);
        final StubIndexSelection stubs =
                new StubIndexSelection(StubIndexSelection.Convention.Interpolated, List.of(bkbm1m, bkbm3m));

        // bootstrap the overnight curve; the ibor leg is exogenous
        final List<OvernightIborBasisSwapRateHelper> helpers = List.of(
                stubHelper(10e-4, months(6), overnight, bkbm3m, true, stubs),
                stubHelper(12e-4, months(8), overnight, bkbm3m, true, stubs),
                stubHelper(15e-4, years(1), overnight, bkbm3m, true, stubs));
        // the 8M helper's backward quarterly ibor schedule has a broken front period
        checkStub(helpers.get(1).swap(), bkbm1m, bkbm3m);

        checkQuotes(new PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap>(Discount.class, LogLinear.class,
                IterativeBootstrap.class, 0, newZealand, helpers.toArray(new RateHelper[0]), new Actual365Fixed()),
                helpers);

        // the selection is rejected when the ibor forecast curve is the one being bootstrapped
        final OvernightIndex overnightWithCurve = new OvernightIndex("Nzionia", 0, new NZDCurrency(), newZealand,
                new Actual365Fixed(), shortForecastCurve);
        assertThrows(LibraryException.class,
                () -> stubHelper(10e-4, months(8), overnightWithCurve, bkbm3m, false, stubs));
    }

    private static OvernightIborBasisSwapRateHelper stubHelper(final double basis, final Period tenor,
            final OvernightIndex overnight, final IborIndex ibor, final boolean bootstrapBaseCurve,
            final StubIndexSelection stubs) {
        return new OvernightIborBasisSwapRateHelper(quote(basis), tenor, 0, new NewZealand(),
                BusinessDayConvention.ModifiedFollowing, false, overnight, ibor, new Handle<YieldTermStructure>(),
                bootstrapBaseCurve, 0, null, true, BACKWARD, COMPOUND, false, false, stubs);
    }

    @Test
    public void testIborIborStubIndexBootstrap() {
        final Handle<YieldTermStructure> shortForecastCurve = flat(0.02);
        final Handle<YieldTermStructure> otherForecastCurve = flat(0.04);
        final Handle<YieldTermStructure> discountCurve = flat(0.03);
        final IborIndex bkbm1m = new Bkbm1M(shortForecastCurve);
        final IborIndex bkbm3m = new Bkbm3M(); // curve to be bootstrapped
        final IborIndex bkbm6m = new Bkbm6M(otherForecastCurve);
        final StubIndexSelection stubs =
                new StubIndexSelection(StubIndexSelection.Convention.Interpolated, List.of(bkbm1m, bkbm6m));

        // bootstrap the base (3M) curve; the 6M leg is exogenous
        final List<IborIborBasisSwapRateHelper> helpers = List.of(
                stubHelper(10e-4, months(6), bkbm3m, bkbm6m, discountCurve, NO_STUBS, stubs),
                stubHelper(12e-4, months(8), bkbm3m, bkbm6m, discountCurve, NO_STUBS, stubs),
                stubHelper(15e-4, years(1), bkbm3m, bkbm6m, discountCurve, NO_STUBS, stubs));
        // the 8M helper's backward semiannual schedule has a broken front period on the exogenous 6M leg
        checkStub(helpers.get(1).swap(), bkbm1m, bkbm6m);

        checkQuotes(linearZeros(new NewZealand(), helpers), helpers);

        // the selection is rejected on the leg whose curve is being bootstrapped
        assertThrows(LibraryException.class,
                () -> stubHelper(10e-4, months(8), bkbm3m, bkbm6m, discountCurve, stubs, NO_STUBS));
    }

    private static IborIborBasisSwapRateHelper stubHelper(final double basis, final Period tenor,
            final IborIndex base, final IborIndex other, final Handle<YieldTermStructure> discount,
            final StubIndexSelection baseStubs, final StubIndexSelection otherStubs) {
        return new IborIborBasisSwapRateHelper(quote(basis), tenor, 0, new NewZealand(),
                BusinessDayConvention.ModifiedFollowing, false, base, other, discount, true, true, BACKWARD, 0,
                baseStubs, otherStubs);
    }

    private static OvernightIndexedCoupon firstOvernightCoupon(final Swap swap, final int leg) {
        return (OvernightIndexedCoupon) swap.leg(leg).get(0);
    }

    @Test
    public void testOvernightIborAveragingAndTelescopicValueDates() {
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightIndex overnightIndex = new Sofr(curve);
        final IborIndex iborIndex = new USDLibor(months(3), curve);
        final OvernightIborBasisSwapRateHelper telescopicCompoundedHelper =
                averaged(overnightIndex, iborIndex, curve, COMPOUND, true);

        final OvernightIndexedCoupon fullSimple =
                firstOvernightCoupon(averaged(overnightIndex, iborIndex, curve, SIMPLE, false).swap(), 0);
        final OvernightIndexedCoupon telescopicSimple =
                firstOvernightCoupon(averaged(overnightIndex, iborIndex, curve, SIMPLE, true).swap(), 0);
        final OvernightIndexedCoupon fullCompounded =
                firstOvernightCoupon(averaged(overnightIndex, iborIndex, curve, COMPOUND, false).swap(), 0);
        final OvernightIndexedCoupon telescopicCompounded =
                firstOvernightCoupon(telescopicCompoundedHelper.swap(), 0);
        assertEquals(SIMPLE, fullSimple.averagingMethod());
        assertEquals(COMPOUND, fullCompounded.averagingMethod());
        assertEquals(fullSimple.valueDates().size(), telescopicSimple.valueDates().size());
        assertTrue(telescopicCompounded.valueDates().size() < fullCompounded.valueDates().size());

        final Leg baseLeg = telescopicCompoundedHelper.swap().leg(0);
        final Leg otherLeg = telescopicCompoundedHelper.swap().leg(1);
        final Date lastFixingDate = ((OvernightIndexedCoupon) baseLeg.last()).fixingDate();
        assertEquals(Date.max(telescopicCompoundedHelper.maturityDate(), baseLeg.last().date(),
                otherLeg.last().date(), overnightIndex.maturityDate(overnightIndex.valueDate(lastFixingDate)),
                ((IborCoupon) otherLeg.last()).fixingEndDate()), telescopicCompoundedHelper.latestRelevantDate());

        overnightIborBootstrap(true, false, 0, false, SIMPLE, true);
    }

    private OvernightIborBasisSwapRateHelper averaged(final OvernightIndex overnight, final IborIndex ibor,
            final Handle<YieldTermStructure> discount, final RateAveraging.Type averagingMethod,
            final boolean telescopicValueDates) {
        return new OvernightIborBasisSwapRateHelper(tenBasisPoints, years(2), 2, calendar, FOLLOWING, false,
                overnight, ibor, discount, false, 0, Frequency.Annual, null, BACKWARD, averagingMethod,
                telescopicValueDates, false, NO_STUBS);
    }

    @Test
    public void testOvernightOvernightOtherCurveBootstrap() {
        overnightOvernightBootstrap(false, false, false);
        overnightOvernightBootstrap(true, false, false);
    }

    @Test
    public void testOvernightOvernightBaseCurveBootstrap() {
        overnightOvernightBootstrap(false, true, false);
        overnightOvernightBootstrap(true, true, false);
    }

    @Test
    public void testOvernightOvernightBootstrapWithLateLinkedDiscountCurve() {
        overnightOvernightBootstrap(true, false, true);
    }

    @Test
    public void testOvernightOvernightDateGenerationRule() {
        new Settings().setEvaluationDate(new Date(27, Month.January, 2010));
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightIndex baseIndex = new FedFunds(curve);
        final OvernightIndex otherIndex = new Sofr(curve);

        final OvernightOvernightBasisSwapRateHelper backward = new OvernightOvernightBasisSwapRateHelper(
                tenBasisPoints, months(18), 2, calendar, FOLLOWING, false, baseIndex, otherIndex, curve, false, 0,
                Frequency.Annual, COMPOUND, COMPOUND, false, BACKWARD);
        final OvernightOvernightBasisSwapRateHelper byDefault = new OvernightOvernightBasisSwapRateHelper(
                tenBasisPoints, months(18), 2, calendar, FOLLOWING, false, baseIndex, otherIndex, curve, false);
        final OvernightOvernightBasisSwapRateHelper forward = new OvernightOvernightBasisSwapRateHelper(
                tenBasisPoints, months(18), 2, calendar, FOLLOWING, false, baseIndex, otherIndex, curve, false, 0,
                Frequency.Annual, COMPOUND, COMPOUND, false, FORWARD);

        for (int i = 0; i < 2; ++i) {
            assertEquals(2, backward.swap().leg(i).size());
            assertEquals(2, byDefault.swap().leg(i).size());
            assertEquals(2, forward.swap().leg(i).size());
            assertEquals(calendar.adjust(spot().add(months(6)), FOLLOWING), firstAccrualEnd(backward.swap(), i));
            assertEquals(firstAccrualEnd(backward.swap(), i), firstAccrualEnd(byDefault.swap(), i));
            assertEquals(calendar.adjust(spot().add(years(1)), FOLLOWING), firstAccrualEnd(forward.swap(), i));
        }
        final Date expectedMaturity = calendar.adjust(spot().add(months(18)), FOLLOWING);
        assertEquals(expectedMaturity, backward.maturityDate());
        assertEquals(expectedMaturity, byDefault.maturityDate());
        assertEquals(expectedMaturity, forward.maturityDate());
    }

    @Test
    public void testOvernightOvernightNoFrequency() {
        final Handle<YieldTermStructure> curve = flat(0.01);
        final OvernightOvernightBasisSwapRateHelper helper = new OvernightOvernightBasisSwapRateHelper(
                tenBasisPoints, years(5), 2, calendar, FOLLOWING, false, new FedFunds(curve), new Sofr(curve), curve,
                false, 0, Frequency.NoFrequency, COMPOUND, COMPOUND, false, BACKWARD);
        for (int i = 0; i < 2; ++i) {
            assertEquals(1, helper.swap().leg(i).size());
            final Coupon coupon = (Coupon) helper.swap().leg(i).get(0);
            assertEquals(helper.earliestDate(), coupon.accrualStartDate());
            assertEquals(helper.maturityDate(), coupon.accrualEndDate());
        }
    }

    @Test
    public void testOvernightOvernightTelescopicValueDatesWithSimpleAveraging() {
        final OvernightIndex baseIndex = new FedFunds(flat(0.01));
        final OvernightIndex otherIndex = new Sofr();
        final Swap full = simpleAgainstCompounded(baseIndex, otherIndex, false).swap();
        final Swap telescopic = simpleAgainstCompounded(baseIndex, otherIndex, true).swap();

        assertEquals(firstOvernightCoupon(full, 0).valueDates().size(),
                firstOvernightCoupon(telescopic, 0).valueDates().size());
        assertTrue(firstOvernightCoupon(telescopic, 1).valueDates().size()
                < firstOvernightCoupon(full, 1).valueDates().size());
        assertEquals(firstOvernightCoupon(full, 0).rate(), firstOvernightCoupon(telescopic, 0).rate(), 1.0e-14);
    }

    private OvernightOvernightBasisSwapRateHelper simpleAgainstCompounded(final OvernightIndex base,
            final OvernightIndex other, final boolean telescopicValueDates) {
        return new OvernightOvernightBasisSwapRateHelper(tenBasisPoints, years(1), 2, calendar, FOLLOWING, false,
                base, other, new Handle<YieldTermStructure>(), false, 0, Frequency.Annual, SIMPLE, COMPOUND,
                telescopicValueDates, BACKWARD);
    }

    @Test
    public void testOvernightIborMarginOnIborLeg() {
        final List<BasisSwapQuote> quotes = List.of(new BasisSwapQuote(1, -0.0010), new BasisSwapQuote(2, -0.0012),
                new BasisSwapQuote(5, -0.0015), new BasisSwapQuote(10, -0.0020));
        final Handle<YieldTermStructure> discount = flat(0.005);
        final OvernightIndex baseIndex = new Sofr(flat(0.01));

        final List<RateHelper> helpers = new ArrayList<>();
        for (final BasisSwapQuote q : quotes) {
            helpers.add(new OvernightIborBasisSwapRateHelper(quote(q.basis()), q.tenor(), 2, calendar, FOLLOWING,
                    false, baseIndex, new USDLibor(months(6)), discount, false, 0, null, null, BACKWARD, COMPOUND,
                    false, true, NO_STUBS));
        }
        final IborIndex otherIndex = new USDLibor(months(6), new Handle<>(linearZeros(calendar, helpers)));

        for (final BasisSwapQuote q : quotes) {
            final Schedule s = schedule(q.tenor(), otherIndex.tenor());
            checkFair(q.years(), new OvernightLeg(s, baseIndex).withNotionals(100.0).leg(),
                    new IborLeg(s, otherIndex).withSpreads(q.basis()).withNotionals(100.0).Leg(), discount);
        }
    }
}
