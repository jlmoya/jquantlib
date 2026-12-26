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
package org.jquantlib.testsuite.experimental.volatility;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.NoArbSabrInterpolatedSmileSection;
import org.jquantlib.experimental.volatility.NoArbSabrInterpolation;
import org.jquantlib.experimental.volatility.SviInterpolatedSmileSection;
import org.jquantlib.experimental.volatility.SviInterpolation;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Simplex;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Calibrations of the SVI and no-arbitrage SABR interpolations and of the smile sections on them, for slices that do
 * not lie on the models. Expected values: {@code migration-harness/cpp/probes/python/experimental_xabrfit.cpp}.
 */
public class XabrFitsReferenceTest {

    private static final double[] SECTION_STRIKES = { 0.005, 0.01, 0.022, 0.03, 0.041, 0.08 };

    // C++ itself moves by up to 3e-9 when the forward changes by one ulp
    private static final double FIT = 3.1e-9;

    private final CppComparison comparison = new CppComparison();

    private List< CppCase > cases(final String kind) {
        final List< CppCase > cases = new ArrayList<>();
        for ( final Object o : (JSONArray) ReferenceReader.load("python/experimental_xabrfit").getCase("cases")
                .expectedRaw() ) {
            final JSONObject c = (JSONObject) o;
            if ( kind.equals(c.getString("kind")) )
                cases.add(new CppCase(kind + ", " + c.getString("name"), c, comparison));
        }
        return cases;
    }

    @Test
    public void sviFits() {
        for ( final CppCase c : cases("svi") )
            compareFit(c, () -> svi(c.cpp()));
        comparison.verify();
    }

    @Test
    public void noArbSabrFits() {
        for ( final CppCase c : cases("no_arb_sabr") )
            compareFit(c, () -> noArbSabr(c.cpp()));
        comparison.verify();
    }

    private void compareFit(final CppCase c, final Supplier< Fit > fits) {
        final Fit fit;
        try {
            fit = fits.get();
        } catch ( final LibraryException e ) {
            comparison.same(c.name() + ": message", e.getMessage(), c.cpp().opt("error"));
            return;
        }
        comparison.same(c.name() + ": message", null, c.cpp().opt("error"));
        if ( c.cpp().has("error") )
            return;
        c.same("end_criteria", fit.endCriteria.ordinal());
        final double accepted = c.cpp().getDouble("error_accept");
        comparison.same(c.name() + ": accepted", fit.rmsError <= accepted,
                c.cpp().getDouble("rms_error") <= accepted);
        final double[] strikes = CppComparison.numbers(c.cpp().getJSONArray("strikes"));
        final double[] curve = new double[strikes.length + 2];
        for ( int i = 0; i < strikes.length; ++i )
            curve[i] = fit.curve.op(strikes[i]);
        curve[strikes.length] = fit.curve.op(0.8 * strikes[0], true);
        curve[strikes.length + 1] = fit.curve.op(1.2 * strikes[strikes.length - 1], true);
        final Movement movement = movement(c.name());
        close(c, "params", 1.0e-14, movement.params, fit.params);
        close(c, "curve", 1.0e-14, movement.curve, curve);
        // an error is a difference of volatilities below one
        close(c, "rms_error", 1.0e-12, movement.rmsError, fit.rmsError);
        close(c, "max_error", 1.0e-12, movement.maxError, fit.maxError);
    }

    // QuantLib 1.44.1 absolute changes by coordinate, rounded up to three significant digits.
    // Compare Linux and macOS and move one strike by one ulp either way. For no-arb SABR also
    // move individual vol quotes, keeping ATM strikes fixed (the implied-vol solver switches
    // between puts and calls there). Flat SVI moves 3.3884e-4 in b and 1.5734e-4 at the low
    // extrapolated strike. No-arb SABR moves 1.104e-7 in rho but only 9.88e-9 on the curve.
    // Zero means tight. Null retains the ordinary SVI comparison.
    private record Movement(double[] params, double[] curve, Double rmsError, Double maxError) {
    }

