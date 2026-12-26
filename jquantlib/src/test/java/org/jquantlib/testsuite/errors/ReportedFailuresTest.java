/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.errors;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.experimental.finitedifferences.FdmDupire1dOp;
import org.jquantlib.experimental.finitedifferences.FdmZabrOp;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.products.pathwise.MarketModelPathwiseCashRebate;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.BjerksundStenslandApproximationEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.experimental.fx.DeltaVolQuote;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;

import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.BlackVolTimeExtrapolation;
import org.jquantlib.termstructures.volatilities.equityfx.BlackVolatilitySurfaceDelta;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper1;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Inputs that C++ refuses with an error must be refused here too, not logged and then priced. Reference:
 * {@code migration-harness/cpp/probes/errors/reported_failures_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class ReportedFailuresTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("errors/reported_failures");
    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();

    private final String name;

    public ReportedFailuresTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (name.startsWith("fails/")) {
            try {
                run(name.substring("fails/".length()));
            } catch (final LibraryException e) {
                assertTrue("message: " + e.getMessage(), e.getMessage().contains(in.getString("phrase")));
                return;
            }
            fail("C++ refuses this with: " + expected.getString("message"));
        } else if (name.startsWith("optionlet_stripper/dont_throw/")) {
            checkVolatilities(expected.getJSONArray("volatilities"), stripper(in.getInt("max_iter"), true));
        } else if (name.startsWith("heston_limit/")) {
            final double limit = AnalyticHestonEngine.Integration.andersenPiterbargIntegrationLimit(
                    in.getDouble("c_inf"), in.getDouble("epsilon"), in.getDouble("v0"), in.getDouble("t"));
            assertTrue("limit " + limit + ", C++ " + expected.getDouble("limit"),
                    Tolerance.tight(limit, expected.getDouble("limit")));
        } else {
            final double stdDev = BlackFormula.blackFormulaImpliedStdDev(Option.Type.Call, in.getDouble("strike"),
                    in.getDouble("forward"), expected.getDouble("price"), in.getDouble("discount"),
                    in.getDouble("displacement"), Constants.NULL_REAL, 1.0e-12);
            assertTrue("standard deviation " + stdDev + ", C++ " + expected.getDouble("std_dev"),
                    Tolerance.loose(stdDev, expected.getDouble("std_dev")));
        }
    }

    private static void run(final String what) {
        switch (what) {
        case "bjerksund_stensland/call" -> american(Option.Type.Call, -0.05, -0.02);
        case "bjerksund_stensland/put" -> american(Option.Type.Put, -0.02, -0.05);
        case "gauss_lobatto/odd_function" -> new GaussLobattoIntegral(1000, 1e-10, 1e-6, true).op(x -> x, -1.0, 1.0);
        case "fdm_dupire/apply_direction" -> dupire().applyDirection(1, new Array(5).fill(1.0));
        case "fdm_dupire/solve_splitting" -> dupire().solveSplitting(1, new Array(5).fill(1.0), 0.1);
        case "fdm_zabr/apply_direction" -> zabr().applyDirection(2, new Array(25).fill(1.0));
        case "fdm_zabr/solve_splitting" -> zabr().solveSplitting(2, new Array(25).fill(1.0), 0.1);
        case "pathwise_cash_rebate/suggested_numeraires" -> new MarketModelPathwiseCashRebate(
                new EvolutionDescription(new double[] { 0.5, 1.0, 1.5 }), new double[] { 0.5, 1.0 },
                new Matrix(1, 2).fill(1.0), 1).suggestedNumeraires();
        case "delta_surface/put" -> deltaSurface(-1.5, 0.25, DeltaVolQuote.AtmType.AtmDeltaNeutral);
        case "delta_surface/atm" -> deltaSurface(-0.25, 0.25, DeltaVolQuote.AtmType.AtmPutCall50);
        case "delta_surface/call" -> deltaSurface(-0.25, 1.5, DeltaVolQuote.AtmType.AtmDeltaNeutral);
        case "optionlet_stripper/too_few_iterations" -> stripper(3, false).optionletVolatilities(0);
        default -> throw new IllegalArgumentException(what);
        }
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, DC));
    }

    private static void american(final Option.Type type, final double r, final double q) {
        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)), flat(q), flat(r),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), 0.20, DC)));
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, 100.0),
                new AmericanExercise(TODAY, TODAY.add(365)));
        option.setPricingEngine(new BjerksundStenslandApproximationEngine(process));
        option.NPV();
    }

    private static FdmDupire1dOp dupire() {
        return new FdmDupire1dOp(new FdmMesherComposite(new Uniform1dMesher(0.1, 1.0, 5)), new Array(5).fill(0.2));
    }

    private static FdmZabrOp zabr() {
        return new FdmZabrOp(new FdmMesherComposite(new Uniform1dMesher(0.1, 1.0, 5), new Uniform1dMesher(0.1, 1.0, 5)),
                0.7, 0.3, -0.2, 1.0);
    }

    private static void deltaSurface(final double putDelta, final double callDelta,
            final DeltaVolQuote.AtmType atmType) {
        new BlackVolatilitySurfaceDelta(TODAY, new Date[] { TODAY.add(365), TODAY.add(730) },
                new double[] { putDelta }, new double[] { callDelta }, true, new Matrix(2, 3).fill(0.10), DC,
                new Target(), new Handle<Quote>(new SimpleQuote(1.1)), flat(0.02), flat(0.01),
                DeltaVolQuote.DeltaType.Spot, atmType, null,
                BlackVolatilitySurfaceDelta.SmileInterpolationMethod.Linear, false,
                BlackVolTimeExtrapolation.Type.FlatVolatility, new Period(0, TimeUnit.Days),
                DeltaVolQuote.DeltaType.Fwd, DeltaVolQuote.AtmType.AtmDeltaNeutral, null)
                .blackVol(TODAY.add(365), 1.1);
    }

    private static OptionletStripper1 stripper(final int maxIter, final boolean dontThrow) {
        final double[] strikes = { 0.02, 0.03, 0.05 };
        final Matrix vols = new Matrix(3, 3);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                vols.set(i, j, 0.30 - 0.03 * i - 2.0 * strikes[j]);
            }
        }
        final List<Period> tenors = List.of(new Period(1, TimeUnit.Years), new Period(2, TimeUnit.Years),
                new Period(3, TimeUnit.Years));
        final CapFloorTermVolSurface surface = new CapFloorTermVolSurface(TODAY, new Target(),
                BusinessDayConvention.Following, tenors, strikes, vols, DC);
        return new OptionletStripper1(surface, new Euribor6M(flat(0.035)), Constants.NULL_REAL, 1.0e-6, maxIter,
                new Handle<YieldTermStructure>(), VolatilityType.ShiftedLognormal, 0.0, dontThrow, null);
    }

    private static void checkVolatilities(final JSONArray expected, final OptionletStripper1 stripper) {
        for (int i = 0; i < expected.length(); i++) {
            for (int j = 0; j < expected.getJSONArray(i).length(); j++) {
                final double cpp = expected.getJSONArray(i).getDouble(j);
                final double java = stripper.optionletVolatilities(i).get(j);
                assertTrue("volatility " + i + ", " + j + ": " + java + ", C++ " + cpp, Tolerance.loose(java, cpp));
            }
        }
    }
}
