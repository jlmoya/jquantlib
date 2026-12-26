/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.jquantlib.testsuite.util.CppComparison.numbers;

import java.util.Arrays;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.termstructures.yieldcurves.FittedBondDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.FittingMethod;
import org.jquantlib.termstructures.yieldcurves.NelsonSiegelFitting;
import org.jquantlib.termstructures.yieldcurves.SimplePolynomialFitting;
import org.jquantlib.termstructures.yieldcurves.SvenssonFitting;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;

public class ParametricBondCurveReferenceTest {

    @Test
    public void discounts() {
        final ReferenceReader ref = ReferenceReader.load("termstructures/yield/fitted_bond_curve");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final FittingMethod fit = switch (name) {
                case "nelson_siegel_basic" -> new NelsonSiegelFitting();
                case "svensson_basic" -> new SvenssonFitting();
                case "simple_polynomial_d3_constrained", "simple_polynomial_d2_unconstrained" ->
                        new SimplePolynomialFitting(in.getInt("degree"), in.getBoolean("constrainAtZero"));
                default -> throw new AssertionError(name);
            };
            final Date today = new Date(15, Month.July, 2019);
            final FittedBondDiscountCurve curve = new FittedBondDiscountCurve(today, fit,
                    new Array(numbers(in.getJSONArray("params"))), today.add(new Period(20, TimeUnit.Years)),
                    new Actual365Fixed());
            check.values(name, cpp.get("discounts"),
                    () -> Arrays.stream(numbers(in.getJSONArray("grid"))).map(curve::discount).toArray());
        }
        check.assertNoDifference();
    }
}
