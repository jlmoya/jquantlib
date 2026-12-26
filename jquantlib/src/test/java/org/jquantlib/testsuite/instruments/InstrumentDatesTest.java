/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.indexes.CPI;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.callablebonds.CallableZeroCouponBond;
import org.jquantlib.experimental.fx.DiscountingMtMCrossCurrencyBasisSwapEngine;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.indexes.inflation.YYUKRPI;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.BondForward;
import org.jquantlib.instruments.CPICapFloor;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.CliquetOption;
import org.jquantlib.instruments.ComplexChooserOption;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.ContinuousPartialFixedLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFloatingLookbackOption;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.FaceValueClaim;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.instruments.ForwardRateAgreement;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.FxForward;
import org.jquantlib.instruments.HolderExtensibleOption;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeCms;
import org.jquantlib.instruments.MakeCreditDefaultSwap;
import org.jquantlib.instruments.MakeMultipleResetsSwap;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.MakeSwaption;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.MakeYoYInflationCapFloor;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.OvernightIndexFuture;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.Protection;
import org.jquantlib.instruments.SimpleChooserOption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.VarianceSwap;
import org.jquantlib.instruments.ZeroCouponSwap;
import org.jquantlib.instruments.bonds.ConvertibleZeroCouponBond;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.DateCopies;
import org.jquantlib.testsuite.util.DateCopies.Given;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

/** Instruments and their makers own their dates, as in C++ where a date is a value. */
public class InstrumentDatesTest {

    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;

    private final Calendar target = new Target();
    private final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private final DateCopies copies = new DateCopies();
    private Handle<YieldTermStructure> curve;
    private IborIndex euribor;
    private SwapIndex swapIndex;
    private Estr estr;

