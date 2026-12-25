/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.volatility;

import java.util.Arrays;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.experimental.volatility.ZabrModel;
import org.jquantlib.experimental.volatility.ZabrSmileSection;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.instruments.Option;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The ZABR model on several strikes at once and its smile sections at unusual strikes. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/zabr_strikes_probe.cpp}.
 */
public class ZabrStrikesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/volatility/zabr_strikes");

    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void severalStrikes() {
        for (int number = 1; number <= 3; ++number) {
            final ReferenceReader.Case c = REFERENCE.getCase("model " + number);
            final double gamma = c.inputs().getDouble("gamma");
            final JSONArray given = c.inputs().getJSONArray("strikes");
            final double[] strikes = new double[given.length()];
            Arrays.setAll(strikes, given::getDouble);
            final double[] positive = Arrays.copyOfRange(strikes, 2, strikes.length);
            final JSONObject cpp = (JSONObject) c.expectedRaw();
            final ZabrModel model = new ZabrModel(2.5, 0.03, 0.05, 0.6, 0.4, -0.3, gamma);
            check.values("normal, " + gamma, cpp.get("normal"), () -> model.normalVolatility(strikes));
            check.values("lognormal, " + gamma, cpp.get("lognormal"), () -> model.lognormalVolatility(positive));
            check.values("local, " + gamma, cpp.get("local"), () -> model.localVolatility(strikes));
            check.values("price, " + gamma, cpp.get("price"), () -> model.fdPrice(positive));
            check.value("one price, " + gamma, cpp.get("one price"), () -> model.fdPrice(0.031));
        }
        check.assertNoDifference();
    }

    private void section(final String name, final Evaluation evaluation, final double relative) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("section, " + name).expectedRaw();
        final ZabrSmileSection s = new ZabrSmileSection(2.5, 0.03, new double[] { 0.05, 0.6, 0.4, -0.3, 1.2 },
                evaluation);
        section(name + ", calls", cpp.get("calls"), relative, k -> s.optionPrice(k, Option.Type.Call, 0.9));
        section(name + ", puts", cpp.get("puts"), relative, k -> s.optionPrice(k, Option.Type.Put));
        section(name + ", volatilities", cpp.get("volatilities"), relative, s::volatility);
    }

    private void section(final String name, final Object cpp, final double relative, final DoubleUnaryOperator f) {
        check.values(name, cpp, relative, () -> Arrays.stream(
                new double[] { -0.01, 0.0, 1e-8, 0.001, 0.02, 0.03, 0.07, 0.5, 0.7 }).map(f).toArray());
    }

    @Test
    public void sections() {
        section("short maturity normal", Evaluation.ShortMaturityNormal, 1e-12);
        // 500 nodes, 65 time steps and an adaptive integration: C++ moves by up to 1e-4 when the last bit of one
        // parameter changes, because the number of integration steps does
        section("local volatility", Evaluation.LocalVolatility, 1e-10);
        check.assertNoDifference();
    }

    @Test
    public void refused() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("refused").expectedRaw();
        final ZabrModel lognormal = new ZabrModel(2.5, 0.03, 0.05, 1.0, 0.4, -0.3, 1.2);
        check.error("zero strike", cpp.get("zero strike"), () -> lognormal.normalVolatility(0.0));
        check.error("order", cpp.get("order"), () -> lognormal.normalVolatility(new double[] { 0.02, 0.03, 0.03 }));
        check.error("four parameters", cpp.get("four parameters"), () -> new ZabrSmileSection(2.5, 0.03,
                new double[] { 0.05, 0.6, 0.4, -0.3 }, Evaluation.LocalVolatility));
        check.assertNoDifference();
    }
}
