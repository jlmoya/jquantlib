/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.capfloor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionlet;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionletAdapter;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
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
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The cap/floor engines on a volatility structure with its own type and displacement, against C++. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/capfloor/cap_floor_engine_displacement_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class CapFloorEngineDisplacementTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/capfloor/cap_floor_engine_displacement");
    private static final Date TODAY = new Date(15, Month.February, 2027);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final String name;
    private Handle<YieldTermStructure> curve;
    private Euribor6M index;

    public CapFloorEngineDisplacementTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void buildCurve() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        index = new Euribor6M(curve);
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final Handle<OptionletVolatilityStructure> vol = volatility(in);
        if (!cpp.getString("error").isEmpty()) {
            final LibraryException e = assertThrows(LibraryException.class, () -> engine(in, vol));
            assertEquals(cpp.getString("error"), e.getMessage());
            return;
        }
        final PricingEngine engine = engine(in, vol);
        if (cpp.has("displacement")) {
            assertEquals(cpp.getDouble("displacement"), ((BlackCapFloorEngine) engine).displacement(), 0.0);
        }
        final Leg leg = new MakeCapFloor(CapFloor.Type.Cap, new Period(5, TimeUnit.Years), index, 0.035,
                new Period(0, TimeUnit.Days)).value().floatingLeg();
        check("cap", new CapFloor(CapFloor.Type.Cap, leg, strike(0.035), curve, engine), cpp);
        check("floor", new CapFloor(CapFloor.Type.Floor, leg, strike(0.02), curve, engine), cpp);
        check("collar", new CapFloor(CapFloor.Type.Collar, leg, strike(0.035), strike(0.02), curve, engine), cpp);
    }

    /** A list that CapFloor can extend to all periods. */
    private static List<Double> strike(final double strike) {
        return new ArrayList<>(List.of(strike));
    }

    private PricingEngine engine(final JSONObject in, final Handle<OptionletVolatilityStructure> vol) {
        if (name.startsWith("bachelier/")) {
            return new BachelierCapFloorEngine(curve, vol);
        }
        return in.isNull("given") ? new BlackCapFloorEngine(curve, vol)
                : new BlackCapFloorEngine(curve, vol, in.getDouble("given"));
    }

    private Handle<OptionletVolatilityStructure> volatility(final JSONObject in) {
        final JSONArray vols = in.getJSONArray("volatilities");
        final List<Double> strikes = new ArrayList<>();
        for (int j = 0; j < in.getJSONArray("strikes").length(); j++) {
            strikes.add(in.getJSONArray("strikes").getDouble(j));
        }
        final List<Date> dates = new ArrayList<>();
        final List<List<Handle<? extends Quote>>> quotes = new ArrayList<>();
        for (int i = 0; i < vols.length(); i++) {
            dates.add(new Target().adjust(TODAY.add(new Period(2 * i + 1, TimeUnit.Years))));
            final List<Handle<? extends Quote>> row = new ArrayList<>();
            for (int j = 0; j < strikes.size(); j++) {
                final double v = vols.getJSONArray(i).getDouble(j) * in.getDouble("scale");
                row.add(new Handle<Quote>(new SimpleQuote(v)));
            }
            quotes.add(row);
        }
        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(StrippedOptionlet.ofUniformStrikes(0,
                new Target(), BusinessDayConvention.Following, index, dates, strikes, quotes, new Actual365Fixed(),
                in.getBoolean("normal") ? VolatilityType.Normal : VolatilityType.ShiftedLognormal,
                in.getDouble("displacement")));
        adapter.enableExtrapolation();
        return new Handle<OptionletVolatilityStructure>(adapter);
    }

    private static void check(final String what, final CapFloor instrument, final JSONObject cpp) {
        final JSONObject expected = cpp.getJSONObject("results").getJSONObject(what);
        check(what + " NPV", instrument.NPV(), expected.getDouble("npv"));
        check(what + " vega", Arrays.stream((double[]) instrument.result("optionletsVega")).sum(),
                expected.getDouble("vega"));
        final double[] deltas = (double[]) instrument.result("optionletsDelta");
        assertEquals(expected.getJSONArray("deltas").length(), deltas.length);
        for (int i = 0; i < deltas.length; i++) {
            check(what + " delta " + i, deltas[i], expected.getJSONArray("deltas").getDouble(i));
        }
    }

    private static void check(final String what, final double java, final double cpp) {
        assertTrue(what + " " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }
}