    private static Movement movement(final String name) {
        return switch ( name ) {
        case "svi, flat slice" -> new Movement(
                new double[] { 2.54e-7, 3.39e-4, 2.01e-4, 1.77e-4, 3.11e-4 },
                new double[] { 6.97e-8, 7.09e-8, 6.99e-8, 6.98e-8, 6.97e-8, 6.98e-8, 7.00e-8,
                        7.01e-8, 7.02e-8, 1.58e-4, 7.04e-8 },
                5.64e-12, 6.98e-8);
        case "svi, simplex" -> new Movement(
                new double[] { 2.16e-9, 2.60e-9, 7.46e-9, 6.61e-9, 2.83e-9 }, null, null, 9.60e-10);
        case "no_arb_sabr, one start" -> new Movement(
                new double[] { 3.96e-9, 2.57e-9, 6.08e-8, 1.11e-7 },
                new double[] { 1.12e-9, 7.30e-9, 4.60e-9, 1.81e-9, 3.44e-9, 3.19e-10, 9.89e-9 },
                3.03e-9, 7.30e-9);
        case "no_arb_sabr, defaults" -> new Movement(
                new double[] { 5.14e-12, 0, 7.14e-9, 0 },
                new double[] { 2.57e-10, 5.13e-10, 1.37e-10, 2.54e-10, 5.02e-10, 7.81e-11, 9.05e-10 },
                2.68e-10, 2.57e-10);
        case "no_arb_sabr, vega" -> new Movement(
                new double[] { 1.54e-10, 6.60e-9, 1.51e-8, 1.36e-8 },
                new double[] { 4.32e-10, 2.36e-10, 3.18e-10, 2.73e-10, 1.41e-10, 1.70e-10, 9.01e-10 },
                8.04e-11, 4.32e-10);
        case "no_arb_sabr, beta fixed" -> new Movement(
                new double[] { 6.56e-12, 0, 1.26e-9, 7.37e-10 },
                new double[] { 5.61e-11, 6.58e-11, 1.40e-11, 2.80e-11, 2.57e-11, 2.12e-11, 8.94e-11 },
                2.15e-11, 1.40e-11);
        case "no_arb_sabr, beta and rho fixed, restarts" -> new Movement(
                new double[] { 1.62e-11, 0, 1.57e-9, 0 },
                new double[] { 2.14e-9, 5.19e-10, 1.62e-10, 1.82e-9, 3.17e-9 },
                5.14e-11, 1.62e-10);
        case "no_arb_sabr, alpha and nu fixed" -> new Movement(
                new double[] { 0, 1.69e-10, 0, 8.41e-9 },
                new double[] { 1.98e-10, 4.63e-10, 8.88e-11, 1.17e-10, 2.86e-10, 4.68e-11, 4.64e-10 },
                2.09e-10, 4.63e-10);
        case "no_arb_sabr, fixed but null" -> new Movement(
                new double[] { 5.38e-12, 0, 5.13e-10, 0 },
                new double[] { 1.24e-11, 1.81e-11, 1.98e-11, 1.34e-11, 1.32e-11, 5.31e-12, 4.21e-11 },
                7.78e-12, 1.24e-11);
        case "no_arb_sabr, model slice" -> new Movement(
                new double[] { 2.21e-12, 0, 3.77e-10, 0 },
                new double[] { 2.87e-12, 1.51e-11, 7.70e-12, 7.42e-12, 2.48e-11, 6.59e-13, 4.60e-11 },
                2.53e-12, 2.87e-12);
        case "no_arb_sabr, slice of figure 3" -> new Movement(
                new double[] { 1.58e-14, 0, 5.21e-12, 0 },
                new double[] { 1.68e-14, 4.87e-14, 4.08e-13, 1.58e-12, 4.06e-15, 3.43e-11 },
                2.18e-13, 4.87e-14);
        case "svi, flat slice, strict", "svi, fixed but null", "svi, short of iterations" ->
                new Movement(new double[5], null, null, null);
        default -> new Movement(null, null, null, null);
        };
    }

    private void close(final CppCase c, final String key, final double absolute, final Double movement,
                       final double value) {
        close(c, key, absolute, movement == null ? null : new double[] { movement }, new double[] { value });
    }

