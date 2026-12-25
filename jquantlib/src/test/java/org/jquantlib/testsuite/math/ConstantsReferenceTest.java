/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.MaddockCumulativeNormal;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The constants of {@code ql/mathconstants.hpp}, and what is computed from them. Reference:
 * {@code migration-harness/cpp/probes/python/math_constants.cpp}.
 */
public class ConstantsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/math_constants");

    private final CppComparison comparison = new CppComparison();

    @Test
    public void constantsAreThoseOfCpp() throws ReflectiveOperationException {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("constants").expectedRaw();
        for (final String name : cpp.keySet()) {
            comparison.exact(name, Constants.class.getField(name).getDouble(null), cpp.getDouble(name));
        }
        comparison.verify();
    }

    @Test
    public void productsAreThoseOfCpp() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("products").expectedRaw();
        assertEquals("products", 3, cpp.length());
        comparison.exact("M_1_SQRT2PI", Constants.M_1_SQRT2PI, cpp.getDouble("M_SQRT_2*M_1_SQRTPI"));
        final double sqrt2Pi = Constants.M_SQRT2 * Constants.M_SQRTPI;
        comparison.exact("M_SQRT2*M_SQRTPI", sqrt2Pi, cpp.getDouble("M_SQRT2*M_SQRTPI"));
        comparison.exact("1/(M_SQRT2*M_SQRTPI)", 1.0 / sqrt2Pi, cpp.getDouble("1/(M_SQRT2*M_SQRTPI)"));
        comparison.verify();
    }

    /** At its mean the density is the normalization factor itself, as exp(0) is exact. */
    @Test
    public void peakOfTheNormalDensity() {
        for (final Object o : REFERENCE.getCase("normal_peak").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final double sigma = cpp.getDouble("sigma");
            comparison.exact("sigma " + sigma, new NormalDistribution(0.3, sigma).op(0.3), cpp.getDouble("pdf"));
        }
        comparison.verify();
    }

    @Test
    public void normalDistribution() {
        for (final Object o : REFERENCE.getCase("normal").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final double x = cpp.getDouble("x");
            comparison.relative("pdf " + x, new NormalDistribution().op(x), cpp.getDouble("pdf"), 1.0e-12);
            comparison.relative("cdf " + x, new CumulativeNormalDistribution().op(x), cpp.getDouble("cdf"), 1.0e-12);
            comparison.relative("cdf derivative " + x, new CumulativeNormalDistribution().derivative(x),
                    cpp.getDouble("cdf_derivative"), 1.0e-12);
            comparison.relative("Maddock cdf " + x, new MaddockCumulativeNormal().op(x),
                    cpp.getDouble("maddock_cdf"), 1.0e-12);
        }
        comparison.verify();
    }

    @Test
    public void integralOfAGaussianPolynomial() {
        for (final Object o : REFERENCE.getCase("polynomial_integral").expectedArray()) {
            final JSONObject cpp = (JSONObject) o;
            final JSONArray args = cpp.getJSONArray("args");
            final double[] a = CppComparison.numbers(args);
            comparison.tight(args.toString(), Gaussian1dModel.gaussianShiftedPolynomialIntegral(
                    a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7]), cpp.getDouble("value"));
        }
        comparison.verify();
    }
}
