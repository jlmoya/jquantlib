/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.swaption;

import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swap.DiscretizedSwap;
import org.jquantlib.pricingengines.swaption.BachelierSwaptionEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.pricingengines.swaption.BlackStyleSwaptionEngine.CashAnnuityModel;
import org.jquantlib.pricingengines.swaption.G2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dJamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Swaption engines on vanilla and overnight-indexed swaps. References:
 * {@code migration-harness/cpp/probes/pricingengines/swaption/black_style_swaptions_probe.cpp} and
 * {@code overnight_swaptions_probe.cpp}.
 */
public class SwaptionEnginesReferenceTest {

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final DayCounter ACT365 = new Actual365Fixed();
    private static final DayCounter THIRTY360 = new Thirty360(Thirty360.Convention.BondBasis);
    private static final Calendar CALENDAR = new Target();

    private final ReferenceCheck check = new ReferenceCheck();
    private final Date expiry = CALENDAR.advance(TODAY, 1, TimeUnit.Years);
    private final Date start = CALENDAR.advance(expiry, 2, TimeUnit.Days);
    private final Schedule annual = schedule(new Period(1, TimeUnit.Years));
    private final Schedule semiannual = schedule(new Period(6, TimeUnit.Months));
    private final Exercise european = new EuropeanExercise(expiry);

    private SimpleQuote rate;
    private Handle<YieldTermStructure> discount;
    private IborIndex euribor;
    private Eonia eonia;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        rate = new SimpleQuote(0.03);
        final Handle<YieldTermStructure> forward =
                new Handle<>(new FlatForward(TODAY.clone(), new Handle<Quote>(rate), ACT365));
        discount = new Handle<>(new FlatForward(TODAY.add(2), 0.02, ACT365));
        euribor = new Euribor6M(forward);
        eonia = new Eonia(forward);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private Schedule schedule(final Period tenor) {
        return new Schedule(start, CALENDAR.advance(start, 5, TimeUnit.Years), tenor, CALENDAR,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
    }

    private VanillaSwap vanilla(final VanillaSwap.Type type, final double fixedRate, final double spread) {
        return new VanillaSwap(type, 1.0e6, annual, fixedRate, THIRTY360, semiannual, euribor, spread,
                euribor.dayCounter());
    }

    private OvernightIndexedSwap overnight(final VanillaSwap.Type type, final double fixedRate, final double spread) {
        return new OvernightIndexedSwap(type, 1.0e6, annual, fixedRate, THIRTY360, eonia, spread);
    }

    private Handle<SwaptionVolatilityStructure> surface(final VolatilityType type) {
        final boolean normal = type == VolatilityType.Normal;
        final double unit = normal ? 0.01 : 0.3;
        return new Handle<>(new SwaptionVolatilityMatrix(CALENDAR, BusinessDayConvention.Following,
                List.of(new Period(6, TimeUnit.Months), new Period(2, TimeUnit.Years)),
                List.of(new Period(2, TimeUnit.Years), new Period(7, TimeUnit.Years)),
                new Matrix(new double[][] { { unit, 0.9 * unit }, { 0.8 * unit, 0.7 * unit } }), ACT365, false, type,
                normal ? null : new Matrix(new double[][] { { 0.01, 0.02 }, { 0.015, 0.025 } })));
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<Quote>(new SimpleQuote(value));
    }

    @Test
    public void blackStyleEngines() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/swaption/black_style_swaptions");
        final Map<String, PricingEngine> engines = Map.of(
                "black", new BlackSwaptionEngine(discount, 0.25),
                "black shifted", new BlackSwaptionEngine(discount, quote(0.25), ACT365, 0.01,
                        CashAnnuityModel.SwapRate),
                "black surface", new BlackSwaptionEngine(discount, surface(VolatilityType.ShiftedLognormal),
                        CashAnnuityModel.SwapRate),
                "bachelier", new BachelierSwaptionEngine(discount, 0.008),
                "bachelier swap rate", new BachelierSwaptionEngine(discount, quote(0.008), ACT365,
                        CashAnnuityModel.SwapRate),
                "bachelier surface", new BachelierSwaptionEngine(discount, surface(VolatilityType.Normal),
                        CashAnnuityModel.SwapRate));
        final Settlement.Method[] methods = { Settlement.Method.PhysicalOTC, Settlement.Method.PhysicalCleared,
                Settlement.Method.CollateralizedCashPrice, Settlement.Method.ParYieldCurve };
        for (final String name : reference.caseNames()) {
            if (!name.startsWith("price/")) {
                continue;
            }
            final ReferenceReader.Case c = reference.getCase(name);
            final int settlement = c.inputs().getInt("settlement");
            final double spread = c.inputs().getDouble("spread");
            final VanillaSwap.Type type =
                    settlement % 2 == 0 ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver;
            final Settlement.Type delivery = settlement < 2 ? Settlement.Type.Physical : Settlement.Type.Cash;
            final Swaption swaption = c.inputs().getBoolean("overnight")
                    ? new Swaption(overnight(type, 0.031, spread), european, delivery, methods[settlement])
                    : new Swaption(vanilla(type, 0.031, spread), european, delivery, methods[settlement]);
            swaption.setPricingEngine(engines.get(name.split("/")[1]));
            final JSONObject expected = (JSONObject) c.expectedRaw();
            check.value(name, expected.get("NPV"), swaption::NPV);
            check.date(name + ", valuation date", expected.get("valuationDate"), swaption::valuationDate);
            final JSONObject additional = expected.getJSONObject("additional");
            for (final String key : additional.keySet()) {
                check.value(name + ", " + key, additional.get(key),
                        () -> ((Number) swaption.additionalResults().get(key)).doubleValue());
            }
            check.same(name + ", number of additional results", additional.length(),
                    () -> swaption.additionalResults().size());
        }
        check.assertNoDifference();
    }