    private void close(final CppCase c, final String key, final double absolute, final double[] movement,
                       final double[] java) {
        final double[] cpp = c.cpp().get(key) instanceof JSONArray list ? CppComparison.numbers(list)
                : new double[] { c.cpp().getDouble(key) };
        if ( movement != null ) {
            final String label = c.name() + ": " + key;
            comparison.same(label + " length", java.length, cpp.length);
            comparison.same(label + " movement length", movement.length, cpp.length);
            for ( int i = 0; i < cpp.length; ++i ) {
                if ( !(Math.abs(java[i] - cpp[i]) <= movement[i]) )
                    comparison.tight(label + "[" + i + "]", java[i], cpp[i]);
            }
            return;
        }
        // QuantLib 1.44.1, Linux vs macOS and one-ulp changes to a strike, quote or forward.
        // One strike step moves the simplex curve 9.475e-9 relative. Across platforms the strict
        // flat curve and maximum error move 6.447e-10 and 1.366e-9 respectively. With three
        // iterations the corresponding spreads are 2.350e-12 and 3.451e-12. With a supplied
        // start the parameter spread is 3.727e-12. A quote step on the second update with
        // restarts moves the curve by 4.272e-12.
        // For the restart and vega fits the curve moves 9.47e-12, parameters 1.809e-10
        // and maximum error 3.401e-11. With a and b fixed the free parameters move 3.154e-10
        // across platforms. The short-expiry vega errors move up to 9.165e-14 absolute.
        final double relative = switch (c.name()) {
            case "svi, simplex" -> key.equals("curve") ? 9.48e-9 : 0.0;
            case "svi, flat slice, strict" -> key.equals("curve") ? 6.45e-10 : key.equals("max_error") ? 1.37e-9 : 0.0;
            case "svi, a and b fixed" -> key.equals("params") ? 3.16e-10 : 0.0;
            case "svi, update twice, restarts" -> key.equals("curve") ? 4.28e-12 : 0.0;
            case "svi, start given" -> key.equals("params") ? 3.73e-12 : 0.0;
            case "svi, short of iterations" -> key.equals("curve") ? 2.35e-12 : key.equals("max_error") ? 3.46e-12 : 0.0;
            case "svi, vega, one start", "svi, vega, all restarts", "svi, all restarts",
                 "svi, fifty restarts", "svi, largest error" -> switch (key) {
                case "params" -> 1.81e-10;
                case "curve" -> 9.47e-12;
                case "max_error" -> 3.41e-11;
                default -> 0.0;
            };
            default -> 0.0;
        };
        final double residual = c.name().equals("svi, short expiry, vega") && key.endsWith("_error") ? 9.17e-14 : 0.0;
        final double ceiling = c.name().equals("svi, simplex") && key.equals("curve") ? 1e-8 : FIT;
        for ( int i = 0; i < cpp.length; ++i ) {
            final double diff = Math.abs(java[i] - cpp[i]);
            final String label = c.name() + ": " + key + "[" + i + "]";
            if ( !(diff <= absolute) )
                comparison.relative(label, java[i], cpp[i], ceiling);
            if ( !(diff <= Math.max(residual, relative * Math.abs(cpp[i]))) )
                comparison.tight(label, java[i], cpp[i]);
        }
    }

    private record Fit(Interpolation curve, double[] params, double rmsError, double maxError,
                       EndCriteria.Type endCriteria) {
    }

    private static Fit svi(final JSONObject c) {
        final double[] p = start(c);
        final JSONArray x = c.getJSONArray("fixed");
        final SviInterpolation f = new SviInterpolation(new Array(CppComparison.numbers(c.getJSONArray("strikes"))),
                new Array(CppComparison.numbers(c.getJSONArray("vols"))), c.getDouble("t"), c.getDouble("forward"),
                p[0], p[1], p[2], p[3], p[4], x.getBoolean(0), x.getBoolean(1), x.getBoolean(2), x.getBoolean(3),
                x.getBoolean(4), c.getBoolean("vega_weighted"), endCriteria(c), method(c),
                c.getDouble("error_accept"), c.getBoolean("use_max_error"), c.getInt("max_guesses"));
        update(f, c);
        return new Fit(f, new double[] { f.a(), f.b(), f.sigma(), f.rho(), f.m() }, f.rmsError(), f.maxError(),
                f.endCriteria());
    }

    private static Fit noArbSabr(final JSONObject c) {
        final double[] p = start(c);
        final JSONArray x = c.getJSONArray("fixed");
        final NoArbSabrInterpolation f = new NoArbSabrInterpolation(
                new Array(CppComparison.numbers(c.getJSONArray("strikes"))),
                new Array(CppComparison.numbers(c.getJSONArray("vols"))), c.getDouble("t"), c.getDouble("forward"),
                p[0], p[1], p[2], p[3], x.getBoolean(0), x.getBoolean(1), x.getBoolean(2), x.getBoolean(3),
                c.getBoolean("vega_weighted"), endCriteria(c), method(c), c.getDouble("error_accept"),
                c.getBoolean("use_max_error"), c.getInt("max_guesses"), 0.0);
        update(f, c);
        return new Fit(f, new double[] { f.alpha(), f.beta(), f.nu(), f.rho() }, f.rmsError(), f.maxError(),
                f.endCriteria());
    }

