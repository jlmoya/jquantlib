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
import java.util.Map;
import java.util.Set;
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

    // What moves more than that in C++: the parameters of slices that do not determine them (by up to 6e5 relative),
    // the flat slice whose fit stops half way (7e-2), and fits stopped early (2e-6) or by the simplex (2e-7).
    private static final Map< String, Set< String > > UNSTABLE = Map.of(
            "svi, flat slice", Set.of("params", "rms_error", "max_error", "curve"),
            "svi, flat slice, strict", Set.of("params"), "svi, fixed but null", Set.of("params"),
            "svi, short of iterations", Set.of("params"), "svi, simplex", Set.of("params", "max_error"));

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
        // The implied volatilities of this model are solved for to 1e-6, and the optimizer takes differences of them:
        // one ulp of the forward moves the errors of the C++ fits by up to 14% and their parameters by more. The maps
        // of the parameters, the loop over the starts and the model itself are compared elsewhere.
        if ( fit.curve instanceof NoArbSabrInterpolation )
            return;
        close(c, "params", 1.0e-14, fit.params);
        close(c, "curve", 1.0e-14, curve);
        // an error is a difference of volatilities below one
        close(c, "rms_error", 1.0e-12, fit.rmsError);
        close(c, "max_error", 1.0e-12, fit.maxError);
    }

    private void close(final CppCase c, final String key, final double absolute, final double... java) {
        if ( UNSTABLE.getOrDefault(c.name(), Set.of()).contains(key) )
            return;
        final double[] cpp = c.cpp().get(key) instanceof JSONArray list ? CppComparison.numbers(list)
                : new double[] { c.cpp().getDouble(key) };
        // C++ simplex fits can move by 2e-7 relative. Keep the 1e-8 ceiling on that curve.
        final double relative = c.name().equals("svi, simplex") && key.equals("curve") ? 1e-8 : FIT;
        for ( int i = 0; i < cpp.length; ++i )
            if ( !(Math.abs(java[i] - cpp[i]) <= absolute) )
                comparison.relative(c.name() + ": " + key + "[" + i + "]", java[i], cpp[i], relative);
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
