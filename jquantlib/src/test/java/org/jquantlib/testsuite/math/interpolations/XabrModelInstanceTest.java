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
package org.jquantlib.testsuite.math.interpolations;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.experimental.volatility.NoArbSabrInterpolation;
import org.jquantlib.experimental.volatility.SviInterpolation;
import org.jquantlib.experimental.volatility.ZabrInterpolation;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.SABRInterpolation;
import org.jquantlib.math.interpolations.XABRInterpolationImpl;
import org.jquantlib.math.interpolations.XABRSpecs;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The state of the XABR interpolations before and after a fit, and after a second fit to other volatilities; and the
 * maps between the parameters of a model and those of the optimizer. Expected values:
 * {@code migration-harness/cpp/probes/math/interpolations/xabr_model_instance_probe.cpp}.
 */
public class XabrModelInstanceTest {

    private static final String REFERENCE = "math/interpolations/xabr_model_instance";
    private static final double NONE = Constants.NULL_REAL;

    @Test
    public void statesOfTheFits() {
        final ReferenceReader reference = ReferenceReader.load(REFERENCE);
        final CppComparison comparison = new CppComparison();
        for ( final String name : reference.caseNames() ) {
            if ( name.matches("(sabr_message|maps|section).*") )
                continue;
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final Array x = new Array(CppComparison.numbers(in.getJSONArray("strikes")));
            final Array y = new Array(CppComparison.numbers(in.getJSONArray("smile")));
            final Interpolation f = fit(name, x, y, in.getDouble("t"), in.getDouble("forward"),
                    in.getBoolean("vega"), in.getDouble("shift"));
            compare(comparison, name + ": constructed", f, x, cpp.getJSONObject("constructed"), 1.0e-12);
            // a fit of C++ moves by up to 2.2e-10 when the forward changes by one ulp
            final double tolerance = name.matches("(zabr_normal|no_arb_sabr).*") ? 1.0e-12 : 1.0e-8;
            f.update();
            compare(comparison, name + ": updated", f, x, cpp.getJSONObject("updated"), tolerance);
            // the interpolation reads the data of its caller
            final double[] moved = CppComparison.numbers(in.getJSONArray("moved"));
            for ( int i = 0; i < moved.length; ++i )
                y.set(i, moved[i]);
            f.update();
            compare(comparison, name + ": moved", f, x, cpp.getJSONObject("moved"), tolerance);
        }
        comparison.verify();
    }

