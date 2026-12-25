package org.jquantlib.testsuite.pricingengines.capfloor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.math.Constants;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionlet;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionletAdapter;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The date from which the Black and Bachelier cap/floor engines measure the time to each fixing, against C++. Reference:
 * {@code migration-harness/cpp/probes/python/pe_capfloorexpiry.cpp}.
 */
public class CapFloorExpiryReferenceTest {

    private static final Date TODAY = new Date(15, Month.January, 2024);
    private static final Date SPOT = new Date(17, Month.January, 2024);
    private static final Date EFFECTIVE = new Date(18, Month.January, 2024); // fixes on 16 January
    private static final String[] TYPES = {"cap", "floor", "collar"};

    private final ReferenceReader reference = ReferenceReader.load("python/pe_capfloorexpiry");
    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        IndexManager.getInstance().clearHistories();
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    private Object cpp(final String name) {
        return reference.getCase(name).expectedRaw();
    }

    private static Handle<YieldTermStructure> curveAt(final Date d) {
        return new Handle<YieldTermStructure>(new FlatForward(d, 0.031, new Actual365Fixed()));
    }

    private static Leg floatingLeg(final Handle<YieldTermStructure> curve) {
        return new MakeCapFloor(CapFloor.Type.Cap, new Period(2, TimeUnit.Years), new Euribor3M(curve), 0.03)
                .withNominal(1.0e6).withEffectiveDate(EFFECTIVE, false).value().floatingLeg();
    }

    private static CapFloor instrument(final String type, final Leg leg) {
        final CapFloor.Type t = "cap".equals(type) ? CapFloor.Type.Cap
                : "floor".equals(type) ? CapFloor.Type.Floor : CapFloor.Type.Collar;
        return new CapFloor(t, leg, new ArrayList<>(Arrays.asList(0.03)), new ArrayList<>(Arrays.asList(0.025)), null,
                null);
    }

    private void compare(final String name, final CapFloor capFloor, final PricingEngine engine) {
        final JSONObject expected = (JSONObject) cpp(name);
        check.value(name + " npv", expected.get("npv"), capFloor::NPV);
        final CapFloor.ResultsImpl results = (CapFloor.ResultsImpl) engine.getResults();
        for (final String key : expected.keySet()) {
            if ("vega".equals(key)) {
                check.value(name + " vega", expected.get(key), () -> (Double) results.result("vega"));
            } else if (!"npv".equals(key)) {
                final JSONArray values = new JSONArray();
                for (final Object v : expected.getJSONArray(key)) {
                    values.put(v == JSONObject.NULL ? Double.valueOf(Constants.NULL_REAL) : v);
                }
                check.values(name + " " + key, values, () -> (double[]) results.result(key));
            }
        }
        check.same(name + " has deviations", expected.has("optionletsStdDev"),
                () -> results.additionalResults().containsKey("optionletsStdDev"));
    }

    private void price(final String name, final String type, final Leg leg, final PricingEngine engine) {
        final CapFloor capFloor = instrument(type, leg);
        capFloor.setPricingEngine(engine);
        if (cpp(name) instanceof String) {
            check.error(name, cpp(name), capFloor::NPV);
        } else {
            compare(name, capFloor, engine);
        }
    }

    @Test
    public void timeRunsFromTheDateOfTheVolatility() {
        for (final Date date : new Date[] {new Date(10, Month.January, 2024), TODAY, SPOT}) {
            final Handle<YieldTermStructure> curve = curveAt(date);
            final Leg leg = floatingLeg(curve);
            final String[] models = {"black", "black_act360", "black_shifted", "bachelier"};
            final PricingEngine[] engines = {new BlackCapFloorEngine(curve, 0.20),
                    new BlackCapFloorEngine(curve, 0.20, new Actual360()),
                    new BlackCapFloorEngine(curve, 0.15, new Actual365Fixed(), 0.01),
                    new BachelierCapFloorEngine(curve, 0.006)};
            for (int i = 0; i < models.length; i++) {
                final String name = "curve_" + date.dayOfMonth() + "jan_" + models[i] + "_";
                for (final String type : TYPES) {
                    price(name + type, type, leg, engines[i]);
                }
                final CapFloor atm = new MakeCapFloor(CapFloor.Type.Cap, new Period(2, TimeUnit.Years),
                        new Euribor3M(curve)).withPricingEngine(engines[i]).value();
                final JSONObject expected = (JSONObject) cpp(name + "atm");
                check.value(name + "atm strike", expected.get("strike"), () -> atm.capRates().get(0));
                check.value(name + "atm npv", expected.get("npv"), atm::NPV);
            }
        }
        check.assertNoDifference();
    }

    private static Handle<OptionletVolatilityStructure> constant(final double volatility, final VolatilityType type,
            final double shift) {
        return new Handle<OptionletVolatilityStructure>(
                new ConstantOptionletVolatility(new Date(10, Month.January, 2024), new Target(),
                        BusinessDayConvention.Following, volatility, new Actual365Fixed(), type, shift));
    }

