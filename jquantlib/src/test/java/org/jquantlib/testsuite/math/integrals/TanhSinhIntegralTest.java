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

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.TanhSinhIntegral;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link TanhSinhIntegral} against the rule of Boost that C++ uses. Expected values:
 * {@code migration-harness/cpp/probes/math/integrals/tanh_sinh_integral_probe.cpp}.
 */
public class TanhSinhIntegralTest {

    private record Integrand(Ops.DoubleOp f, double a, double b) { }

    private static final double MAX = Constants.QL_MAX_REAL;

    private final Map< String, Integrand > integrands = new HashMap<>();
    private final CppComparison comparison = new CppComparison();

    private void add(final String name, final Ops.DoubleOp f, final double a, final double b) {
        integrands.put(name, new Integrand(f, a, b));
    }

    public TanhSinhIntegralTest() {
        add("constant", x -> 1.0, 0.0, 1.0);
        add("zero", x -> 0.0, 0.0, 1.0);
        add("square", x -> x * x, 0.0, 1.0);
        add("sine", Math::sin, 0.0, Math.PI);
        add("odd", x -> x * x * x, -1.0, 1.0);
        add("gaussian", x -> Math.exp(-0.5 * x * x), -10.0, 10.0);
        add("decay", x -> Math.exp(-3.0 * x), 2.0, 7.0);
        add("root", Math::sqrt, 0.0, 2.0);
        add("inverse_root", x -> 1.0 / Math.sqrt(x), 0.0, 1.0);
        add("inverse_root_right", x -> 1.0 / Math.sqrt(1.0 - x), 0.0, 1.0);
        add("logarithm", Math::log, 0.0, 1.0);
        add("logarithm_right", x -> Math.log(3.0 - x), 2.0, 3.0);
        add("half_circle", x -> Math.sqrt(1.0 - x * x), -1.0, 1.0);
        add("spike", x -> 1.0 / (1.0e-4 + x * x), -1.0, 1.0);
        add("kink", x -> Math.abs(x - 0.3), 0.0, 1.0);
        add("step", x -> x > 0.3 ? 1.0 : 0.0, 0.0, 1.0);
        add("narrow_range", x -> x, 1.0, 1.0 + 1.0e-10);
        add("wide_range", x -> 1.0 / (1.0 + x * x), -1.0e10, 1.0e10);
        add("far_from_zero", x -> x * x, 1.0e6, 1.0e6 + 1.0);
        add("reversed", Math::exp, 1.0, 0.0);
        add("empty_range", Math::exp, 1.0, 1.0);
        add("right_unbounded", x -> x * Math.exp(-x), 0.0, MAX);
        add("right_unbounded_from_2", x -> Math.exp(-0.5 * x), 2.0, MAX);
        add("left_unbounded", Math::exp, -MAX, 1.0);
        add("unbounded", x -> Math.exp(-0.5 * x * x), -MAX, MAX);
        add("unbounded_slow", x -> 1.0 / (1.0 + x * x), -MAX, MAX);
        add("infinity", x -> Math.exp(-x), 0.0, Double.POSITIVE_INFINITY);
        add("reversed_unbounded", x -> Math.exp(-x), MAX, 0.0);
        add("not_integrable", x -> 1.0 / x, 0.0, 1.0);
        add("not_integrable_twice", x -> 1.0 / (x * x), 0.0, 1.0);
        add("pole_inside", x -> 1.0 / x, -1.0, 1.0);
        add("infinite_near_left", x -> x < 0.01 ? Double.POSITIVE_INFINITY : 1.0, 0.0, 1.0);
        add("nan_near_right", x -> x > 0.99 ? Double.NaN : 1.0, 0.0, 1.0);
        add("nan_near_left", x -> x < 1.0e-6 ? Double.NaN : 1.0 / Math.sqrt(x), 0.0, 1.0);
        add("nan", x -> Double.NaN, 0.0, 1.0);
        add("nan_limit", x -> x, 0.0, Double.NaN);
    }

    @Test
    public void isTheRuleOfBoost() {
        final Map< String, TanhSinhIntegral > setups = new LinkedHashMap<>();
        setups.put("default", new TanhSinhIntegral());
        setups.put("tolerance_1e-3", new TanhSinhIntegral(1.0e-3));
        setups.put("tolerance_1e-8", new TanhSinhIntegral(1.0e-8));
        setups.put("tolerance_1e-10", new TanhSinhIntegral(1.0e-10));
        setups.put("levels_3", new TanhSinhIntegral(1.0e-10, 3));
        setups.put("levels_9", new TanhSinhIntegral(1.0e-10, 9));
        setups.put("complement_1e-10", new TanhSinhIntegral(1.0e-8, 10, 1.0e-10));
        setups.put("complement_1e-3", new TanhSinhIntegral(1.0e-8, 10, 1.0e-3));
        final ReferenceReader reference = ReferenceReader.load("math/integrals/tanh_sinh_integral");
        for ( final String name : reference.caseNames() ) {
            final JSONObject in = reference.getCase(name).inputs();
            compare(name, setups.get(in.getString("setup")), integrands.get(in.getString("integrand")),
                    (JSONObject) reference.getCase(name).expectedRaw());
        }
        comparison.verify();
    }

    private void compare(final String name, final TanhSinhIntegral integral, final Integrand i, final JSONObject cpp) {
        double value = Double.NaN;
        String message = null;
        try {
            value = integral.op(i.f(), i.a(), i.b());
        } catch ( final LibraryException e ) {
            message = e.getMessage();
        }
        comparison.same(name + ": message", message, cpp.optString("message", null));
        comparison.same(name + ": evaluations", integral.numberOfEvaluations(), cpp.getInt("evaluations"));
        if ( message == null && cpp.has("value") ) {
            final double expected = CppComparison.number(cpp.get("value"));
            comparison.tight(name + ": value", value, expected);
            // the error is the difference of two estimates of the integral and has their rounding
            comparison.tight(name + ": error", integral.absoluteError() + Math.abs(expected),
                    CppComparison.number(cpp.get("error")) + Math.abs(expected));
            comparison.same(name + ": success", integral.isIntegrationSuccess(), cpp.getBoolean("success"));
        }
    }
}
