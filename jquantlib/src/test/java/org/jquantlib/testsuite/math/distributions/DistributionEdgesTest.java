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
package org.jquantlib.testsuite.math.distributions;

import java.util.function.DoubleSupplier;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.BinomialDistribution;
import org.jquantlib.math.distributions.BivariateCumulativeStudentDistribution;
import org.jquantlib.math.distributions.CumulativeBinomialDistribution;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.CumulativeStudentDistribution;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.distributions.InverseCumulativePoisson;
import org.jquantlib.math.distributions.InverseCumulativeStudent;
import org.jquantlib.math.distributions.MaddockCumulativeNormal;
import org.jquantlib.math.distributions.MaddockInverseCumulativeNormal;
import org.jquantlib.math.distributions.MoroInverseCumulativeNormal;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.distributions.PoissonDistribution;
import org.jquantlib.math.distributions.StudentDistribution;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * The distributions at the ends of their domains, far in the tails and beyond, with the errors that they raise there.
 * Reference: {@code cpp/probes/math/distributions/distribution_edges_probe.cpp}.
 */
public class DistributionEdgesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/distributions/distribution_edges");

    private final ReferenceCheck check = new ReferenceCheck();

    @After
    public void noDifference() {
        check.assertNoDifference();
    }

    private static JSONObject cpp(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    /** f at each x of the table [[x, f(x)], ...], where C++ has a value, a message or an error of Boost. */
    private void table(final String what, final Object table, final Ops.DoubleOp f) {
        for (final Object o : (JSONArray) table) {
            final JSONArray row = (JSONArray) o;
            final double x = row.get(0) instanceof String ? Double.parseDouble(row.getString(0)) : row.getDouble(0);
            value(what + " at " + x, row.get(1), () -> f.op(x));
        }
    }

    private void value(final String what, final Object expected, final DoubleSupplier f) {
        if (expected.equals("error of Boost")) {
            check.same(what, "refused", () -> {
                try {
                    return f.getAsDouble();
                } catch (final LibraryException e) {
                    return "refused";
                }
            });
        } else if (expected instanceof String && ((String) expected).startsWith("error: ")) {
            check.error(what, ((String) expected).substring(7), f::getAsDouble);
        } else {
            check.value(what, expected, f);
        }
    }

    @Test
    public void inverseNormalAtTheEnds() {
        final JSONObject expected = cpp("inverse normal");
        table("acklam", expected.get("acklam"), new InverseCumulativeNormal());
        table("moro", expected.get("moro"), new MoroInverseCumulativeNormal());
        table("maddock", expected.get("maddock"), new MaddockInverseCumulativeNormal());
    }

    @Test
    public void normalFarInTheTails() {
        final JSONObject expected = cpp("normal");
        final NormalDistribution density = new NormalDistribution();
        final CumulativeNormalDistribution cumulative = new CumulativeNormalDistribution();
        table("density", expected.get("density"), density);
        table("density derivative", expected.get("density_derivative"), density::derivative);
        table("shifted density derivative", expected.get("shifted_density_derivative"),
                new NormalDistribution(3.0, 2.0)::derivative);
        table("cumulative", expected.get("cumulative"), cumulative);
        table("shifted cumulative", expected.get("shifted_cumulative"), new CumulativeNormalDistribution(3.0, 2.0));
        table("cumulative derivative", expected.get("cumulative_derivative"), cumulative::derivative);
        table("maddock cumulative", expected.get("maddock_cumulative"), new MaddockCumulativeNormal());
    }

    @Test
    public void sigmaMustBePositive() {
        final JSONObject expected = cpp("sigma");
        table("density", expected.get("density"), s -> new NormalDistribution(0.0, s).op(0.3));
        table("cumulative", expected.get("cumulative"), s -> new CumulativeNormalDistribution(0.0, s).op(0.3));
        table("acklam", expected.get("acklam"), s -> new InverseCumulativeNormal(0.0, s).op(0.3));
        table("moro", expected.get("moro"), s -> new MoroInverseCumulativeNormal(0.0, s).op(0.3));
        table("maddock", expected.get("maddock"), s -> new MaddockCumulativeNormal(0.0, s).op(0.3));
        table("maddock inverse", expected.get("maddock_inverse"),
                s -> new MaddockInverseCumulativeNormal(0.0, s).op(0.3));
    }

    /** Boost has exact formulas for 1, 2 and 4 degrees of freedom and changes to the normal distribution above 2^28. */
    @Test
    public void inverseStudent() {
        for (final String name : REFERENCE.caseNames()) {
            if (name.startsWith("inverse student")) {
                table(name, cpp(name).get("inverse"),
                        new InverseCumulativeStudent(REFERENCE.getCase(name).inputs().getInt("n")));
            }
        }
    }

    @Test
    public void degreesOfFreedom() {
        final JSONObject expected = cpp("degrees of freedom");
        table("density", expected.get("density"), n -> new StudentDistribution((int) n).op(0.3));
        table("cumulative", expected.get("cumulative"), n -> new CumulativeStudentDistribution((int) n).op(0.3));
        table("inverse", expected.get("inverse"), n -> new InverseCumulativeStudent((int) n).op(0.3));
        final JSONObject bivariate = cpp("bivariate student");
        table("rho", bivariate.get("rho"), rho -> new BivariateCumulativeStudentDistribution(5, rho).op(0.3, -0.2));
        value("no freedom", bivariate.get("no freedom"),
                () -> new BivariateCumulativeStudentDistribution(0, 0.0).op(0.3, -0.2));
    }

    @Test
    @SuppressWarnings("deprecation")
    public void theSolverParametersOfTheInverseStudentAreIgnored() {
        final double cpp = new InverseCumulativeStudent(5).op(0.01);
        check.value("accuracy", cpp, 0.0, () -> new InverseCumulativeStudent(5, 0.1).op(0.01));
        check.value("iterations", cpp, 0.0, () -> new InverseCumulativeStudent(5, 0.1, 1).op(0.01));
    }

    @Test
    public void poisson() {
        final JSONObject expected = cpp("poisson");
        for (final Object o : expected.getJSONArray("inverse")) {
            final double lambda = ((JSONArray) o).getDouble(0);
            table("lambda " + lambda, ((JSONArray) o).get(1), new InverseCumulativePoisson(lambda));
        }
        table("mu", expected.get("mu"), mu -> new PoissonDistribution(mu).op(0));
        table("lambda", expected.get("lambda"), lambda -> new InverseCumulativePoisson(lambda).op(0.3));
    }

    @Test
    public void peizerPrattKeepsTheDigitsOfSmallValues() {
        for (final Object o : cpp("peizer pratt").getJSONArray("values")) {
            final long n = ((JSONArray) o).getLong(0);
            for (final Object p : ((JSONArray) o).getJSONArray(1)) {
                final JSONArray row = (JSONArray) p;
                final double z = row.get(0) instanceof String ? Double.parseDouble(row.getString(0)) : row.getDouble(0);
                final String what = "n " + n + " at " + z;
                value(what, row.get(1), () -> BinomialDistribution.PeizerPrattMethod2Inversion(z, n));
                if (row.get(1) instanceof Number) {
                    final double small = row.getDouble(1);
                    check.same(what + ", all digits", true, () -> Math.abs(
                            BinomialDistribution.PeizerPrattMethod2Inversion(z, n) - small) <= 1.0e-12 * small);
                }
            }
        }
    }

    @Test
    public void binomial() {
        final JSONObject expected = cpp("binomial");
        table("density", expected.get("density_p"), p -> new BinomialDistribution(p, 4).op(1));
        table("cumulative", expected.get("cumulative_p"), p -> new CumulativeBinomialDistribution(p, 4).op(1));
        value("coefficient", expected.get("coefficient"), () -> BinomialDistribution.binomialCoefficientLn(2, 3));
    }
}
