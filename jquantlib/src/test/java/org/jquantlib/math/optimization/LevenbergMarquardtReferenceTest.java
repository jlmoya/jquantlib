/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.math.optimization;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The building blocks of MINPACK, {@code lmdif} itself and {@link LevenbergMarquardt} against C++, with all evaluation
 * counts and flags. The cost functions use only correctly rounded operations, so the comparison is exact. It is in this
 * package because the building blocks are. Reference:
 * {@code migration-harness/cpp/probes/python/math_levenbergmarquardt.cpp}.
 */
public class LevenbergMarquardtReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/math_levenbergmarquardt");

    private final CppComparison comparison = new CppComparison();

    @Test
    public void enorm() {
        for (final JSONObject c : cases("enorm")) {
            final double[] x = numbers(c, "x");
            comparison.exact("enorm " + c.get("x"), Minpack.enorm(x.length, x), c.getDouble("norm"));
        }
        comparison.verify();
    }

    @Test
    public void qrfac() {
        for (final JSONObject c : cases("qrfac")) {
            final int m = c.getInt("m");
            final int n = c.getInt("n");
            final double[] a = numbers(c, "a");
            final int[] ipvt = new int[n];
            Arrays.setAll(ipvt, j -> j);
            final double[] rdiag = new double[n];
            final double[] acnorm = new double[n];
            Minpack.qrfac(m, n, a, m, c.getBoolean("pivot") ? 1 : 0, ipvt, n, rdiag, acnorm, new double[n]);
            exact(c, "factored", a);
            exact(c, "rdiag", rdiag);
            exact(c, "acnorm", acnorm);
            exact(c, "ipvt", ipvt);
        }
        comparison.verify();
    }

    @Test
    public void qrsolv() {
        for (final JSONObject c : cases("qrsolv")) {
            final int n = c.getInt("n");
            final double[] r = numbers(c, "r");
            final double[] x = new double[n];
            final double[] sdiag = new double[n];
            Minpack.qrsolv(n, r, n, integers(c, "ipvt"), numbers(c, "diag"), numbers(c, "qtb"), x, sdiag,
                    new double[n]);
            exact(c, "r_out", r);
            exact(c, "x", x);
            exact(c, "sdiag", sdiag);
        }
        comparison.verify();
    }

    @Test
    public void lmpar() {
        for (final JSONObject c : cases("lmpar")) {
            final int n = c.getInt("n");
            final double[] par = {c.getDouble("par_in")};
            final double[] x = new double[n];
            Minpack.lmpar(n, numbers(c, "r"), n, integers(c, "ipvt"), numbers(c, "diag"), numbers(c, "qtb"),
                    c.getDouble("delta"), par, x, new double[n], new double[n], new double[n]);
            exact(c, "x", x);
            comparison.exact(label(c) + "par", par[0], c.getDouble("par"));
        }
        comparison.verify();
    }

    @Test
    public void fdjac2() {
        for (final JSONObject c : cases("fdjac2")) {
            final Residuals f = new Residuals(c.getString("function"), false);
            final double[] x = numbers(c, "x");
            final double[] fvec = doubles(f.values(new Array(x)));
            final double[] fjac = new double[fvec.length * x.length];
            final List<Integer> flags = new ArrayList<>();
            final int[] iflag = {2};
            Minpack.fdjac2(fvec.length, x.length, x, fvec, fjac, iflag, c.getDouble("epsfcn"),
                    new double[fvec.length], callback(f, flags, c.getInt("abort_at")));
            exact(c, "fjac", fjac);
            comparison.same(label(c) + "iflag", iflag[0], c.getInt("iflag"));
            comparison.same(label(c) + "calls", flags.size(), c.getInt("calls"));
        }
        comparison.verify();
    }

    @Test
    public void lmdif() {
        for (final JSONObject c : cases("lmdif")) {
            final Residuals f = new Residuals(c.getString("function"), c.getBoolean("analytic"));
            final double[] x = numbers(c, "start");
            final int n = x.length;
            final int m = f.values(new Array(x)).size();
            final boolean ownScale = c.getJSONArray("scale").length() > 0;
            final double[] diag = ownScale ? numbers(c, "scale") : new double[n];
            final double[] fvec = new double[m];
            final double[] fjac = new double[m * n];
            final double[] qtf = new double[n];
            final int[] ipvt = new int[n];
            final int[] info = {-99};
            final int[] nfev = {-99};
            final List<Integer> flags = new ArrayList<>();
            final Minpack.LmdifCostFunction jacobian = (rows, columns, at, to, iflag) -> {
                final Matrix j = new Matrix(rows, columns);
                f.jacobian(j, new Array(at));
                for (int column = 0; column < columns; column++) {
                    for (int row = 0; row < rows; row++) {
                        to[row + rows * column] = j.get(row, column);
                    }
                }
            };
            Minpack.lmdif(m, n, x, fvec, c.getDouble("ftol"), c.getDouble("xtol"), c.getDouble("gtol"),
                    c.getInt("maxfev"), 1e-8, diag, ownScale ? 2 : 1, c.getDouble("factor"), c.getInt("nprint"), info,
                    nfev, fjac, m, ipvt, qtf, new double[n], new double[n], new double[n], new double[m],
                    callback(f, flags, c.getInt("abort_at")), c.getBoolean("analytic") ? jacobian : null);
            comparison.same(label(c) + "info", info[0], c.getInt("info"));
            comparison.same(label(c) + "nfev", nfev[0], c.getInt("nfev"));
            comparison.same(label(c) + "flags", flags.toString(), list(c, "flags"));
            exact(c, "x", x);
            exact(c, "fvec", fvec);
            exact(c, "diag", diag);
            exact(c, "qtf", qtf);
            exact(c, "ipvt", ipvt);
            final double[] upper = numbers(c, "r"); // R by columns, if there is one
            for (int j = 0, k = 0; j < n && k < upper.length; j++) {
                for (int i = 0; i <= j; i++, k++) {
                    comparison.exact(label(c) + "r[" + i + "][" + j + "]", fjac[i + m * j], upper[k]);
                }
            }
        }
        comparison.verify();
    }

    @Test
    public void minimize() {
        for (final JSONObject c : cases("minimize")) {
            final long maxIterations = c.getLong("max_iterations");
            if (maxIterations > Integer.MAX_VALUE) {
                continue; // a Size of C++ that EndCriteria cannot hold in Java
            }
            final Residuals f = new Residuals(c.getString("function"), c.getString("jacobian").equals("analytic"));
            final String bounds = c.getString("constraint");
            final Constraint constraint = bounds.equals("positive") ? new PositiveConstraint()
                    : bounds.equals("boundary") ? new BoundaryConstraint(0.5, 2.0) : new NoConstraint();
            final Problem problem = new Problem(f, constraint, new Array(numbers(c, "start")));
            final EndCriteria endCriteria =
                    new EndCriteria((int) maxIterations, 2, 1e-10, c.getDouble("function_epsilon"), 1e-10);
            final LevenbergMarquardt method = new LevenbergMarquardt(c.getDouble("epsfcn"), c.getDouble("xtol"),
                    c.getDouble("gtol"), !c.getString("jacobian").equals("none"));
            String error = "none";
            try {
                final EndCriteria.Type type = method.minimize(problem, endCriteria);
                if (c.has("type")) {
                    comparison.same(label(c) + "type", type.ordinal(), c.getInt("type"));
                    exact(c, "x", doubles(problem.currentValue()));
                    comparison.exact(label(c) + "value", problem.functionValue(), c.getDouble("value"));
                }
            } catch (final LibraryException e) {
                error = e.getMessage();
            }
            comparison.same(label(c) + "error", error, c.optString("error", "none"));
            comparison.same(label(c) + "evaluations", problem.functionEvaluation(), c.getInt("evaluations"));
            comparison.same(label(c) + "value calls", f.valueCalls, c.getInt("value_calls"));
            comparison.same(label(c) + "Jacobian calls", f.jacobianCalls, c.getInt("jacobian_calls"));
        }
        comparison.verify();
    }

    private static List<JSONObject> cases(final String section) {
        final List<JSONObject> result = new ArrayList<>();
        for (final Object c : REFERENCE.getCase(section).expectedArray()) {
            result.add((JSONObject) c);
        }
        return result;
    }

    private static double[] numbers(final JSONObject c, final String key) {
        return CppComparison.numbers(c.getJSONArray(key));
    }

    private static int[] integers(final JSONObject c, final String key) {
        final JSONArray raw = c.getJSONArray(key);
        final int[] result = new int[raw.length()];
        Arrays.setAll(result, raw::getInt);
        return result;
    }

    private static String list(final JSONObject c, final String key) {
        return Arrays.toString(integers(c, key));
    }

    private static double[] doubles(final Array a) {
        final double[] result = new double[a.size()];
        Arrays.setAll(result, a::get);
        return result;
    }

    private static String label(final JSONObject c) {
        return c.optString("name", c.optString("function")) + ": ";
    }

    private void exact(final JSONObject c, final String key, final double[] java) {
        comparison.exact(label(c) + key, java, numbers(c, key));
    }

    private void exact(final JSONObject c, final String key, final int[] java) {
        comparison.same(label(c) + key, Arrays.toString(java), list(c, key));
    }

    /** The residuals as MINPACK wants them, noting the flag of every call. */
    private static Minpack.LmdifCostFunction callback(final Residuals f, final List<Integer> flags,
            final int abortAt) {
        return (m, n, x, fvec, iflag) -> {
            flags.add(iflag[0]);
            final double[] r = doubles(f.values(new Array(x)));
            System.arraycopy(r, 0, fvec, 0, r.length);
            if (flags.size() == abortAt) {
                iflag[0] = -7;
            }
        };
    }

    /** The residuals of the probe and their derivatives. Counts the calls it gets. */
    private static final class Residuals extends CostFunction {
        private final String f;
        private final boolean analytic;
        private int valueCalls;
        private int jacobianCalls;

        private Residuals(final String f, final boolean analytic) {
            this.f = f;
            this.analytic = analytic;
        }

        @Override
        public Array values(final Array a) {
            valueCalls++;
            final double[] x = doubles(a);
            switch (f) {
            case "rosenbrock":
            case "gap":
                return array(10.0 * (x[1] - x[0] * x[0]), 1.0 - x[0]);
            case "powell":
                return array(x[0] + 10.0 * x[1], Math.sqrt(5.0) * (x[2] - x[3]),
                        (x[1] - 2.0 * x[2]) * (x[1] - 2.0 * x[2]), Math.sqrt(10.0) * (x[0] - x[3]) * (x[0] - x[3]));
            case "sum":
                return array(x[0] + x[1] - 1.0, 2.0 * (x[0] + x[1]) - 3.0, (x[0] + x[1]) * (x[0] + x[1]));
            case "constant":
                return array(1.0, 2.0);
            case "offset":
                return array(x[0] - 0.1, x[0] - 0.2, x[0] - 0.7, 4.0);
            case "misled":
                return array(1.0 + 1000.0 * (x[0] - 3.0), 0.5);
            case "short":
                return array(x[0] - 1.0);
            case "quintic":
                final double[] q = new double[60];
                for (int i = 0; i < q.length; i++) {
                    final double t = i / 20.0;
                    q[i] = x[0] + t * (x[1] + t * (x[2] + t * (x[3] + t * x[4])))
                            - (1.0 / (1.0 + t) + 0.01 * (i % 7 - 3.0));
                }
                return array(q);
            default:
                final double[] r = new double[8];
                for (int i = 0; i < r.length; i++) {
                    final double t = 0.5 * (i + 1);
                    r[i] = f.equals("rational")
                            ? x[0] / (1.0 + x[1] * t) - (3.0 / (1.0 + 0.7 * t) + 0.01 * (i % 3 - 1.0))
                            : x[0] * t + Math.sqrt(x[1]) - (0.3 * t + 0.1 + 0.01 * (i % 3 - 1.0));
                }
                return array(r);
            }
        }

        @Override
        public void jacobian(final Matrix jac, final Array a) {
            jacobianCalls++;
            if (!analytic) {
                super.jacobian(jac, a);
                return;
            }
            final double[] x = doubles(a);
            jac.fill(0.0);
            switch (f) {
            case "gap":
            case "rosenbrock":
                if (f.equals("gap") && x[0] > -1.0 && x[0] < 0.0) {
                    jac.fill(Double.NaN);
                    break;
                }
                jac.set(0, 0, -20.0 * x[0]);
                jac.set(0, 1, 10.0);
                jac.set(1, 0, -1.0);
                break;
            case "powell":
                jac.set(0, 0, 1.0);
                jac.set(0, 1, 10.0);
                jac.set(1, 2, Math.sqrt(5.0));
                jac.set(1, 3, -Math.sqrt(5.0));
                jac.set(2, 1, 2.0 * (x[1] - 2.0 * x[2]));
                jac.set(2, 2, -4.0 * (x[1] - 2.0 * x[2]));
                jac.set(3, 0, 2.0 * Math.sqrt(10.0) * (x[0] - x[3]));
                jac.set(3, 3, -2.0 * Math.sqrt(10.0) * (x[0] - x[3]));
                break;
            case "misled":
                jac.set(0, 0, -1000.0);
                break;
            case "offset":
                for (int i = 0; i < 3; i++) {
                    jac.set(i, 0, 1.0);
                }
                break;
            default:
                for (int i = 0; i < jac.rows(); i++) {
                    final double t = 0.5 * (i + 1);
                    final boolean rational = f.equals("rational");
                    jac.set(i, 0, rational ? 1.0 / (1.0 + x[1] * t) : t);
                    jac.set(i, 1, rational ? -x[0] * t / ((1.0 + x[1] * t) * (1.0 + x[1] * t))
                            : 0.5 / Math.sqrt(x[1]));
                }
            }
        }

        private static Array array(final double... values) {
            return new Array(values);
        }
    }
}