    private static Handle<OptionletVolatilityStructure> smile(final Handle<YieldTermStructure> curve) {
        final List<List<Handle<? extends Quote>>> quotes = new ArrayList<>();
        final List<List<Double>> strikes = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            final List<Handle<? extends Quote>> row = new ArrayList<>();
            for (int j = 0; j < 3; j++) {
                row.add(new Handle<Quote>(new SimpleQuote(0.25 - 0.01 * i - 0.02 * j)));
            }
            quotes.add(row);
            strikes.add(Arrays.asList(0.02, 0.03, 0.04));
        }
        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(new StrippedOptionlet(0, new Target(),
                BusinessDayConvention.Following, new Euribor3M(curve),
                Arrays.asList(new Date(15, Month.April, 2024), new Date(15, Month.October, 2024),
                        new Date(15, Month.April, 2025), new Date(15, Month.October, 2025)),
                strikes, quotes, new Actual365Fixed(), VolatilityType.ShiftedLognormal, 0.0));
        adapter.enableExtrapolation();
        return new Handle<OptionletVolatilityStructure>(adapter);
    }

    @Test
    public void enginesOnAVolatilityStructure() {
        final Handle<YieldTermStructure> spot = curveAt(SPOT);
        final Leg leg = floatingLeg(spot);
        final Handle<OptionletVolatilityStructure> smile = smile(spot);
        for (final String type : TYPES) {
            price("surface_black_" + type, type, leg,
                    new BlackCapFloorEngine(spot, constant(0.20, VolatilityType.ShiftedLognormal, 0.0)));
            price("surface_black_shifted_" + type, type, leg,
                    new BlackCapFloorEngine(spot, constant(0.15, VolatilityType.ShiftedLognormal, 0.01)));
            price("surface_bachelier_" + type, type, leg,
                    new BachelierCapFloorEngine(spot, constant(0.006, VolatilityType.Normal, 0.0)));
            price("surface_smile_" + type, type, leg, new BlackCapFloorEngine(spot, smile));
        }
        construct("black_same_shift",
                () -> new BlackCapFloorEngine(spot, constant(0.15, VolatilityType.ShiftedLognormal, 0.01), 0.01));
        construct("black_other_shift",
                () -> new BlackCapFloorEngine(spot, constant(0.15, VolatilityType.ShiftedLognormal, 0.01), 0.02));
        construct("black_normal_vol", () -> new BlackCapFloorEngine(spot, constant(0.006, VolatilityType.Normal, 0.0)));
        construct("bachelier_lognormal_vol",
                () -> new BachelierCapFloorEngine(spot, constant(0.20, VolatilityType.ShiftedLognormal, 0.0)));
        check.assertNoDifference();
    }

    private void construct(final String name, final Supplier<PricingEngine> engine) {
        final Object cpp = cpp("construct_" + name);
        if ("ok".equals(cpp)) {
            check.same(name, true, () -> engine.get() != null);
        } else {
            check.error(name, cpp, engine::get);
        }
    }

    @Test
    public void aPricedCapFollowsTheQuoteAndTheEvaluationDate() {
        final Handle<YieldTermStructure> spot = curveAt(SPOT);
        final SimpleQuote volatility = new SimpleQuote(0.20);
        final CapFloor cap = instrument("cap", floatingLeg(spot));
        final PricingEngine engine =
                new BlackCapFloorEngine(spot, new Handle<Quote>(volatility), new Actual365Fixed());
        cap.setPricingEngine(engine);
        compare("moving_before", cap, engine);
        volatility.setValue(0.25);
        compare("moving_quote", cap, engine);
        new Euribor3M(spot).addFixing(new Date(16, Month.January, 2024), 0.0391);
        new Settings().setEvaluationDate(new Date(5, Month.February, 2024));
        compare("moving_date", cap, engine);
        check.assertNoDifference();
    }

    @Test
    public void aSeasonedCapNeedsTheFixingsOfCouponsNotYetPaid() {
        final String[] names = {"seasoned_18oct", "seasoned_1nov"};
        final Date[] dates = {new Date(18, Month.October, 2024), new Date(1, Month.November, 2024)};
        for (int i = 0; i < names.length; i++) {
            new Settings().setEvaluationDate(dates[i]);
            final Handle<YieldTermStructure> curve = curveAt(dates[i]);
            final Leg leg = floatingLeg(curve);
            price(names[i] + "_no_fixings", "cap", leg, new BlackCapFloorEngine(curve, 0.20));
            new Euribor3M(curve).addFixing(new Date(16, Month.October, 2024), 0.0322);
            price(names[i] + "_last_fixing", "cap", leg, new BlackCapFloorEngine(curve, 0.20));
            new Euribor3M(curve).addFixing(new Date(16, Month.July, 2024), 0.0368);
            for (final String type : TYPES) {
                price(names[i] + "_" + type, type, leg, new BlackCapFloorEngine(curve, 0.20));
            }
            IndexManager.getInstance().clearHistories();
        }
        check.assertNoDifference();
    }
}