    private void price(final Swaption swaption, final PricingEngine engine) {
        swaption.setPricingEngine(engine);
        swaption.NPV();
    }

    @Test
    public void refusals() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/swaption/black_style_swaptions");
        final VanillaSwap swap = vanilla(VanillaSwap.Type.Payer, 0.031, 0.0);
        final PricingEngine black = new BlackSwaptionEngine(discount, 0.25);
        final Date later = CALENDAR.advance(TODAY, 3, TimeUnit.Years);
        final Date from = CALENDAR.advance(later, 2, TimeUnit.Days);
        final Map<String, Runnable> refused = Map.of(
                "exercise after start", () -> price(new Swaption(swap, new EuropeanExercise(start.add(1))), black),
                "bermudan", () -> price(new Swaption(swap, new BermudanExercise(new Date[] { expiry })), black),
                "beyond the surface", () -> {
                    final Schedule s = new Schedule(from, from.add(new Period(5, TimeUnit.Years)),
                            new Period(6, TimeUnit.Months), CALENDAR, BusinessDayConvention.Following,
                            BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
                    price(new Swaption(new VanillaSwap(VanillaSwap.Type.Payer, 1.0e6, s, 0.03, THIRTY360, s, euribor,
                            0.0, euribor.dayCounter()), new EuropeanExercise(later)),
                            new BlackSwaptionEngine(discount, surface(VolatilityType.ShiftedLognormal)));
                },
                "lognormal for bachelier",
                () -> new BachelierSwaptionEngine(discount, surface(VolatilityType.ShiftedLognormal)),
                "normal for black", () -> new BlackSwaptionEngine(discount, surface(VolatilityType.Normal)),
                "cash without method", () -> price(new Swaption(swap, european, Settlement.Type.Cash), black),
                "physical with par yield", () -> price(new Swaption(swap, european, Settlement.Type.Physical,
                        Settlement.Method.ParYieldCurve), black));
        for (final String name : reference.caseNames()) {
            if (name.startsWith("error/")) {
                check.error(name, reference.getCase(name).expectedRaw(), refused.get(name.substring(6)));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void impliedVolatility() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/swaption/black_style_swaptions");
        for (final boolean overnight : new boolean[] { false, true }) {
            final Swaption swaption = overnight
                    ? new Swaption(overnight(VanillaSwap.Type.Payer, 0.031, 0.0), european)
                    : new Swaption(vanilla(VanillaSwap.Type.Payer, 0.031, 0.0), european);
            final String name = "implied/" + (overnight ? 1 : 0) + "/";
            check.value(name + "lognormal", reference.getCase(name + "lognormal").expectedRaw(),
                    () -> swaption.impliedVolatility(12000.0, discount, 0.2, 1.0e-12, 100, 1.0e-7, 4.0));
            check.value(name + "shifted", reference.getCase(name + "shifted").expectedRaw(),
                    () -> swaption.impliedVolatility(12000.0, discount, 0.2, 1.0e-12, 100, 1.0e-7, 4.0,
                            VolatilityType.ShiftedLognormal, 0.02, Swaption.PriceType.Forward));
            check.value(name + "normal", reference.getCase(name + "normal").expectedRaw(),
                    () -> swaption.impliedVolatility(12000.0, discount, 0.01, 1.0e-12, 100, 1.0e-7, 4.0,
                            VolatilityType.Normal));
            check.value(name + "normal forward", reference.getCase(name + "normal forward").expectedRaw(),
                    () -> swaption.impliedVolatility(12000.0, discount, 0.01, 1.0e-12, 100, 1.0e-7, 4.0,
                            VolatilityType.Normal, 0.0, Swaption.PriceType.Forward));
        }
        check.assertNoDifference();
    }

    private static final class Counter implements Observer {
        private int count = 0;

        @Override
        public void update() {
            ++count;
        }

        private int next() {
            final int result = count;
            count = 0;
            return result;
        }
    }

    @Test
    public void notifications() {
        final JSONArray expected = (JSONArray) ReferenceReader.load("pricingengines/swaption/black_style_swaptions")
                .getCase("notifications").expectedRaw();
        final VanillaSwap underlying = vanilla(VanillaSwap.Type.Payer, 0.031, 0.0);
        final Swaption swaption = new Swaption(underlying, european);
        final SimpleQuote volatility = new SimpleQuote(0.25);
        swaption.setPricingEngine(BlackSwaptionEngine.fromVolQuote(discount, new Handle<Quote>(volatility)));
        final Counter counter = new Counter();
        swaption.addObserver(counter);
        check.value("NPV", expected.get(0), swaption::NPV);
        check.same("heard of the calculation", expected.get(1), counter::next);
        rate.setValue(0.031);
        check.same("heard of the rate", expected.get(2), () -> counter.next() > 0);
        check.value("NPV with the new rate", expected.get(3), swaption::NPV);
        volatility.setValue(0.26);
        check.same("heard of the volatility", expected.get(4), () -> counter.next() > 0);
        check.value("NPV with the new volatility", expected.get(5), swaption::NPV);
        new Settings().setEvaluationDate(expiry.add(1));
        check.same("heard of the date", expected.get(6), () -> counter.next() > 0);
        check.value("NPV of the expired swaption", expected.get(7), swaption::NPV);
        underlying.setPricingEngine(new DiscountingSwapEngine(discount));
        check.same("heard of the swap when expired", expected.get(8), () -> counter.next() > 0);
        new Settings().setEvaluationDate(TODAY.clone());
        check.value("NPV when alive again", expected.get(9), swaption::NPV);
        check.assertNoDifference();
    }

    @Test
    public void overnightSwapInOtherEngines() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/swaption/overnight_swaptions");
        final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(TODAY.clone(), 0.03, ACT365));
        final Eonia index = new Eonia(curve);
        final HullWhite hullWhite = new HullWhite(curve, 0.05, 0.008);
        final Gsr gsr = new Gsr(curve, List.of(), new double[] { 0.008 }, 0.05);
        final G2 g2 = new G2(curve, 0.05, 0.008, 0.1, 0.006, -0.5);
        final Exercise bermudan = new BermudanExercise(new Date[] { expiry, annual.date(1).sub(3),
                annual.date(2).sub(2), annual.date(3).add(2) });
        final double[] constant = { 1.0e6 };
        final double[] sameForAll = { 1.0e6, 1.0e6, 1.0e6, 1.0e6, 1.0e6 };
        final double[] amortizing = { 1.0e6, 9.0e5, 8.0e5 };
        for (final String name : reference.caseNames()) {
            final Object expected = reference.getCase(name).expectedRaw();
            if (!name.contains("/")) {
                continue;
            }
            final VanillaSwap.Type type =
                    name.startsWith("payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver;
            final double[] nominals = name.endsWith("amortizing") ? amortizing
                    : name.endsWith("same nominals") ? sameForAll : constant;
            final double spread = name.endsWith("spread") || name.endsWith("tree european")
                    || name.endsWith("tree bermudan") || name.endsWith("gaussian integral") || name.endsWith("/g2")
                    ? 0.002 : 0.0;
            final boolean tree = name.contains("tree");
            final boolean integral = name.contains("integral");
            final Swaption swaption = new Swaption(new OvernightIndexedSwap(type, nominals, annual, 0.031, THIRTY360,
                    nominals, semiannual, index, spread, 2, BusinessDayConvention.Following, null, false,
                    RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false),
                    integral || tree && !name.endsWith("european") ? bermudan : european);
            swaption.setPricingEngine(tree ? new TreeSwaptionEngine(hullWhite, 40)
                    : integral ? new Gaussian1dSwaptionEngine(gsr, 32, 5.0)
                    : name.contains("/g2") ? new G2SwaptionEngine(g2, 6.0, 64)
                    : name.contains("gaussian") ? new Gaussian1dJamshidianSwaptionEngine(gsr)
                            : new JamshidianSwaptionEngine(hullWhite));
            if (expected instanceof String) {
                check.error(name, expected, swaption::NPV);
            } else {
                check.value(name, expected, swaption::NPV);
            }
        }
        final Swaption swaption = new Swaption(new OvernightIndexedSwap(VanillaSwap.Type.Payer, constant, annual,
                0.031, THIRTY360, constant, semiannual, index, 0.0, 2, BusinessDayConvention.Following, null, false,
                RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false), european);
        check.error("g2 without model", reference.getCase("g2 without model").expectedRaw(),
                () -> price(swaption, new G2SwaptionEngine(null, 6.0, 64)));
        check.value("g2 with a negative range", reference.getCase("g2 with a negative range").expectedRaw(), () -> {
            swaption.setPricingEngine(new G2SwaptionEngine(g2, -6.0, 64));
            return swaption.NPV();
        });
        check.error("g2 without intervals", reference.getCase("g2 without intervals").expectedRaw(),
                () -> price(swaption, new G2SwaptionEngine(g2, 6.0, 0)));
        check.error("discretized swap without nominal",
                reference.getCase("discretized swap without nominal").expectedRaw(), () -> {
                    final VanillaSwap.ArgumentsImpl arguments = new VanillaSwap.ArgumentsImpl();
                    new VanillaSwap(VanillaSwap.Type.Payer, 1.0e6, annual, 0.031, THIRTY360, semiannual,
                            new Euribor6M(curve), 0.0, new Actual360()).setupArguments(arguments);
                    arguments.nominal = Constants.NULL_REAL;
                    final DiscretizedSwap asset = new DiscretizedSwap(arguments, TODAY, ACT365);
                    final List<Double> times = asset.mandatoryTimes();
                    asset.initialize(hullWhite.tree(new TimeGrid(times, 20)), times.getLast());
                    asset.rollback(0.0);
                });
        check.assertNoDifference();
    }
}