    private static void update(final Interpolation f, final JSONObject c) {
        f.update();
        if ( c.getBoolean("update_twice") )
            f.update();
    }

    private static double[] start(final JSONObject c) {
        final JSONArray raw = c.getJSONArray("start");
        final double[] start = new double[raw.length()];
        for ( int i = 0; i < start.length; ++i )
            start[i] = raw.isNull(i) ? Constants.NULL_REAL : raw.getDouble(i);
        return start;
    }

    private static EndCriteria endCriteria(final JSONObject c) {
        return "short".equals(c.getString("method")) ? new EndCriteria(3, 2, 1e-8, 1e-8, 1e-8) : null;
    }

    private static OptimizationMethod method(final JSONObject c) {
        return "simplex".equals(c.getString("method")) ? new Simplex(0.01) : null;
    }

    @Test
    public void smileSections() {
        new Settings().setEvaluationDate(
                new Date((int) ReferenceReader.load("python/experimental_xabrfit").getCase("today").expectedDouble()));
        final double none = Constants.NULL_REAL;
        for ( final CppCase c : cases("svi_section") ) {
            final SviInterpolatedSmileSection s = new SviInterpolatedSmileSection(c.date("expiry"),
                    c.cpp().getDouble("forward"), CppComparison.numbers(c.cpp().getJSONArray("strikes")),
                    c.cpp().getBoolean("floating"), c.cpp().getDouble("atm"),
                    CppComparison.numbers(c.cpp().getJSONArray("vols")), none, none, none, none, none, false, false,
                    false, false, false, c.cpp().getBoolean("vega_weighted"), null, null, new Actual365Fixed());
            compareSection(c, s, s.rmsError(), s.maxError(), s.endCriteria());
        }
        for ( final CppCase c : cases("no_arb_sabr_section") ) {
            final NoArbSabrInterpolatedSmileSection s = new NoArbSabrInterpolatedSmileSection(c.date("expiry"),
                    c.cpp().getDouble("forward"), CppComparison.numbers(c.cpp().getJSONArray("strikes")),
                    c.cpp().getBoolean("floating"), c.cpp().getDouble("atm"),
                    CppComparison.numbers(c.cpp().getJSONArray("vols")), 0.028, 0.55, 0.30, -0.10, true, true, true,
                    true, c.cpp().getBoolean("vega_weighted"), null, null, new Actual365Fixed());
            compareSection(c, s, s.rmsError(), s.maxError(), s.endCriteria());
        }
        comparison.verify();
    }

    private void compareSection(final CppCase c, final SmileSection s, final double rmsError, final double maxError,
            final EndCriteria.Type endCriteria) {
        c.tight("min_strike", s::minStrike);
        c.tight("max_strike", s::maxStrike);
        c.tight("atm_level", s::atmLevel);
        c.same("end_criteria", endCriteria.ordinal());
        final double[] volatility = new double[SECTION_STRIKES.length];
        final double[] variance = new double[SECTION_STRIKES.length];
        for ( int i = 0; i < SECTION_STRIKES.length; ++i ) {
            volatility[i] = s.volatility(SECTION_STRIKES[i]);
            variance[i] = s.variance(SECTION_STRIKES[i]);
        }
        // the parameters of the other sections are fixed
        final double tolerance = s instanceof SviInterpolatedSmileSection ? FIT : 1.0e-12;
        comparison.relative(c.name() + ": rms_error", rmsError, c.cpp().getDouble("rms_error"), Math.min(tolerance, 1.0e-12));
        comparison.relative(c.name() + ": max_error", maxError, c.cpp().getDouble("max_error"), tolerance);
        for ( int i = 0; i < SECTION_STRIKES.length; ++i ) {
            final String at = " at " + SECTION_STRIKES[i];
            comparison.relative(c.name() + ": volatility" + at, volatility[i],
                    c.cpp().getJSONArray("volatility").getDouble(i), tolerance);
            comparison.relative(c.name() + ": variance" + at, variance[i],
                    c.cpp().getJSONArray("variance").getDouble(i), tolerance);
        }
    }
}
