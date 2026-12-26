/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.math.integrals;

import static org.jquantlib.math.Constants.NULL_REAL;

import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.FourierIntegration;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * All algorithms of {@link FourierIntegration}, also by the older name in the Heston engine: values with and without an upper
 * bound, numbers of evaluations and messages. Reference:
 * {@code cpp/probes/math/integrals/fourier_integration_probe.cpp}.
 */
public class FourierIntegrationTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/integrals/fourier_integration");

    private static final Map<String, Supplier<FourierIntegration>> ALGORITHMS = Map.ofEntries(
            Map.entry("gauss_laguerre", FourierIntegration::gaussLaguerre),
            Map.entry("gauss_laguerre_32", () -> FourierIntegration.gaussLaguerre(32)),
            Map.entry("gauss_legendre", FourierIntegration::gaussLegendre),
            Map.entry("gauss_legendre_40", () -> FourierIntegration.gaussLegendre(40)),
            Map.entry("gauss_chebyshev", FourierIntegration::gaussChebyshev),
            Map.entry("gauss_chebyshev_2nd", FourierIntegration::gaussChebyshev2nd),
            Map.entry("gauss_lobatto", () -> FourierIntegration.gaussLobatto(NULL_REAL, 1e-6)),
            Map.entry("gauss_lobatto_relative", () -> FourierIntegration.gaussLobatto(1e-6, NULL_REAL, 5000, true)),
            Map.entry("gauss_kronrod", () -> FourierIntegration.gaussKronrod(1e-8)),
            Map.entry("simpson", () -> FourierIntegration.simpson(1e-6, 12)),
            Map.entry("trapezoid", () -> FourierIntegration.trapezoid(1e-5, 12)),
            Map.entry("discrete_simpson", FourierIntegration::discreteSimpson),
            Map.entry("discrete_trapezoid", () -> FourierIntegration.discreteTrapezoid(300)),
            Map.entry("exp_sinh", FourierIntegration::expSinh),
            Map.entry("exp_sinh_4", () -> FourierIntegration.expSinh(1e-4)),
            Map.entry("tanh_sinh", FourierIntegration::tanhSinh),
            Map.entry("tanh_sinh_4", () -> FourierIntegration.tanhSinh(1e-4)));

    private static final Map<String, Supplier<AnalyticHestonEngine.Integration>> OLDER_NAME = Map.ofEntries(
            Map.entry("gauss_laguerre", AnalyticHestonEngine.Integration::gaussLaguerre),
            Map.entry("gauss_laguerre_32", () -> AnalyticHestonEngine.Integration.gaussLaguerre(32)),
            Map.entry("gauss_legendre", AnalyticHestonEngine.Integration::gaussLegendre),
            Map.entry("gauss_legendre_40", () -> AnalyticHestonEngine.Integration.gaussLegendre(40)),
            Map.entry("gauss_chebyshev", AnalyticHestonEngine.Integration::gaussChebyshev),
            Map.entry("gauss_chebyshev_2nd", AnalyticHestonEngine.Integration::gaussChebyshev2nd),
            Map.entry("gauss_lobatto", () -> AnalyticHestonEngine.Integration.gaussLobatto(NULL_REAL, 1e-6)),
            Map.entry("gauss_lobatto_relative",
                    () -> AnalyticHestonEngine.Integration.gaussLobatto(1e-6, NULL_REAL, 5000, true)),
            Map.entry("gauss_kronrod", () -> AnalyticHestonEngine.Integration.gaussKronrod(1e-8)),
            Map.entry("simpson", () -> AnalyticHestonEngine.Integration.simpson(1e-6, 12)),
            Map.entry("trapezoid", () -> AnalyticHestonEngine.Integration.trapezoid(1e-5, 12)),
            Map.entry("discrete_simpson", AnalyticHestonEngine.Integration::discreteSimpson),
            Map.entry("discrete_trapezoid", () -> AnalyticHestonEngine.Integration.discreteTrapezoid(300)),
            Map.entry("exp_sinh", AnalyticHestonEngine.Integration::expSinh),
            Map.entry("exp_sinh_4", () -> AnalyticHestonEngine.Integration.expSinh(1e-4)),
            Map.entry("tanh_sinh", AnalyticHestonEngine.Integration::tanhSinh),
            Map.entry("tanh_sinh_4", () -> AnalyticHestonEngine.Integration.tanhSinh(1e-4)));

    private static final Map<String, Ops.DoubleOp> FUNCTIONS = Map.of(
            "decay", u -> Math.exp(-0.7 * u) * Math.cos(u),
            "gauss", u -> Math.exp(-0.5 * u * u) / (1.0 + u * u),
            "rational", u -> Math.cos(0.2 * u) * Math.exp(-0.05 * u) / (0.25 + u * u));

    private final ReferenceCheck check = new ReferenceCheck();

    /** A number, or the message of C++ after "error: ". */
    private void attempt(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof String && ((String) cpp).startsWith("error: ")) {
            check.error(what, ((String) cpp).substring("error: ".length()), calculated::getAsDouble);
        } else {
            check.value(what, cpp, calculated);
        }
    }

    private void compare(final Map<String, ? extends Supplier<? extends FourierIntegration>> algorithms) {
        for (final String name : REFERENCE.caseNames()) {
            if (name.contains("/")) {
                final FourierIntegration integration = algorithms
                        .get(REFERENCE.getCase(name).inputs().getString("algorithm")).get();
                final Ops.DoubleOp f = FUNCTIONS.get(REFERENCE.getCase(name).inputs().getString("function"));
                final Map<String, DoubleSupplier> calculations = Map.of(
                        "no bound", () -> integration.calculate(0.7, f),
                        "null bound", () -> integration.calculate(0.7, f, NULL_REAL),
                        "bound 30", () -> integration.calculate(0.7, f, 30.0),
                        "bound 30, scaling 2.5", () -> integration.calculate(0.7, f, () -> 30.0, 2.5),
                        "c_inf 3", () -> integration.calculate(3.0, f));
                final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                check.same(name + ", adaptive", cpp.get("adaptive"), integration::isAdaptiveIntegration);
                for (final Object o : cpp.getJSONArray("values")) {
                    final JSONArray row = (JSONArray) o;
                    final String what = name + ", " + row.getString(0);
                    attempt(what, row.get(1), calculations.get(row.getString(0)));
                    check.same(what + ", evaluations", row.get(2), integration::numberOfEvaluations);
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void valuesAndEvaluations() {
        compare(ALGORITHMS);
    }

    @Test
    public void theHestonEngineKeepsTheOlderName() {
        compare(OLDER_NAME);
    }

    @Test
    public void tooManyNodesAreRefused() {
        attempt("193 nodes", REFERENCE.getCase("too many nodes").expectedRaw(),
                () -> FourierIntegration.gaussLaguerre(193).numberOfEvaluations());
        check.assertNoDifference();
    }

    @Test
    public void limitsOfAndersenAndPiterbarg() {
        for (final Object o : (JSONArray) REFERENCE.getCase("limits").expectedRaw()) {
            final JSONArray row = (JSONArray) o;
            attempt("limit " + row, row.get(4), () -> FourierIntegration.andersenPiterbargIntegrationLimit(
                    row.getDouble(0), row.getDouble(1), row.getDouble(2), row.getDouble(3)));
        }
        check.assertNoDifference();
    }
}
