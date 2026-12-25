/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.swaptions.IrregularSwap;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.AssetSwap;
import org.jquantlib.instruments.BMASwap;
import org.jquantlib.instruments.CPISwap;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.VarianceSwap;
import org.jquantlib.instruments.YearOnYearInflationSwap;
import org.jquantlib.instruments.ZeroCouponInflationSwap;
import org.jquantlib.instruments.ZeroCouponSwap;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swap.TreeVanillaSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * What every result accessor of a swap gives while the swap is alive, after it has expired, when it is alive again,
 * when its engine does not provide leg results, when one leg is over, and after another swap used the same engine: a
 * number, or an exception where the result is null in C++. Reference:
 * {@code migration-harness/cpp/probes/instruments/swap_result_availability_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class SwapResultAvailabilityTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/swap_result_availability");

    private static final Date TODAY = new Date(3, Month.March, 2025);
    private static final Date START = new Date(17, Month.March, 2025);
    private static final Date END = new Date(17, Month.March, 2027);
    private static final Date LATER = new Date(17, Month.September, 2027);

    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;
    private static final VanillaSwap.Type PAYER = VanillaSwap.Type.Payer;

    private final String name;
    private Date savedDate;

    private Handle<YieldTermStructure> forward;
    private Handle<YieldTermStructure> discount;
    private PricingEngine engine;
    private Schedule annual;
    private Schedule semiannual;
    private Schedule quarterly;
    private Schedule monthly;
    private DayCounter thirty360;
    private IborIndex euribor6m;

    public SwapResultAvailabilityTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate();
        new Settings().setEvaluationDate(TODAY);
        forward = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        discount = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, new Actual365Fixed()));
        engine = new DiscountingSwapEngine(discount);
        annual = schedule(START, END, 12);
        semiannual = schedule(START, END, 6);
        quarterly = schedule(START, END, 3);
        monthly = schedule(START, END, 1);
        thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
        euribor6m = new Euribor(new Period(6, TimeUnit.Months), forward);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
        IndexManager.getInstance().clearHistory(ukrpi().name());
    }

    private static Schedule schedule(final Date from, final Date to, final int months) {
        return new Schedule(from, to, new Period(months, TimeUnit.Months), new Target(), MODIFIED, MODIFIED,
                DateGeneration.Rule.Backward, false);
    }

    private static Schedule over() {
        return schedule(new Date(18, Month.December, 2023), new Date(18, Month.December, 2024), 6);
    }

    private static UKRPI ukrpi() {
        return new UKRPI(Frequency.Monthly, false, false);
    }

    /** The results every swap has, and those of its own class. */
    private static Map<String, DoubleSupplier> with(final Swap s, final Map<String, DoubleSupplier> own) {
        final Map<String, DoubleSupplier> out = new TreeMap<>(own);
        out.put("NPV", s::NPV);
        out.put("errorEstimate", s::errorEstimate);
        out.put("npvDateDiscount", s::npvDateDiscount);
        for (int i = 0; i < 2; i++) {
            final int leg = i;
            out.put("legNPV " + i, () -> s.legNPV(leg));
            out.put("legBPS " + i, () -> s.legBPS(leg));
            out.put("startDiscounts " + i, () -> s.startDiscounts(leg));
            out.put("endDiscounts " + i, () -> s.endDiscounts(leg));
        }
        return out;
    }

    private static Map<String, DoubleSupplier> results(final Instrument instrument) {
        return switch (instrument) {
            case VanillaSwap s -> with(s, Map.of("fairRate", s::fairRate, "fairSpread", s::fairSpread,
                    "fixedLegBPS", s::fixedLegBPS, "fixedLegNPV", s::fixedLegNPV,
                    "floatingLegBPS", s::floatingLegBPS, "floatingLegNPV", s::floatingLegNPV));
            case OvernightIndexedSwap s -> with(s, Map.of("fairRate", s::fairRate, "fairSpread", s::fairSpread,
                    "fixedLegBPS", s::fixedLegBPS, "fixedLegNPV", s::fixedLegNPV,
                    "floatingLegBPS", s::overnightLegBPS, "floatingLegNPV", s::overnightLegNPV));
            case MultipleResetsSwap s -> with(s, Map.of("fairRate", s::fairRate, "fairSpread", s::fairSpread,
                    "fixedLegBPS", s::fixedLegBPS, "fixedLegNPV", s::fixedLegNPV,
                    "floatingLegBPS", s::floatingLegBPS, "floatingLegNPV", s::floatingLegNPV));
            case IrregularSwap s -> with(s, Map.of("fairRate", s::fairRate, "fairSpread", s::fairSpread,
                    "fixedLegBPS", s::fixedLegBPS, "fixedLegNPV", s::fixedLegNPV,
                    "floatingLegBPS", s::floatingLegBPS, "floatingLegNPV", s::floatingLegNPV));
            case BMASwap s -> with(s, Map.of("liborLegBPS", s::liborLegBPS, "liborLegNPV", s::liborLegNPV,
                    "fairLiborFraction", s::fairLiborFraction, "fairLiborSpread", s::fairLiborSpread,
                    "bmaLegBPS", s::bmaLegBPS, "bmaLegNPV", s::bmaLegNPV));
            case FloatFloatSwap s -> with(s, Map.of("fairSpread1", s::fairSpread1, "fairSpread2", s::fairSpread2));
            case ZeroCouponSwap s -> with(s, Map.of("fixedLegNPV", s::fixedLegNPV, "floatingLegNPV",
                    s::floatingLegNPV, "fairFixedPayment", s::fairFixedPayment));
            case AssetSwap s -> with(s, Map.of("fairSpread", s::fairSpread, "floatingLegBPS", s::floatingLegBPS,
                    "floatingLegNPV", s::floatingLegNPV, "fairCleanPrice", s::fairCleanPrice,
                    "fairNonParRepayment", s::fairNonParRepayment));
            case CPISwap s -> with(s, Map.of("fairRate", s::fairRate, "fairSpread", s::fairSpread,
                    "fixedLegNPV", s::fixedLegNPV, "floatLegNPV", s::floatLegNPV));
            case YearOnYearInflationSwap s -> with(s, Map.of("fairRate", s::fairRate, "fairSpread", s::fairSpread,
                    "fixedLegNPV", s::fixedLegNPV, "yoyLegNPV", s::yoyLegNPV));
            case ZeroCouponInflationSwap s -> with(s, Map.of("fairRate", s::fairRate, "fixedLegBPS", s::fixedLegBPS,
                    "fixedLegNPV", s::fixedLegNPV, "inflationLegNPV", s::inflationLegNPV));
            case VarianceSwap s -> Map.of("NPV", s::NPV, "variance", s::variance);
            default -> throw new AssertionError("unexpected instrument " + instrument.getClass());
        };
    }

    private VanillaSwap vanilla(final VanillaSwap.Type type, final double nominal, final Schedule fixed) {
        return new VanillaSwap(type, nominal, fixed, 0.025, thirty360, semiannual, euribor6m, 0.001,
                new Actual360());
    }

    private OvernightIndexedSwap overnight(final Schedule fixed) {
        final double[] nominals = { 100.0 };
        return new OvernightIndexedSwap(PAYER, nominals, fixed, 0.025, new Actual360(), nominals, annual,
                new Sofr(forward));
    }

    private AssetSwap assetSwap(final boolean par) {
        final FixedRateBond bond = new FixedRateBond(2, 100.0, schedule(new Date(18, Month.March, 2024), END, 12),
                new double[] { 0.04 }, thirty360, MODIFIED, 100.0, new Date(18, Month.March, 2024));
        return new AssetSwap(true, bond, 98.5, euribor6m, 0.001, null, new Actual360(), par, 1.0,
                Constants.NULL_REAL, new Date());
    }

    private ZeroCouponInflationSwap zeroCouponInflation(final double rate) {
        final UKRPI ukrpi = ukrpi();
        ukrpi.addFixing(new Date(1, Month.March, 2020), 292.6, true);
        ukrpi.addFixing(new Date(1, Month.February, 2025), 394.0, true);
        return new ZeroCouponInflationSwap(ZeroCouponInflationSwap.Type.Payer, 100.0,
                new Date(16, Month.June, 2020), new Date(16, Month.May, 2025), new UnitedKingdom(), MODIFIED,
                new Actual365Fixed(), rate, ukrpi, new Period(3, TimeUnit.Months), CPI.InterpolationType.Flat);
    }

    private Instrument instrument(final String kind) {
        return switch (kind) {
            case "VanillaSwap" -> vanilla(PAYER, 100.0, annual);
            case "OvernightIndexedSwap" -> overnight(annual);
            case "MultipleResetsSwap" -> new MultipleResetsSwap(PAYER, 100.0, annual, 0.025, thirty360, monthly,
                    new Euribor(new Period(1, TimeUnit.Months), forward), 3);
            case "BMASwap" -> new BMASwap(BMASwap.Type.Payer, 100.0, quarterly, 0.75, 0.001,
                    new USDLibor(new Period(3, TimeUnit.Months), forward), new Actual360(), quarterly,
                    new BMAIndex(forward), new Actual360());
            case "IrregularSwap" -> new IrregularSwap(PAYER,
                    new FixedRateLeg(annual, thirty360).withNotionals(100.0).withCouponRates(0.025).Leg(),
                    new IborLeg(semiannual, euribor6m).withNotionals(100.0).withPaymentDayCounter(new Actual360())
                            .Leg());
            case "FloatFloatSwap" -> new FloatFloatSwap(PAYER, 100.0, 100.0, semiannual, euribor6m,
                    new Actual360(), quarterly, new Euribor(new Period(3, TimeUnit.Months), forward),
                    new Actual360(), false, false, 1.0, 0.0, Constants.NULL_REAL, Constants.NULL_REAL, 1.0, 0.0,
                    Constants.NULL_REAL, Constants.NULL_REAL, null, null);
            case "ZeroCouponSwap" -> new ZeroCouponSwap(PAYER, 100.0, START, END, 5.0, euribor6m, new Target(),
                    BusinessDayConvention.Following, 0);
            case "AssetSwap par" -> assetSwap(true);
            case "AssetSwap market" -> assetSwap(false);
            case "CPISwap" -> new CPISwap(CPISwap.Type.Payer, 100.0, true, 0.001, new Actual360(), semiannual,
                    MODIFIED, 2, euribor6m, 0.01, 290.0, new Actual365Fixed(), annual, MODIFIED,
                    new Period(3, TimeUnit.Months), ukrpi());
            case "YearOnYearInflationSwap" -> new YearOnYearInflationSwap(YearOnYearInflationSwap.Type.Payer,
                    100.0, annual, 0.025, new Actual365Fixed(), annual, new YoYInflationIndex(ukrpi()),
                    new Period(3, TimeUnit.Months), CPI.InterpolationType.Flat, 0.001, new Actual365Fixed(),
                    new UnitedKingdom());
            case "ZeroCouponInflationSwap" -> zeroCouponInflation(0.03);
            case "ZeroCouponInflationSwap without rate" -> zeroCouponInflation(0.0);
            case "VarianceSwap" -> new VarianceSwap(Position.Long, 0.04, 50000.0, START, END);
            default -> throw new AssertionError("unexpected instrument " + kind);
        };
    }

    private static void moveTo(final Date date, final Instrument instrument) {
        new Settings().setEvaluationDate(date);
        instrument.update();
    }

    /** Brings the instrument of a case into its state, by the same steps as the probe. */
    private Instrument inState(final String kind, final String state) {
        final Instrument instrument = instrument(kind);
        instrument.setPricingEngine(engine);
        switch (state) {
            case "alive" -> {
            }
            case "expired" -> {
                if (REFERENCE.caseNames().contains(kind + "/alive")) {
                    instrument.NPV();
                }
                moveTo(LATER, instrument);
            }
            case "alive again" -> {
                moveTo(LATER, instrument);
                instrument.NPV();
                moveTo(TODAY, instrument);
            }
            case "later npv date" -> instrument.setPricingEngine(
                    new DiscountingSwapEngine(discount, null, new Date(), new Date(10, Month.March, 2025)));
            case "fixed leg over" -> {
                final Instrument over = kind.equals("VanillaSwap") ? vanilla(PAYER, 100.0, over())
                        : overnight(over());
                over.setPricingEngine(engine);
                return over;
            }
            case "engine without leg results" -> instrument.setPricingEngine(new TreeVanillaSwapEngine(
                    (VanillaSwap) instrument, new HullWhite(discount, 0.1, 0.01), 20, new Handle<>()));
            case "first of two with one engine", "second of two with one engine" -> {
                final VanillaSwap other = vanilla(VanillaSwap.Type.Receiver, 700.0, annual);
                other.setPricingEngine(engine);
                instrument.NPV();
                other.NPV();
                return state.startsWith("first") ? instrument : other;
            }
            default -> throw new AssertionError("unexpected state " + state);
        }
        return instrument;
    }

    @Test
    public void matchesCpp() {
        final int slash = name.indexOf('/');
        final Map<String, DoubleSupplier> java = results(inState(name.substring(0, slash), name.substring(slash + 1)));
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final List<String> wrong = new ArrayList<>();
        for (final String accessor : cpp.keySet()) {
            String actual;
            boolean same;
            final Object expected = cpp.get(accessor);
            try {
                final double x = java.get(accessor).getAsDouble();
                actual = Double.toString(x);
                same = switch (expected.toString()) {
                    case "nan" -> Double.isNaN(x);
                    case "inf" -> x == Double.POSITIVE_INFINITY;
                    case "-inf" -> x == Double.NEGATIVE_INFINITY;
                    case "not available" -> false;
                    default -> Tolerance.tight(x, ((Number) expected).doubleValue());
                };
            } catch (final LibraryException e) {
                actual = "not available";
                same = actual.equals(expected);
            }
            if (!same) {
                wrong.add(accessor + ": " + actual + ", C++ " + expected);
            }
        }
        assertEquals(java.keySet().size() - (cpp.has("NPV") ? 0 : 1), cpp.length());
        assertTrue(wrong.toString(), wrong.isEmpty());
    }
}
