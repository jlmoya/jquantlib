/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.MultipleResetsSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BachelierSwaptionEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdG2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdHullWhiteSwaptionEngine;
import org.jquantlib.pricingengines.swaption.G2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dJamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * A swaption takes any swap of a fixed against a floating leg. The values and messages are those of
 * {@code migration-harness/cpp/probes/instruments/swaption_underlying_probe.cpp}.
 */
public class SwaptionUnderlyingReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Calendar CALENDAR = new Target();
    private static final DayCounter THIRTY360 = new Thirty360(Thirty360.Convention.BondBasis);

    private final ReferenceReader reference = ReferenceReader.load("instruments/swaption_underlying");
    private final ReferenceCheck check = new ReferenceCheck();

    private Date start;
    private Schedule annual;
    private Schedule semiannual;
    private Schedule quarterly;
    private Exercise european;
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        final Date expiry = CALENDAR.advance(TODAY, 1, TimeUnit.Years);
        start = CALENDAR.advance(expiry, 2, TimeUnit.Days);
        annual = schedule(new Period(1, TimeUnit.Years));
        semiannual = schedule(new Period(6, TimeUnit.Months));
        quarterly = schedule(new Period(3, TimeUnit.Months));
        european = new EuropeanExercise(expiry);
        curve = new Handle<>(new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed()));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private Schedule schedule(final Period tenor) {
        return new Schedule(start, CALENDAR.advance(start, 3, TimeUnit.Years), tenor, CALENDAR,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
    }

    private FixedVsFloatingSwap swap(final String kind, final VanillaSwap.Type type, final double spread) {
        final IborIndex euribor3m = new Euribor3M(curve);
        return switch (kind) {
            case "vanilla" -> new VanillaSwap(type, 1.0e6, annual, 0.031, THIRTY360, semiannual, new Euribor6M(curve),
                    spread, new Actual360());
            case "overnight" -> new OvernightIndexedSwap(type, 1.0e6, annual, 0.031, THIRTY360, semiannual,
                    new Eonia(curve), spread, 2);
            case "amortizing" -> new OvernightIndexedSwap(type, new double[] { 1.0e6, 9.0e5, 8.0e5 }, annual, 0.031,
                    THIRTY360, new double[] { 1.0e6, 9.0e5, 8.0e5 }, annual, new Eonia(curve), spread, 2,
                    BusinessDayConvention.Following, null, false, RateAveraging.Type.Compound,
                    Constants.NULL_NATURAL, 0, false);
            case "resets" -> new MultipleResetsSwap(type, 1.0e6, annual, 0.031, THIRTY360, quarterly, euribor3m, 2,
                    spread);
            case "annual resets" -> new MultipleResetsSwap(type, 1.0e6, annual, 0.031, THIRTY360, quarterly,
                    euribor3m, 4, spread);
            default -> throw new AssertionError(kind);
        };
    }

    private void reals(final String name, final JSONObject expected, final String key, final List<Double> actual) {
        final JSONArray values = expected.getJSONArray(key);
        check.same(name + key + ", size", values.length(), actual::size);
        for (int i = 0; i < Math.min(values.length(), actual.size()); ++i) {
            final double x = actual.get(i);
            check.value(name + key + "[" + i + "]", orNull(values.get(i)), () -> x);
        }
    }

    /** A missing number of C++ is "null" in the reference. */
    private static Object orNull(final Object expected) {
        return "null".equals(expected) ? (Object) Constants.NULL_REAL : expected;
    }

    private void arguments(final String name, final JSONObject expected, final FixedVsFloatingSwap swap) {
        final Swaption swaption = new Swaption(swap, european, Settlement.Type.Cash, Settlement.Method.ParYieldCurve);
        final Swaption.ArgumentsImpl a = new Swaption.ArgumentsImpl();
        swaption.setupArguments(a);
        a.validate();
        check.same(name + "payer", expected.get("payer"), () -> a.type == VanillaSwap.Type.Payer);
        check.value(name + "nominal", orNull(expected.get("nominal")), () -> a.nominal);
        reals(name, expected, "fixedNominals", a.fixedNominals);
        reals(name, expected, "fixedCoupons", a.fixedCoupons);
        reals(name, expected, "floatingNominals", a.floatingNominals);
        reals(name, expected, "floatingAccrualTimes", a.floatingAccrualTimes);
        reals(name, expected, "floatingSpreads", a.floatingSpreads);
        reals(name, expected, "floatingCoupons", a.floatingCoupons);
        check.dates(name + "fixedResetDates", expected.get("fixedResetDates"), () -> a.fixedResetDates);
        check.dates(name + "fixedPayDates", expected.get("fixedPayDates"), () -> a.fixedPayDates);
        check.dates(name + "floatingResetDates", expected.get("floatingResetDates"), () -> a.floatingResetDates);
        check.dates(name + "floatingFixingDates", expected.get("floatingFixingDates"), () -> a.floatingFixingDates);
        check.dates(name + "floatingPayDates", expected.get("floatingPayDates"), () -> a.floatingPayDates);
        check.same(name + "legs", expected.get("legs"), () -> a.legs.size());
        check.same(name + "cash", expected.get("cash"), () -> a.settlementType == Settlement.Type.Cash);
        check.same(name + "method", expected.get("method"), () -> a.settlementMethod.ordinal());
        check.date(name + "exercise", expected.get("exercise"), () -> a.exercise.date(0));
        check.same(name + "same swap", expected.get("same swap"), () -> a.swap == swap);
        check.same(name + "same underlying", expected.get("same underlying"), () -> swaption.underlying() == swap);
        check.same(name + "swaption payer", expected.get("swaption payer"),
                () -> swaption.type() == VanillaSwap.Type.Payer);
    }

    private void underlying(final String name, final JSONObject expected, final FixedVsFloatingSwap swap) {
        final FixedVsFloatingSwap u = new Swaption(swap, european).underlying();
        u.setPricingEngine(new DiscountingSwapEngine(curve));
        check.value(name + "NPV", expected.get("NPV"), u::NPV);
        check.value(name + "fairRate", expected.get("fairRate"), u::fairRate);
        check.value(name + "fairSpread", expected.get("fairSpread"), u::fairSpread);
        check.value(name + "fixedLegBPS", expected.get("fixedLegBPS"), u::fixedLegBPS);
        check.value(name + "floatingLegBPS", expected.get("floatingLegBPS"), u::floatingLegBPS);
        check.value(name + "fixedLegNPV", expected.get("fixedLegNPV"), u::fixedLegNPV);
        check.value(name + "floatingLegNPV", expected.get("floatingLegNPV"), u::floatingLegNPV);
        check.value(name + "fixedRate", expected.get("fixedRate"), u::fixedRate);
        check.value(name + "spread", expected.get("spread"), u::spread);
        check.same(name + "index", expected.get("index"), () -> u.iborIndex().name());
        check.same(name + "fixedDayCount", expected.get("fixedDayCount"), () -> u.fixedDayCount().name());
        check.same(name + "no floating day counter", expected.get("no floating day counter"),
                () -> u.floatingDayCount().empty());
        check.same(name + "paymentConvention", expected.get("paymentConvention"),
                () -> u.paymentConvention().ordinal());
        check.dates(name + "fixedSchedule", expected.get("fixedSchedule"), () -> u.fixedSchedule().dates());
        check.dates(name + "floatingSchedule", expected.get("floatingSchedule"), () -> u.floatingSchedule().dates());
    }

    private void nonstandard(final String name, final Object expected, final FixedVsFloatingSwap swap) {
        if (expected instanceof String) {
            check.error(name, expected, () -> new NonstandardSwaption(new Swaption(swap, european)));
            return;
        }
        final NonstandardSwap u = new NonstandardSwaption(new Swaption(swap, european)).underlyingSwap();
        check.values(name + " nominals", ((JSONObject) expected).get("floating nominals"), u::floatingNominal);
        check.values(name + " rates", ((JSONObject) expected).get("fixed rates"), u::fixedRate);
    }

    @Test
    public void anySwap() {
        final HullWhite hullWhite = new HullWhite(curve, 0.05, 0.008);
        final Gsr gsr = new Gsr(curve, List.of(), new double[] { 0.008 }, 0.05);
        final G2 g2 = new G2(curve, 0.05, 0.008, 0.1, 0.006, -0.5);
        final Map<String, PricingEngine> engines = Map.of(
                "black", new BlackSwaptionEngine(curve, 0.25),
                "bachelier", new BachelierSwaptionEngine(curve, 0.008),
                "tree", new TreeSwaptionEngine(hullWhite, 40),
                "jamshidian", new JamshidianSwaptionEngine(hullWhite),
                "gaussian jamshidian", new Gaussian1dJamshidianSwaptionEngine(gsr),
                "gaussian integral", new Gaussian1dSwaptionEngine(gsr, 32, 5.0),
                "g2", new G2SwaptionEngine(g2, 6.0, 64),
                "fd hull white", new FdHullWhiteSwaptionEngine(hullWhite, 20, 20),
                "fd g2", new FdG2SwaptionEngine(g2, 10, 10, 10));
        for (final String name : reference.caseNames()) {
            final String[] parts = name.split("/");
            if (parts.length != 3) {
                continue;
            }
            final Object expected = reference.getCase(name).expectedRaw();
            final VanillaSwap.Type type = parts[1].equals("payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver;
            final FixedVsFloatingSwap swap = swap(parts[0], type, parts[2].contains("jamshidian") ? 0.0 : 0.002);
            switch (parts[2]) {
                case "arguments" -> arguments(name + ", ", (JSONObject) expected, swap);
                case "underlying" -> underlying(name + ", ", (JSONObject) expected, swap);
                case "nonstandard" -> nonstandard(name, expected, swap);
                default -> {
                    final Swaption swaption = new Swaption(swap, european);
                    swaption.setPricingEngine(engines.get(parts[2]));
                    if (expected instanceof String) {
                        check.error(name, expected, swaption::NPV);
                    } else {
                        check.value(name, expected, swaption::NPV);
                    }
                }
            }
        }
        check.assertNoDifference();
    }

    private void broken(final String name, final Consumer<Swaption.ArgumentsImpl> change) {
        final Swaption.ArgumentsImpl a = new Swaption.ArgumentsImpl();
        new Swaption(swap("overnight", VanillaSwap.Type.Payer, 0.0), european).setupArguments(a);
        change.accept(a);
        validate(name, a);
    }

    private void validate(final String name, final Swaption.ArgumentsImpl a) {
        final Object expected = reference.getCase("validate/" + name).expectedRaw();
        if ("no error".equals(expected)) {
            check.same(name, expected, () -> {
                a.validate();
                return "no error";
            });
        } else {
            check.error(name, expected, a::validate);
        }
    }

    @Test
    public void checks() {
        validate("nothing set", new Swaption.ArgumentsImpl());
        final Swaption.ArgumentsImpl noExercise = new Swaption.ArgumentsImpl();
        noExercise.swap = swap("vanilla", VanillaSwap.Type.Payer, 0.0);
        validate("no exercise", noExercise);
        broken("complete", a -> { });
        broken("swap removed", a -> a.swap = null);
        broken("fixed pay dates", a -> a.fixedPayDates.removeLast());
        broken("fixed reset dates", a -> a.fixedResetDates.removeLast());
        broken("fixed coupons", a -> a.fixedCoupons.removeLast());
        broken("floating fixing dates and no swap", a -> {
            a.floatingFixingDates.removeLast();
            a.swap = null;
        });
        broken("floating spreads", a -> a.floatingSpreads.removeLast());
        broken("cash with a physical method", a -> a.settlementType = Settlement.Type.Cash);
        check.error("arguments of a swap", reference.getCase("arguments of a swap").expectedRaw(),
                () -> new Swaption(swap("vanilla", VanillaSwap.Type.Payer, 0.0), european)
                        .setupArguments(new FixedVsFloatingSwap.ArgumentsImpl()));
        check.assertNoDifference();
    }

    @Test
    public void impliedVolatility() {
        final List<Object[]> cases = new ArrayList<>();
        cases.add(new Object[] { "physical", Settlement.Type.Physical, Settlement.Method.PhysicalOTC });
        cases.add(new Object[] { "physical with a cash method", Settlement.Type.Physical,
                Settlement.Method.ParYieldCurve });
        cases.add(new Object[] { "cash with a physical method", Settlement.Type.Cash,
                Settlement.Method.PhysicalOTC });
        for (final Object[] c : cases) {
            final Swaption swaption = new Swaption(swap("overnight", VanillaSwap.Type.Payer, 0.0), european,
                    (Settlement.Type) c[1], (Settlement.Method) c[2]);
            final Object expected = reference.getCase("implied/" + c[0]).expectedRaw();
            if (expected instanceof String) {
                check.error((String) c[0], expected, () -> swaption.impliedVolatility(9000.0, curve, 0.2, 1.0e-12));
            } else {
                check.value((String) c[0], expected, () -> swaption.impliedVolatility(9000.0, curve, 0.2, 1.0e-12));
            }
        }
        check.assertNoDifference();
    }
}
