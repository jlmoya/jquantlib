package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collection;
import java.util.List;

import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.Dividend;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.utilities.FdmQuantoHelper;
import org.jquantlib.model.CalibratedModel;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.FdHestonBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonDoubleBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonRebateEngine;
import org.jquantlib.pricingengines.vanilla.FdBatesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonHullWhiteVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.MakeFdCIRVanillaEngine;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The finite-difference engines around the Heston model, and the Black-Scholes and CIR engines with a quanto helper;
 * see fd_heston_family_probe.
 */
@RunWith(Parameterized.class)
public class FdHestonFamilyTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/vanilla/fd_heston_family");
    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();

    private final String name;

    public FdHestonFamilyTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static Collection<String> cases() {
        return REFERENCE.caseNames();
    }

    private static final FdmSchemeDesc SCHEME = FdmSchemeDesc.Hundsdorfer();

    private final SimpleQuote spot = new SimpleQuote(100.0);
    private final Handle<Quote> s0 = new Handle<Quote>(spot);
    private final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.05, DC));
    private final Handle<YieldTermStructure> q = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, DC));

    private HestonModel heston(final boolean changed) {
        return calibrated(new HestonModel(new HestonProcess(r, q, s0, 0.04, 1.0, 0.05, 0.4, -0.6)), changed);
    }

    /** Sets theta, kappa, sigma, rho and v0, and for Bates nu, delta and lambda, as a calibration does. */
    private static <M extends CalibratedModel> M calibrated(final M model, final boolean changed) {
        if (changed) {
            final Array p = model.params();
            final double[] values = { 0.06, 1.5, 0.3, -0.4, 0.05, -0.05, 0.2, 0.4 };
            for (int i = 0; i < p.size(); ++i) {
                p.set(i, values[i]);
            }
            model.setParams(p);
        }
        return model;
    }

    private GeneralizedBlackScholesProcess blackScholes() {
        return new GeneralizedBlackScholesProcess(s0, q, r, new Handle<BlackVolTermStructure>(new BlackVarianceCurve(TODAY,
                new Date[] { TODAY.add(90), TODAY.add(180), TODAY.add(365), TODAY.add(730) },
                new double[] { 0.18, 0.21, 0.25, 0.27 }, DC)));
    }

    private static DividendSchedule dividends(final JSONObject in) {
        final DividendSchedule schedule = new DividendSchedule();
        if (in.getBoolean("dividends")) {
            schedule.addAll(Dividend.DividendVector(List.of(TODAY.add(100), TODAY.add(250)), List.of(3.0, 2.0)));
        }
        return schedule;
    }

    private FdmQuantoHelper quanto(final JSONObject in) {
        return !in.getBoolean("quanto") ? null : new FdmQuantoHelper(r.currentLink(), new FlatForward(TODAY, 0.03, DC),
                new BlackConstantVol(TODAY, new NullCalendar(), 0.15, DC), -0.4, 1.1);
    }

    private static LocalVolTermStructure leverage(final JSONObject in) {
        if (!in.getBoolean("leverage")) {
            return null;
        }
        final double[] times = { 0.1, 0.5, 1.0, 2.0 };
        final double[] strikes = { 50.0, 75.0, 100.0, 125.0, 150.0, 200.0 };
        final Matrix values = new Matrix(strikes.length, times.length);
        for (int i = 0; i < strikes.length; ++i) {
            for (int j = 0; j < times.length; ++j) {
                values.set(i, j, 0.8 + 0.004 * Math.abs(strikes[i] - 100.0) + 0.05 * times[j]);
            }
        }
        return new FixedLocalVolSurface(TODAY, times, strikes, values, DC,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation, FixedLocalVolSurface.Extrapolation.ConstantExtrapolation);
    }

    private static Exercise exercise(final boolean american) {
        return american ? new AmericanExercise(TODAY, TODAY.add(365)) : new EuropeanExercise(TODAY.add(365));
    }

    private static VanillaOption put(final boolean american) {
        return new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, 105.0), exercise(american));
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final Object expected = REFERENCE.getCase(name).expectedRaw();
        if (in.has("steps")) {
            checkStrikes(in, (JSONArray) expected);
        } else if (in.getString("engine").equals("process")) {
            checkProcess(heston(in.getBoolean("changed")).process(), (JSONObject) expected);
        } else {
            checkResults("", (JSONObject) expected, option(in));
        }
    }

    private OneAssetOption option(final JSONObject in) {
        final boolean changed = in.getBoolean("changed");
        final double mixing = in.getDouble("mixing");
        final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 95.0);
        final OneAssetOption option;
        final PricingEngine engine;
        switch (in.getString("engine")) {
        case "vanilla":
            option = put(in.getBoolean("american"));
            engine = new FdHestonVanillaEngine(heston(changed), dividends(in), quanto(in), 20, 40, 15, 2, SCHEME, leverage(in), mixing);
            break;
        case "barrier":
            option = new BarrierOption(BarrierType.valueOf(in.getString("type")), in.getDouble("barrier"), 2.0, call, exercise(false));
            engine = new FdHestonBarrierEngine(heston(changed), dividends(in), 20, 40, 15, 2, SCHEME, leverage(in), mixing);
            break;
        case "rebate":
            option = new BarrierOption(BarrierType.valueOf(in.getString("type")), in.getDouble("barrier"), 2.0, call, exercise(false));
            engine = new FdHestonRebateEngine(heston(changed), dividends(in), 20, 40, 15, 2, SCHEME, leverage(in), mixing);
            break;
        case "double_barrier":
            option = new DoubleBarrierOption(DoubleBarrierType.KnockOut, 80.0, 130.0, 2.0, call, exercise(false));
            engine = new FdHestonDoubleBarrierEngine(heston(changed), 20, 40, 15, 2, SCHEME, leverage(in), mixing);
            break;
        case "hull_white":
            option = put(true);
            engine = new FdHestonHullWhiteVanillaEngine(heston(changed), new HullWhiteProcess(r, 0.1, 0.01), dividends(in), 0.3,
                    10, 25, 10, 8, 0, in.getBoolean("control_variate"), SCHEME);
            break;
        case "bates":
            option = put(in.getBoolean("american"));
            engine = new FdBatesVanillaEngine(calibrated(new BatesModel(
                    new BatesProcess(r, q, s0, 0.04, 1.0, 0.05, 0.4, -0.6, 0.3, -0.1, 0.15)), changed), dividends(in), 20, 40, 15, 2, SCHEME);
            break;
        case "black_scholes":
            option = put(true);
            engine = new FdBlackScholesVanillaEngine(blackScholes(), dividends(in), quanto(in), 30, 50, 2, FdmSchemeDesc.Douglas(),
                    in.getBoolean("local_vol"), -Constants.NULL_REAL,
                            FdBlackScholesVanillaEngine.CashDividendModel.Spot);
            break;
        case "cir":
            option = put(true);
            final MakeFdCIRVanillaEngine builder = new MakeFdCIRVanillaEngine(new CoxIngersollRossProcess(1.2, 0.03, 0.05, 0.03), blackScholes(), 0.1)
                    .withTGrid(20).withXGrid(40).withRGrid(15).withQuantoHelper(quanto(in));
            engine = (in.getBoolean("dividends")
                    ? builder.withCashDividends(List.of(TODAY.add(100), TODAY.add(250)), List.of(3.0, 2.0)) : builder).value();
            break;
        default:
            throw new IllegalArgumentException(in.getString("engine"));
        }
        option.setPricingEngine(engine);
        return option;
    }

    private void checkStrikes(final JSONObject in, final JSONArray expected) {
        final double[] strikes = { 80.0, 100.0, 120.0 };
        final PricingEngine engine;
        if (in.getString("engine").equals("vanilla")) {
            final FdHestonVanillaEngine fd = new FdHestonVanillaEngine(heston(false), 20, 40, 15, 2, SCHEME);
            fd.enableMultipleStrikesCaching(strikes);
            engine = fd;
        } else {
            final FdHestonHullWhiteVanillaEngine fd = new FdHestonHullWhiteVanillaEngine(heston(false),
                    new HullWhiteProcess(r, 0.1, 0.01), 0.3, 10, 25, 10, 8, 0, true, SCHEME);
            fd.enableMultipleStrikesCaching(strikes);
            engine = fd;
        }
        for (int i = 0; i < expected.length(); ++i) {
            final JSONObject step = in.getJSONArray("steps").getJSONObject(i);
            spot.setValue(step.getDouble("spot"));
            final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(
                    step.getBoolean("call") ? Option.Type.Call : Option.Type.Put, step.getDouble("strike")), exercise(step.getBoolean("american")));
            option.setPricingEngine(engine);
            checkResults("step " + i + " ", expected.getJSONObject(i), option);
        }
    }

    private void checkProcess(final HestonProcess process, final JSONObject expected) {
        check("theta", expected.getDouble("theta"), process.theta());
        check("kappa", expected.getDouble("kappa"), process.kappa());
        check("sigma", expected.getDouble("sigma"), process.sigma());
        check("rho", expected.getDouble("rho"), process.rho());
        check("v0", expected.getDouble("v0"), process.v0());
        final double[][] draws = { { 0.3, -0.8 }, { -1.2, 1.5 }, { 0.7, -2.0 } };
        Array x = process.initialValues();
        for (int i = 0; i < draws.length; ++i) {
            x = process.evolve(0.1, x, 0.25, new Array(draws[i]));
            check("path " + 2 * i, expected.getJSONArray("path").getDouble(2 * i), x.get(0));
            check("path " + (2 * i + 1), expected.getJSONArray("path").getDouble(2 * i + 1), x.get(1));
        }
    }

    private void checkResults(final String step, final JSONObject expected, final OneAssetOption option) {
        check(step + "npv", expected.getDouble("npv"), option.NPV());
        check(step + "delta", expected.getDouble("delta"), option.delta());
        check(step + "gamma", expected.getDouble("gamma"), option.gamma());
        // Theta is the difference of two values divided by 0.99/365, so it carries their rounding 369 times.
        // One ulp in v0 moves C++ theta by up to 3.93e-12 absolute, and by 1.6373e-13 for rebates.
        final double theta = expected.getDouble("theta");
        final double thetaLimit;
        if (name.startsWith("rebate/")) {
            thetaLimit = 1.64e-13;
        } else if (name.startsWith("strikes/") || name.startsWith("cir/")) {
            thetaLimit = 2.62e-12;
        } else {
            thetaLimit = Math.min(4e-12, Math.max(1e-14, 1e-12 * Math.abs(theta)));
        }
        assertEquals(name + " " + step + "theta", theta, option.theta(), thetaLimit);
    }

    private void check(final String what, final double expected, final double actual) {
        assertTrue(name + " " + what + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }
}