    @Before
    public void setUp() {
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        curve = new Handle<YieldTermStructure>(new FlatForward(today.clone(), 0.02, new Actual365Fixed()));
        euribor = new Euribor6M(curve);
        swapIndex = new EuriborSwapIsdaFixA(years(10), curve);
        estr = new Estr(curve);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static EuropeanExercise exercise(final int days) {
        return new EuropeanExercise(new Given().day(days));
    }

    private static Schedule schedule(final Given given) {
        return new Schedule(List.of(given.day(0), given.day(180), given.day(365)));
    }

    @Test
    public void options() {
        copies.check("ComplexChooserOption",
                given -> new ComplexChooserOption(given.day(90), 100.0, 90.0, exercise(365), exercise(400)));
        copies.check("SimpleChooserOption", given -> new SimpleChooserOption(given.day(90), 100.0, exercise(365)));
        copies.check("ContinuousAveragingAsianOption", given -> new ContinuousAveragingAsianOption(
                AverageType.Arithmetic, given.day(-90), call, exercise(365)));
        copies.check("ContinuousPartialFixedLookbackOption",
                given -> new ContinuousPartialFixedLookbackOption(given.day(90), call, exercise(365)));
        copies.check("ContinuousPartialFloatingLookbackOption",
                given -> new ContinuousPartialFloatingLookbackOption(100.0, 1.0, given.day(90),
                        new FloatingTypePayoff(Option.Type.Call), exercise(365)));
        copies.check("ForwardVanillaOption", given -> new ForwardVanillaOption(1.0, given.day(90), call, exercise(365)));
        copies.check("HolderExtensibleOption",
                given -> new HolderExtensibleOption(Option.Type.Call, 1.0, given.day(400), 105.0, call, exercise(365)));
        copies.check("CliquetOption", given -> new CliquetOption(new PercentageStrikePayoff(Option.Type.Call, 1.0),
                exercise(365), List.of(given.day(90), given.day(180))));
        copies.check("DiscreteAveragingAsianOption", given -> new DiscreteAveragingAsianOption(AverageType.Geometric,
                1.0, 0, List.of(given.day(90), given.day(180)), call, exercise(365)));
        copies.check("DiscreteAveragingAsianOption, all fixings", given -> new DiscreteAveragingAsianOption(
                AverageType.Geometric, List.of(given.day(-90), given.day(180)), call, exercise(365), 100.0));
        copies.assertAllOwned();
    }

    @Test
    public void asianArgumentsOwnTheRemainingFixingDates() {
        final Given given = new Given();
        final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(AverageType.Geometric,
                List.of(given.day(-90), given.day(0), given.day(180)), call, exercise(365), 100.0);
        final var args = new DiscreteAveragingAsianOption.ArgumentsImpl();
        option.setupArguments(args);
        args.fixingDates.get(0).addAssign(1);
        args.fixingDates.get(1).addAssign(1);
        option.setupArguments(args);
        assertEquals(List.of(given.day(0), given.day(180)), args.fixingDates);
    }

    private Schedule singlePeriod() {
        final Given given = new Given();
        return new Schedule(List.of(given.day(12), given.day(194)), target, FOLLOWING);
    }

    private static void checkRedemptionDates(final List<List<Date>> dates) {
        for (final List<Date> pair : dates) {
            assertEquals(2, pair.size());
            assertEquals(pair.get(0), pair.get(1));
            pair.get(1).addAssign(1);
        }
        for (final List<Date> pair : dates) {
            assertEquals(pair.get(1), pair.get(0).add(1));
        }
    }

    @Test
    public void nonstandardRedemptionDatesAreIndependentOfCoupons() {
        final Schedule schedule = singlePeriod();
        final Actual360 dc = new Actual360();
        final NonstandardSwap swap = new NonstandardSwap(VanillaSwap.Type.Payer, new double[] {100.0},
                new double[] {100.0}, schedule, new double[] {0.02}, dc, schedule, euribor, 1.0, 0.0, dc, false, true);
        final var args = new NonstandardSwap.ArgumentsImpl();
        swap.setupArguments(args);
        checkRedemptionDates(List.of(args.fixedResetDates, args.floatingResetDates, args.floatingFixingDates));
    }

    @Test
    public void floatFloatRedemptionDatesAreIndependentOfCoupons() {
        final Schedule schedule = singlePeriod();
        final Actual360 dc = new Actual360();
        final FloatFloatSwap swap = new FloatFloatSwap(VanillaSwap.Type.Payer, 100.0, 100.0,
                schedule, euribor, dc, schedule, euribor, dc, false, true);
        final var args = new FloatFloatSwap.ArgumentsImpl();
        swap.setupArguments(args);
        checkRedemptionDates(List.of(args.leg1ResetDates, args.leg1FixingDates, args.leg2ResetDates, args.leg2FixingDates));
    }

    private static void checkValuationDate(final PricingEngine engine, final Date npvDate) {
        engine.calculate();
        final var results = (Instrument.ResultsImpl) engine.getResults();
        assertEquals(npvDate, results.valuationDate);
        results.valuationDate.inc();
        engine.calculate();
        assertEquals(npvDate, results.valuationDate);
    }

    @Test
    public void swapResultsOwnTheirValuationDate() {
        final Date npv = new Given().day(10);
        checkValuationDate(new DiscountingSwapEngine(curve, false, new Date(), npv), npv);
    }

    @Test
    public void crossCurrencyResultsOwnTheirValuationDate() {
        final Date npv = new Given().day(10);
        checkValuationDate(new DiscountingConstNotionalCrossCurrencySwapEngine(new USDCurrency(), curve,
                new EURCurrency(), curve, new Handle<Quote>(new SimpleQuote(1.1)), false, new Date(), npv,
                new Given().day(2)), npv);
    }

    @Test
    public void resettingSwapResultsOwnTheirValuationDate() {
        final Date npv = new Given().day(10);
        checkValuationDate(new DiscountingMtMCrossCurrencyBasisSwapEngine(new USDCurrency(), curve,
                new EURCurrency(), curve, new Handle<Quote>(new SimpleQuote(1.1)), false, new Date(), npv,
                new Given().day(2)), npv);
    }

    @Test
    public void swapsAndForwards() {
        copies.check("CreditDefaultSwap", given -> new CreditDefaultSwap(Protection.Side.Buyer, 100.0, 0.01,
                schedule(given), FOLLOWING, new Actual360(), true, true, given.day(0), new FaceValueClaim(),
                new Actual360(), true, given.day(-1), 3));
        copies.check("CreditDefaultSwap with upfront", given -> new CreditDefaultSwap(Protection.Side.Buyer, 100.0,
                0.05, 0.01, schedule(given), FOLLOWING, new Actual360(), true, true, given.day(0), given.day(2),
                new FaceValueClaim(), new Actual360(), true, given.day(-1), 3));
        copies.check("VarianceSwap", given -> new VarianceSwap(Position.Long, 0.04, 100.0, given.day(0), given.day(365)));
        copies.check("ZeroCouponSwap, payment", given -> new ZeroCouponSwap(VanillaSwap.Type.Payer, 100.0,
                given.day(0), given.day(730), 3.0, euribor, target));
        copies.check("ZeroCouponSwap, rate", given -> new ZeroCouponSwap(VanillaSwap.Type.Payer, 100.0, given.day(0),
                given.day(730), 0.03, new Actual360(), euribor, target));
        copies.check("FxForward", given -> new FxForward(100.0, new EURCurrency(), 110.0, new USDCurrency(),
                given.day(365), true));
        copies.check("FxForward, rate", given -> new FxForward(100.0, new EURCurrency(), new USDCurrency(), 1.1,
                given.day(365), true));
        copies.check("OvernightIndexFuture", given -> new OvernightIndexFuture(estr, given.day(12), given.day(103),
                new Handle<Quote>(), RateAveraging.Type.Compound));
        copies.check("ForwardRateAgreement", given -> new ForwardRateAgreement(euribor, given.day(12), given.day(194),
                Position.Long, 0.02, 100.0, curve));
        copies.check("BondForward", given -> new BondForward(given.day(2), given.day(90), Position.Long, 99.0, 2,
                new Actual365Fixed(), target, FOLLOWING, bond(new Given()), curve, curve));
        copies.check("CPICapFloor", given -> new CPICapFloor(Option.Type.Call, 100.0, given.day(0), 250.0,
                given.day(1800), target, FOLLOWING, target, FOLLOWING, 0.02, new UKRPI(),
                new Period(3, TimeUnit.Months)));
        copies.assertAllOwned();
    }

    private Bond bond(final Given given) {
        final Leg flows = new Leg();
        flows.add(new SimpleCashFlow(100.0, given.day(365)));
        return new Bond(3, target, 100.0, given.day(365), given.day(-10), flows);
    }

    @Test
    public void bonds() {
        copies.check("Bond", this::bond);
        copies.check("CallableZeroCouponBond",
                given -> new CallableZeroCouponBond(3, 100.0, target, given.day(730), new Actual365Fixed()));
        copies.check("ConvertibleZeroCouponBond", given -> new ConvertibleZeroCouponBond(exercise(365), 2.0,
                new CallabilitySchedule(), given.day(-10), 3, new Actual365Fixed(), schedule(given)));
        copies.assertAllOwned();
    }

    @Test
    public void makers() {
        copies.check("MakeCms", given -> new MakeCms(years(5), swapIndex, euribor).withEffectiveDate(given.day(2))
                .withCmsLegFirstDate(given.day(100)).withCmsLegNextToLastDate(given.day(1700))
                .withFloatingLegFirstDate(given.day(101)).withFloatingLegNextToLastDate(given.day(1701)));
        copies.check("MakeCreditDefaultSwap", given -> new MakeCreditDefaultSwap(given.day(1800), 0.01)
                .withProtectionStart(given.day(0)).withUpfrontDate(given.day(3)).withTradeDate(given.day(-1)));
        copies.check("MakeMultipleResetsSwap", given -> new MakeMultipleResetsSwap(years(5), euribor, 2)
                .withEffectiveDate(given.day(2)).withTerminationDate(given.day(1800)));
        copies.check("MakeOIS", given -> new MakeOIS(years(5), estr).withEffectiveDate(given.day(2))
                .withTerminationDate(given.day(1800)));
        copies.check("MakeSwaption",
                given -> new MakeSwaption(swapIndex, given.day(365)).withExerciseDate(given.day(364)));
        copies.check("MakeVanillaSwap", given -> new MakeVanillaSwap(years(5), euribor)
                .withEffectiveDate(given.day(2)).withTerminationDate(given.day(1800))
                .withFixedLegFirstDate(given.day(100)).withFixedLegNextToLastDate(given.day(1700))
                .withFloatingLegFirstDate(given.day(101)).withFloatingLegNextToLastDate(given.day(1701)));
        copies.check("MakeYoYInflationCapFloor", given -> new MakeYoYInflationCapFloor(InflationCapFloor.Type.Cap,
                new YYUKRPI(), 5, target, new Period(3, TimeUnit.Months), CPI.InterpolationType.Flat)
                        .withEffectiveDate(given.day(2)));
        copies.assertAllOwned();
    }
}
