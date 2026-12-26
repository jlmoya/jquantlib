/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math;

import static org.jquantlib.testsuite.util.CppComparison.numbers;
import static org.junit.Assert.assertEquals;

import java.util.stream.IntStream;

import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.PseudoSqrt;
import org.jquantlib.math.matrixutilities.SymmetricSchurDecomposition;
import org.jquantlib.math.randomnumbers.HaltonRsg;
import org.jquantlib.math.statistics.DiscrepancyStatistics;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class NumericalProbeTest {

    @Test
    public void krugerTail() {
        final ReferenceReader ref = ReferenceReader.load("math/interpolations/cubic_extrapolation_tail");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final CubicInterpolation f = new CubicInterpolation(new Array(numbers(in.getJSONArray("times"))),
                    new Array(numbers(in.getJSONArray("zeroRates"))),
                    CubicInterpolation.DerivativeApprox.valueOf(in.getString("da")), in.getBoolean("monotonic"),
                    CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0,
                    CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0);
            final JSONArray coefficients = cpp.getJSONArray("coefficients");
            assertEquals(coefficients.length(), f.aCoefficients().size());
            for (int i = 0; i < coefficients.length(); ++i) {
                final JSONObject row = coefficients.getJSONObject(i);
                final int j = row.getInt("i");
                check.value("a " + j, row.get("a"), () -> f.aCoefficients().get(j));
                check.value("b " + j, row.get("b"), () -> f.bCoefficients().get(j));
                check.value("c " + j, row.get("c"), () -> f.cCoefficients().get(j));
            }
            for (final Object point : cpp.getJSONArray("extrapolationPoints")) {
                final JSONObject p = (JSONObject) point;
                final double t = p.getDouble("t");
                check.value("zero " + t, p.get("value_zero"), () -> f.op(t, true));
                check.value("first " + t, p.get("derivative"), () -> f.derivative(t, true));
                check.value("second " + t, p.get("secondDerivative"), () -> f.secondDerivative(t, true));
                check.value("discount " + t, p.get("discountFactor"), () -> JQuantMath.exp(-f.op(t, true) * t));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void matrixDecompositions() {
        final ReferenceReader ref = ReferenceReader.load("math/matrixutilities/pseudosqrt_spectral");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            final JSONArray rows = in.getJSONObject("matrix").getJSONArray("data");
            final Matrix matrix = new Matrix(IntStream.range(0, rows.length())
                    .mapToObj(i -> numbers(rows.getJSONArray(i))).toArray(double[][]::new));
            if (in.has("algorithm")) {
                final Matrix root = PseudoSqrt.pseudoSqrt(matrix,
                        PseudoSqrt.SalvagingAlgorithm.valueOf(in.getString("algorithm")));
                compare(check, name, cpp.getJSONObject("sqrt"), root);
            } else {
                final SymmetricSchurDecomposition schur = new SymmetricSchurDecomposition(matrix);
                final Array values = schur.eigenvalues();
                check.values(name, cpp.get("eigenvalues"),
                        () -> IntStream.range(0, values.size()).mapToDouble(values::get).toArray());
                compare(check, name, cpp.getJSONObject("eigenvectors"), schur.eigenvectors());
            }
        }
        check.assertNoDifference();
    }

    private static void compare(final ReferenceCheck check, final String name, final JSONObject cpp, final Matrix m) {
        assertEquals(name, cpp.getInt("rows"), m.rows());
        assertEquals(name, cpp.getInt("columns"), m.columns());
        for (int i = 0; i < m.rows(); ++i) {
            final int row = i;
            check.values(name + " row " + i, cpp.getJSONArray("data").get(i),
                    () -> IntStream.range(0, m.columns()).mapToDouble(j -> m.get(row, j)).toArray());
        }
    }

    @Test
    public void haltonDiscrepancies() {
        final ReferenceReader ref = ReferenceReader.load("math/randomnumbers/halton_discrepancy");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            for (final Object point : cpp.getJSONArray("grid")) {
                final JSONObject p = (JSONObject) point;
                final int dim = p.getInt("dim");
                final HaltonRsg sequence = new HaltonRsg(dim, in.getLong("seed"), in.getBoolean("randomStart"),
                        in.getBoolean("randomShift"));
                final DiscrepancyStatistics stat = new DiscrepancyStatistics(dim);
                for (int i = 0; i < p.getInt("points"); i++) {
                    stat.add(sequence.nextSequence().value());
                }
                check.value(name + " dim " + dim, p.get("discrepancy"), stat::discrepancy);
            }
        }
        check.assertNoDifference();
    }
}