    private static Interpolation fit(final String name, final Array x, final Array y, final double t,
            final double forward, final boolean vega, final double shift) {
        return switch ( name.replace("_vega", "") ) {
            case "sabr" -> new SABRInterpolation(x, y, t, forward, NONE, 0.6, NONE, NONE, false, true, false, false,
                    vega, null, null, 1e-6, false, 5, shift);
            case "sabr_shifted" -> new SABRInterpolation(x, y, t, forward, NONE, 0.6, NONE, NONE, false, true, false,
                    false, vega, null, null, 0.002, false, 50, shift);
            case "svi" -> new SviInterpolation(x, y, t, forward, NONE, NONE, 0.2, NONE, 0.05, false, false, true,
                    false, true, vega, null, null, 1e-6, false, 5);
            case "zabr_lognormal" -> new ZabrInterpolation(x, y, t, forward, NONE, 0.6, NONE, NONE, 1.2, false, true,
                    false, false, true, vega, null, null, 1e-6, false, 3);
            case "zabr_normal" -> new ZabrInterpolation(x, y, t, forward, 0.04, 0.6, 0.4, -0.1, 1.2, true, true, true,
                    true, true, vega, null, null, 1e-6, false, 3, Evaluation.ShortMaturityNormal);
            case "no_arb_sabr" -> new NoArbSabrInterpolation(x, y, t, forward, 0.028, 0.55, 0.30, -0.10, true, true,
                    true, true, vega, null, null, 1e-6, false, 2, shift);
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static void compare(final CppComparison comparison, final String name, final Interpolation f,
            final Array x, final JSONObject cpp, final double tolerance) {
        final XABRInterpolationImpl< ? > impl = switch ( f ) {
            case SABRInterpolation i -> i.xabrImpl();
            case SviInterpolation i -> i.xabrImpl();
            case ZabrInterpolation i -> i.xabrImpl();
            default -> ((NoArbSabrInterpolation) f).xabrImpl();
        };
        final double[] curve = new double[x.size()];
        for ( int i = 0; i < curve.length; ++i )
            curve[i] = f.op(x.get(i), true);
        comparison.tight(name + ": weights", impl.weights_, numbers(cpp, "weights"));
        final double[] parameters = numbers(cpp, "parameters");
        for ( int i = 0; i < parameters.length; ++i )
            comparison.relative(name + ": parameter " + i, impl.params_[i], parameters[i], tolerance);
        final double[] values = numbers(cpp, "curve");
        for ( int i = 0; i < values.length; ++i )
            comparison.relative(name + ": curve " + i, curve[i], values[i], tolerance);
        comparison.relative(name + ": rms error", impl.error_,
                cpp.isNull("rms_error") ? NONE : cpp.getDouble("rms_error"), tolerance);
        comparison.relative(name + ": max error", impl.maxError_,
                cpp.isNull("max_error") ? NONE : cpp.getDouble("max_error"), tolerance);
        comparison.same(name + ": end criteria", impl.XABREndCriteria_.ordinal(), cpp.getInt("end_criteria"));
    }

    private static double[] values(final Array a) {
        final double[] values = new double[a.size()];
        for ( int i = 0; i < values.length; ++i )
            values[i] = a.get(i);
        return values;
    }

    private static double[] numbers(final JSONObject cpp, final String key) {
        return CppComparison.numbers(cpp.getJSONArray(key));
    }

    @Test
    public void mapsOfTheParameters() {
        final ReferenceReader reference = ReferenceReader.load(REFERENCE);
        final CppComparison comparison = new CppComparison();
        for ( final String name : reference.caseNames() ) {
            if ( !name.startsWith("maps") )
                continue;
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final XABRSpecs specs = switch ( in.getString("specs") ) {
                case "maps_sabr" -> new SABRInterpolation.SABRSpecs();
                case "maps_no_arb_sabr" -> new NoArbSabrInterpolation.NoArbSabrSpecs();
                case "maps_svi" -> new SviInterpolation.SviSpecs();
                default -> new ZabrInterpolation.ZabrSpecs(Evaluation.ShortMaturityLognormal);
            };
            final double forward = in.getDouble("forward");
            final double t = in.getDouble("t");
            final double[] addParams = numbers(in, "add_params");
            final double[] params = numbers(in, "start");
            final boolean[] fixed = new boolean[params.length];
            for ( int i = 0; i < fixed.length; ++i ) {
                fixed[i] = in.getJSONArray("fixed").getBoolean(i);
                if ( !fixed[i] )
                    params[i] = NONE;
            }
            specs.defaultValues(params, fixed, forward, t, addParams);
            comparison.tight(name + ": defaults", params, numbers(cpp, "defaults"));
            final double[] guess = params.clone();
            specs.guess(guess, fixed, forward, t, numbers(in, "sample"), addParams);
            comparison.tight(name + ": guess", guess, numbers(cpp, "guess"));
            comparison.tight(name + ": inverse", values(specs.inverse(new Array(guess), fixed, params, forward)),
                    numbers(cpp, "inverse"));
            comparison.tight(name + ": direct",
                    values(specs.direct(new Array(numbers(in, "free")), fixed, params, forward)),
                    numbers(cpp, "direct"));
            comparison.tight(name + ": weight", specs.weight(0.9 * forward, forward, 0.3, addParams),
                    cpp.getDouble("weight"));
        }
        comparison.verify();
    }

    @Test
    public void sabrRefusesParametersAndStrikes() {
        final ReferenceReader reference = ReferenceReader.load(REFERENCE);
        final Array x = new Array(new double[] { 0.020, 0.025, 0.030, 0.035, 0.040 });
        final Array y = new Array(new double[] { 0.225, 0.190, 0.178, 0.163, 0.166 });
        for ( final String name : reference.caseNames() ) {
            if ( !name.startsWith("sabr_message") )
                continue;
            final double[] a = CppComparison.numbers((JSONArray) reference.getCase(name).inputs().get("arguments"));
            final Runnable read = () -> new SABRInterpolation(x, y, 1.5, a[0], a[1], a[2], a[3], a[4], true, true,
                    true, true, false, null, null, 0.002, false, 50, a[5]).op(a[6], true);
            final Object cpp = reference.getCase(name).expectedRaw();
            if ( cpp instanceof String message ) {
                final LibraryException e = assertThrows(name, LibraryException.class, read::run);
                // whole numbers and rates are printed in another way
                assertEquals(name, message.replaceAll(": -1.000000 %\\+0.000000 %", ": -0.01+0"),
                        e.getMessage().replaceAll("\\.0 not", " not"));
            } else
                read.run();
        }
    }
}
