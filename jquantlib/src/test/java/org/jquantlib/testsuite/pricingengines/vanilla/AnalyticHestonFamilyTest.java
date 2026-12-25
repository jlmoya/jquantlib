package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Collection;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.CalibratedModel;
import org.jquantlib.model.equity.BatesDetJumpModel;
import org.jquantlib.model.equity.BatesDoubleExpModel;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticH1HWEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.ComplexLogFormula;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.Integration;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonHullWhiteEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticPDFHestonEngine;
import org.jquantlib.pricingengines.vanilla.BatesDetJumpEngine;
import org.jquantlib.pricingengines.vanilla.BatesDoubleExpDetJumpEngine;
import org.jquantlib.pricingengines.vanilla.BatesDoubleExpEngine;
import org.jquantlib.pricingengines.vanilla.BatesEngine;
import org.jquantlib.pricingengines.vanilla.COSHestonEngine;
import org.jquantlib.pricingengines.vanilla.HestonExpansionEngine;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The semi-analytic engines around the Heston model, one case per constructor, before and after the parameters of the
 * model changed; see analytic_heston_family_probe. The number of evaluations shows that both sides use the same formula
 * and integration.
 */
@RunWith(Parameterized.class)
public class AnalyticHestonFamilyTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/vanilla/analytic_heston_family");
    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();

    private final String name;

    public AnalyticHestonFamilyTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static Collection<String> cases() {
        return REFERENCE.caseNames();
    }

    /** Sets theta, kappa, sigma, rho and v0, as a calibration does. */
    private static <M extends CalibratedModel> M calibrated(final M model, final boolean changed) {
        if (changed) {
            final Array p = model.params();
            final double[] values = { 0.06, 1.5, 0.3, -0.4, 0.05 };
            for (int i = 0; i < values.length; ++i) {
                p.set(i, values[i]);
            }
            model.setParams(p);
        }
        return model;
    }

    private static PricingEngine engine(final String which, final boolean changed) {
        final Handle<Quote> s0 = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.05, DC));
        final Handle<YieldTermStructure> q = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, DC));
        final HestonProcess process = new HestonProcess(r, q, s0, 0.04, 1.0, 0.05, 0.4, -0.6);
        final BatesProcess jumps = new BatesProcess(r, q, s0, 0.04, 1.0, 0.05, 0.4, -0.6, 0.3, -0.1, 0.15);
        final HestonModel heston = calibrated(new HestonModel(process), changed);
        final BatesModel bates = calibrated(new BatesModel(jumps), changed);
        final BatesDetJumpModel detJump = calibrated(new BatesDetJumpModel(jumps, 0.8, 0.2), changed);
        final BatesDoubleExpModel doubleExp = calibrated(new BatesDoubleExpModel(process, 0.3, 0.1, 0.12, 0.4), changed);
        final BatesDoubleExpModel.BatesDoubleExpDetJumpModel doubleExpDetJump = calibrated(
                new BatesDoubleExpModel.BatesDoubleExpDetJumpModel(process, 0.3, 0.1, 0.12, 0.4, 0.8, 0.2), changed);
        final HullWhite hullWhite = new HullWhite(r, 0.1, 0.01);

        final String kind = which.substring(0, which.indexOf('/'));
        final String variant = which.substring(which.indexOf('/') + 1);
        switch (kind) {
        case "laguerre":
            return new AnalyticHestonEngine(heston, ComplexLogFormula.valueOf(variant), Integration.gaussLaguerre(144));
        case "trapezoid":
            return new AnalyticHestonEngine(heston, ComplexLogFormula.valueOf(variant), Integration.discreteTrapezoid(200));
        case "lobatto":
            return new AnalyticHestonEngine(heston, ComplexLogFormula.valueOf(variant),
                    Integration.gaussLobatto(Constants.NULL_REAL, 1e-10), 1e-12, -0.3);
        case "exp_sinh":
            return new AnalyticHestonEngine(heston, ComplexLogFormula.valueOf(variant), Integration.expSinh());
        default:
            break;
        }
        if (kind.startsWith("integration_")) {
            final Integration integration = switch (kind.substring("integration_".length())) {
            case "discrete_simpson" -> Integration.discreteSimpson(200);
            case "discrete_simpson_odd" -> Integration.discreteSimpson(201);
            case "kronrod" -> Integration.gaussKronrod(1e-8, 10000);
            case "simpson" -> Integration.simpson(1e-8, 100000);
            case "adaptive_trapezoid" -> Integration.trapezoid(1e-7, 100000);
            case "legendre" -> Integration.gaussLegendre(128);
            case "chebyshev" -> Integration.gaussChebyshev(128);
            case "chebyshev2nd" -> Integration.gaussChebyshev2nd(128);
            default -> throw new IllegalArgumentException(which);
            };
            return new AnalyticHestonEngine(heston, ComplexLogFormula.valueOf(variant), integration);
        }
        return switch (which) {
        case "heston/default" -> new AnalyticHestonEngine(heston);
        case "heston/order" -> new AnalyticHestonEngine(heston, 64);
        case "heston/tolerance" -> new AnalyticHestonEngine(heston, 1e-8, 100000);
        case "bates/default" -> new BatesEngine(bates);
        case "bates/tolerance" -> new BatesEngine(bates, 1e-8, 100000);
        case "bates_det_jump/default" -> new BatesDetJumpEngine(detJump);
        case "bates_det_jump/tolerance" -> new BatesDetJumpEngine(detJump, 1e-8, 100000);
        case "bates_double_exp/default" -> new BatesDoubleExpEngine(doubleExp);
        case "bates_double_exp/tolerance" -> new BatesDoubleExpEngine(doubleExp, 1e-8, 100000);
        case "bates_double_exp_det_jump/default" -> new BatesDoubleExpDetJumpEngine(doubleExpDetJump);
        case "bates_double_exp_det_jump/tolerance" -> new BatesDoubleExpDetJumpEngine(doubleExpDetJump, 1e-8, 100000);
        case "hull_white/default" -> new AnalyticHestonHullWhiteEngine(heston, hullWhite);
        case "hull_white/tolerance" -> new AnalyticHestonHullWhiteEngine(heston, hullWhite, 1e-8, 100000);
        case "h1hw/default" -> new AnalyticH1HWEngine(heston, hullWhite, 0.3);
        case "h1hw/tolerance" -> new AnalyticH1HWEngine(heston, hullWhite, 0.3, 1e-8, 100000);
        case "cos/default" -> new COSHestonEngine(heston);
        case "cos/terms" -> new COSHestonEngine(heston, 12.0, 100);
        case "expansion/LPP2" -> new HestonExpansionEngine(heston, HestonExpansionEngine.Formula.LPP2);
        case "expansion/LPP3" -> new HestonExpansionEngine(heston, HestonExpansionEngine.Formula.LPP3);
        case "expansion/Forde" -> new HestonExpansionEngine(heston, HestonExpansionEngine.Formula.Forde);
        case "pdf/default" -> new AnalyticPDFHestonEngine(heston);
        default -> throw new IllegalArgumentException(which);
        };
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final PricingEngine engine = engine(in.getString("engine"), in.getBoolean("changed"));
        final JSONArray expected = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        for (int i = 0; i < 2; ++i) {
            final String option = i == 0 ? "call" : "put";
            final VanillaOption o = new VanillaOption(i == 0 ? new PlainVanillaPayoff(Option.Type.Call, 110.0)
                    : new PlainVanillaPayoff(Option.Type.Put, 85.0), new EuropeanExercise(TODAY.add(365)));
            o.setPricingEngine(engine);
            final JSONObject e = expected.getJSONObject(i);
            if (e.has("error")) {
                try {
                    final double npv = o.NPV();
                    fail(option + ": C++ throws \"" + e.getString("error") + "\", got " + npv);
                } catch (final RuntimeException expectedError) {
                    continue;
                }
            }
            if (e.isNull("npv")) {
                // C++ returns NaN: the H1-HW expansion takes the root of a negative number for these parameters.
                // In Java NaN stands for a missing result.
                assertThrows(option, LibraryException.class, o::NPV);
                assertTrue(option, Double.isNaN(((OneAssetOption.ResultsImpl) engine.getResults()).value));
            } else {
                check(option, e.getDouble("npv"), o.NPV());
            }
            if (e.has("evaluations")) {
                assertEquals(option + " evaluations", e.getInt("evaluations"), ((AnalyticHestonEngine) engine).numberOfEvaluations());
            }
        }
    }

    private void check(final String what, final double expected, final double actual) {
        assertTrue(name + " " + what + ": expected " + expected + ", got " + actual, Tolerance.tight(actual, expected));
    }
}
