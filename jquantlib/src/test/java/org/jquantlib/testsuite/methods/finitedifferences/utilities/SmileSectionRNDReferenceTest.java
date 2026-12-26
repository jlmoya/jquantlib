/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.finitedifferences.utilities;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.SviSmileSection;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.integrals.GaussHermiteIntegration;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.finitedifferences.utilities.SmileSectionRNDCalculator;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Densities, probabilities and quantiles of smiles with thin and fat wings, with a shift, with normal volatilities, and
 * what the calculator says about smiles that it cannot tabulate. Everything here is a difference quotient of option
 * prices, so the last digits of a price are divided by the gap: allowed is how far C++ itself moves when the forward,
 * the expiry or a parameter of the smile change by up to thirty units in their last digit, or one digit of an option
 * price where C++ happens not to move. Reference:
 * {@code migration-harness/cpp/probes/methods/finitedifferences/utilities/smile_section_rnd_probe.cpp}.
 */
public class SmileSectionRNDReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("methods/finitedifferences/utilities/smile_section_rnd");
    private static final CumulativeNormalDistribution PHI = new CumulativeNormalDistribution();
    private static final double EPSILON = Constants.QL_EPSILON;

    private static double[] doubles(final JSONArray a) {
        final double[] x = new double[a.length()];
        for (int i = 0; i < x.length; ++i) {
            x[i] = a.getDouble(i);
        }
        return x;
    }

    private static SmileSection section(final JSONObject in) {
        final double expiry = in.getDouble("expiry");
        final double forward = in.getDouble("forward");
        final double[] p = doubles(in.getJSONArray("parameters"));
        if (in.getString("kind").equals("svi")) {
            return new SviSmileSection(expiry, forward, p);
        }
        return new FlatSmileSection(expiry, p[0], new Actual365Fixed(), forward,
                in.getString("kind").equals("normal") ? VolatilityType.Normal : VolatilityType.ShiftedLognormal, p[1]);
    }

    private static void compare(final List<String> differences, final String what, final double expected,
            final double allowed, final double actual) {
        if (!(Math.abs(actual - expected) <= allowed)) {
            differences.add(what + ": " + actual + ", C++ " + expected + ", allowed " + allowed);
        }
    }

    @Test
    public void densitiesProbabilitiesAndQuantiles() {
        final List<String> differences = new ArrayList<>();
        for (final String name : REFERENCE.caseNames()) {
            if (name.equals("means") || name.equals("messages")) {
                continue;
            }
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONObject("values");
            final JSONObject change = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONObject("change");
            final SmileSectionRNDCalculator rnd = in.has("grid")
                    ? new SmileSectionRNDCalculator(section(in), in.getJSONArray("grid").getInt(0),
                            in.getJSONArray("grid").getDouble(1))
                    : new SmileSectionRNDCalculator(section(in));

            final double[] xs = doubles(in.getJSONArray("x"));
            for (int i = 0; i < xs.length; ++i) {
                final double k = JQuantMath.exp(xs[i]);
                final double gap = Math.max(1.0e-4, 1.0e-6 * k);
                final double digit = 4.0 * EPSILON * Math.max(in.getDouble("forward"), k) * k / (gap * gap);
                final double pdf = cpp.getJSONArray("pdf").getDouble(i);
                compare(differences, name + ", pdf " + i, pdf, Math.max(Math.max(1.0e-14, 1.0e-12 * pdf),
                        Math.max(digit, change.getJSONArray("pdf").getDouble(i))), rnd.pdf(xs[i]));
                // a difference quotient over a gap of 2e-6 of the strike
                final double cdf = cpp.getJSONArray("cdf").getDouble(i);
                compare(differences, name + ", cdf " + i, cdf, Math.max(4.0 * EPSILON / 2.0e-6 * cdf,
                        change.getJSONArray("cdf").getDouble(i)), rnd.cdf(xs[i]));
            }
            final double[] ps = doubles(in.getJSONArray("p"));
            for (int i = 0; i < ps.length; ++i) {
                final double x = cpp.getJSONArray("invcdf").getDouble(i);
                compare(differences, name + ", quantile " + i, x, Math.max(Math.max(1.0e-14, 1.0e-12 * Math.abs(x)),
                        change.getJSONArray("invcdf").getDouble(i)), rnd.invcdf(ps[i]));
            }
        }
        assertEquals(String.join("\n", differences), 0, differences.size());
    }

    /** The sum of testSmileSectionRNDMartingale. */
    @Test
    public void meansOfTheQuantiles() {
        final List<String> differences = new ArrayList<>();
        final GaussHermiteIntegration gh = new GaussHermiteIntegration(64);
        for (final Object o : (JSONArray) REFERENCE.getCase("means").expectedRaw()) {
            final double[] cpp = doubles((JSONArray) o);
            final double c = cpp[0];
            final SmileSectionRNDCalculator rnd = new SmileSectionRNDCalculator(new SviSmileSection(1.0, 50.0,
                    new double[] { c * c * 0.1125, c * c * 0.10, 0.10, 0.525, 0.0 }));
            double mean = 0.0;
            for (int i = 0; i < gh.order(); ++i) {
                final double x = gh.x(i);
                final double u = Math.min(Math.max(PHI.op(Constants.M_SQRT2 * x), EPSILON), 1.0 - EPSILON);
                mean += gh.weight(i) * JQuantMath.exp(-x * x) * JQuantMath.exp(rnd.invcdf(u));
            }
            compare(differences, "scale " + c, cpp[1], Math.max(1.0e-12 * cpp[1], cpp[2]), mean / Math.sqrt(Math.PI));
        }
        assertEquals(String.join("\n", differences), 0, differences.size());
    }

    /** The quantile at a log-moneyness is given, which reaches the failures that no real smile has. */
    private static final class Tabulated extends SmileSection {

        private final double deviation;
        private final DoubleUnaryOperator quantile;

        Tabulated(final double deviation, final DoubleUnaryOperator quantile) {
            super(1.0, new Actual365Fixed());
            this.deviation = deviation;
            this.quantile = quantile;
        }

        @Override
        public double minStrike() {
            return 0.0;
        }

        @Override
        public double maxStrike() {
            return Constants.QL_MAX_REAL;
        }

        @Override
        public double atmLevel() {
            return 1.0;
        }

        @Override
        protected double volatilityImpl(final double strike) {
            return deviation;
        }

        @Override
        public double digitalOptionPrice(final double strike, final Option.Type type, final double discount,
                final double gap) {
            final double z = quantile.applyAsDouble(JQuantMath.log(strike));
            return PHI.op(type == Option.Type.Put ? z : -z);
        }
    }

    private static double withHoles(final double x) {
        final double y = 4.0 * x;
        final double z = Math.copySign(2.0 * JQuantMath.log(Math.abs(y) + Math.sqrt(y * y + 1.0)), x);
        return Math.abs(z) > 1.0 && Math.abs(z) < 4.0 ? Math.copySign(40.0, x) : z;
    }

    private static SmileSection flat(final double volatility, final double forward, final VolatilityType type) {
        return new FlatSmileSection(1.0, volatility, new Actual365Fixed(), forward, type, 0.0);
    }

    @Test
    public void smilesThatCannotBeTabulated() {
        final VolatilityType lognormal = VolatilityType.ShiftedLognormal;
        final Map<String, SmileSectionRNDCalculator> refused = new LinkedHashMap<>();
        refused.put("no level", new SmileSectionRNDCalculator(flat(0.2, Constants.NULL_REAL, lognormal)));
        refused.put("no volatility", new SmileSectionRNDCalculator(flat(0.0, 100.0, lognormal)));
        refused.put("negative volatility", new SmileSectionRNDCalculator(flat(-0.123456789, 100.0, lognormal)));
        refused.put("negative forward", new SmileSectionRNDCalculator(flat(0.008, -0.01, VolatilityType.Normal)));
        refused.put("no quantile at the forward", new SmileSectionRNDCalculator(new Tabulated(0.2, x -> -40.0)));
        refused.put("no quantile around the forward", new SmileSectionRNDCalculator(
                new Tabulated(0.2, x -> x == 0.0 ? 0.0 : Math.copySign(40.0, x))));
        refused.put("no refinement", new SmileSectionRNDCalculator(
                new Tabulated(0.2, x -> x > 1.65 && x < 1.95 ? 40.0 : 5.0 * x)));
        refused.put("no slope", new SmileSectionRNDCalculator(
                new Tabulated(0.2, x -> Math.abs(x) < 1.0 ? 0.0 : Math.copySign(40.0, x))));
        refused.put("no nodes",
                new SmileSectionRNDCalculator(new Tabulated(4.0, SmileSectionRNDReferenceTest::withHoles), 4));

        final JSONObject cpp = (JSONObject) REFERENCE.getCase("messages").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        check.same("cases", cpp.keySet(), refused::keySet);
        for (final Map.Entry<String, SmileSectionRNDCalculator> e : refused.entrySet()) {
            check.error(e.getKey(), cpp.get(e.getKey()), () -> e.getValue().invcdf(0.4));
        }
        check.assertNoDifference();
    }
}
