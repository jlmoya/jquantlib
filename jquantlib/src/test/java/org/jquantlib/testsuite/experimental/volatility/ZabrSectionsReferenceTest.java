/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.volatility;

import java.util.Locale;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.experimental.volatility.ZabrModel;
import org.jquantlib.experimental.volatility.ZabrSmileSection;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.instruments.Option;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The ZABR model for several strikes at once, and the four evaluations of its smile section. Reference:
 * {@code migration-harness/cpp/probes/experimental/volatility/zabr_sections_probe.cpp}.
 */
public class ZabrSectionsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/volatility/zabr_sections");
    private static final double[] STRIKES = {-0.01, 0.0, 1e-7, 0.005, 0.02, 0.03, 0.035, 0.06, 0.3, 0.65};
    private static final double[] GAMMAS = {0.6, 1.0, 1.4};
    private static final String[] NAMES = {"0.600000", "1.000000", "1.400000"};

    private final ReferenceCheck check = new ReferenceCheck();

    private static JSONObject reference(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static ZabrModel model(final double beta, final double gamma) {
        return new ZabrModel(5.0, 0.03, 0.08, beta, 0.20, -0.30, gamma);
    }

    private static double[] parameters(final double gamma) {
        return new double[] {0.08, 0.70, 0.20, -0.30, gamma};
    }

    @Test
    public void severalStrikesShareOneGrid() {
        final double[] k = {0.0005, 0.01, 0.02, 0.03, 0.04, 0.08, 0.35};
        for (int i = 0; i < GAMMAS.length; i++) {
            final String name = "model, gamma " + NAMES[i];
            final JSONObject cpp = reference(name);
            final ZabrModel m = model(0.70, GAMMAS[i]);
            check.values(name + " lognormal", cpp.get("lognormal"), () -> m.lognormalVolatility(k));
            check.values(name + " normal", cpp.get("normal"), () -> m.normalVolatility(k));
            check.values(name + " local", cpp.get("local"), () -> m.localVolatility(k));
            check.values(name + " fd", cpp.get("fd"), () -> m.fdPrice(k));
            check.value(name + " fd, one strike", cpp.get("fdOne"), () -> m.fdPrice(0.02));
        }
        check.assertNoDifference();
    }

    private void compare(final String name, final double tolerance, final ZabrSmileSection section) {
        final JSONObject cpp = reference(name);
        compare(name + " call", cpp.getJSONArray("call"), tolerance, k -> section.optionPrice(k, Option.Type.Call));
        compare(name + " put", cpp.getJSONArray("put"), tolerance, k -> section.optionPrice(k, Option.Type.Put, 0.9));
        compare(name + " volatility", cpp.getJSONArray("volatility"), tolerance, section::volatility);
        check.value(name + " atmLevel", cpp.get("atmLevel"), section::atmLevel);
        check.value(name + " minStrike", cpp.get("minStrike"), section::minStrike);
        check.value(name + " maxStrike", cpp.get("maxStrike"), section::maxStrike);
    }

    private void compare(final String what, final JSONArray cpp, final double tolerance,
            final DoubleUnaryOperator f) {
        for (int i = 0; i < STRIKES.length; i++) {
            final double k = STRIKES[i];
            if (cpp.get(i) instanceof String) {
                check.error(what + " " + k, cpp.get(i), () -> f.applyAsDouble(k));
            } else {
                check.value(what + " " + k, cpp.get(i), tolerance, () -> f.applyAsDouble(k));
            }
        }
    }

    @Test
    public void smileSections() {
        for (int i = 0; i < GAMMAS.length; i++) {
            final double[] p = parameters(GAMMAS[i]);
            final String gamma = ", gamma " + NAMES[i];
            compare("lognormal" + gamma, Tolerance.TIGHT_REL,
                    new ZabrSmileSection(5.0, 0.03, p, Evaluation.ShortMaturityLognormal));
            compare("normal" + gamma, Tolerance.TIGHT_REL,
                    new ZabrSmileSection(5.0, 0.03, p, Evaluation.ShortMaturityNormal));
            // The put below zero is extrapolated: C++ itself moves it by 1.8e-10 of its value for one ulp of a parameter
            compare("local" + gamma, 2.0e-10, new ZabrSmileSection(5.0, 0.03, p, Evaluation.LocalVolatility));
        }
        // The damping steps end with an iterative solver, so the prices of C++ move by up to 8e-9 of their value for one
        // ulp of a parameter; with a gamma below 0.9 they move by more
        for (final double gamma : new double[] {0.9, 1.0, 1.4}) {
            final String name = String.format(Locale.ROOT, "full, gamma %.6f", gamma);
            final ZabrSmileSection full = new ZabrSmileSection(5.0, 0.03, parameters(gamma), Evaluation.FullFd,
                    new double[] {0.5, 1.0, 2.0, 5.0}, 1);
            compare(name + " call", reference(name).getJSONArray("call"), 1.0e-8,
                    k -> full.optionPrice(k, Option.Type.Call));
        }
        check.assertNoDifference();
    }

    @Test
    public void errors() {
        final JSONObject cpp = reference("errors");
        final String notAscending = "not ascending";
        check.error(notAscending, cpp.get(notAscending),
                () -> model(0.70, 1.0).normalVolatility(new double[] {0.02, 0.02}));
        final String zero = "strike of zero with beta one";
        check.error(zero, cpp.get(zero), () -> model(1.0, 1.0).normalVolatility(0.0));
        final String negative = "price of a negative strike";
        check.error(negative, cpp.get(negative), () -> model(0.70, 1.0).fdPrice(-0.01));
        final String four = "four parameters";
        check.error(four, cpp.get(four), () -> new ZabrSmileSection(5.0, 0.03,
                new double[] {0.08, 0.70, 0.20, -0.30}, Evaluation.LocalVolatility));
        check.assertNoDifference();
    }
}
