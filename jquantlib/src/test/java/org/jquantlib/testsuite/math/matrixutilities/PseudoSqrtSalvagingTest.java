/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.matrixutilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.PseudoSqrt;
import org.jquantlib.math.matrixutilities.PseudoSqrt.SalvagingAlgorithm;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link PseudoSqrt} against C++ for every salvaging algorithm, on matrices with a negative eigenvalue and on one
 * without. Reference: {@code migration-harness/cpp/probes/math/matrixutilities/pseudosqrt_salvaging_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class PseudoSqrtSalvagingTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("math/matrixutilities/pseudosqrt_salvaging");

    private final String name;

    public PseudoSqrtSalvagingTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static Matrix matrix(final JSONArray rows) {
        final double[][] values = new double[rows.length()][];
        for (int i = 0; i < values.length; i++) {
            final JSONArray row = rows.getJSONArray(i);
            values[i] = new double[row.length()];
            for (int j = 0; j < row.length(); j++) {
                values[i][j] = row.getDouble(j);
            }
        }
        return new Matrix(values);
    }

    private static Matrix compute(final JSONObject in) {
        final Matrix m = matrix(in.getJSONArray("matrix"));
        final SalvagingAlgorithm sa = SalvagingAlgorithm.valueOf(in.getString("algorithm"));
        return in.getString("function").equals("pseudoSqrt")
                ? PseudoSqrt.pseudoSqrt(m, sa)
                : PseudoSqrt.rankReducedSqrt(m, in.getInt("maxRank"), in.getDouble("percentage"), sa);
    }

    private static double distance(final Matrix root, final Matrix target) {
        final Matrix difference = root.mul(root.transpose()).sub(target);
        double sum = 0.0;
        for (int i = 0; i < difference.rows(); i++) {
            for (int j = 0; j < difference.cols(); j++) {
                sum += difference.get(i, j) * difference.get(i, j);
            }
        }
        return Math.sqrt(sum);
    }

    @Test(timeout = 30_000)
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (expected.has("throws")) {
            assertThrows(RuntimeException.class, () -> compute(in));
            return;
        }
        final Matrix m = compute(in);
        final Matrix cpp = matrix(expected.getJSONArray("matrix"));
        assertEquals("rows", cpp.rows(), m.rows());
        assertEquals("columns", cpp.cols(), m.cols());
        if (name.equals("pseudoSqrt/Hypersphere/bad_correlation_4")) {
            // The minimum is flat: C++'s own root moves by 3e-8 when its input changes in the last bit. How close the root
            // comes to the given matrix moves by 1.43918e-11 relative for a one-ulp correlation change.
            final Matrix target = matrix(in.getJSONArray("matrix"));
            final double distance = distance(cpp, target);
            assertEquals("distance", distance, distance(m, target), 1.44e-11 * distance);
            return;
        }
        // These two run an optimizer on a finite-difference gradient with a step of 1e-8, which magnifies rounding.
        // One ulp in a C++ correlation moves the 3x3 hypersphere root by 7.3e-9.
        // The 3x3 lower triangular root moves by 5.19684e-11 for the same perturbation.
        // Its 4x4 counterpart differs by 1.63911e-9 between Linux and macOS.
        final double limit = switch (name) {
            case "pseudoSqrt/Hypersphere/bad_correlation_3" -> 7.4e-9;
            case "pseudoSqrt/LowerDiagonal/bad_correlation_3" -> 5.20e-11;
            default -> 1.64e-9;
        };
        final boolean optimized = name.startsWith("pseudoSqrt/Hypersphere/bad") || name.startsWith("pseudoSqrt/LowerDiagonal/bad");
        for (int i = 0; i < cpp.rows(); i++) {
            for (int j = 0; j < cpp.cols(); j++) {
                final double actual = m.get(i, j);
                assertTrue("[" + i + "][" + j + "]: expected " + cpp.get(i, j) + ", got " + actual,
                        optimized ? Math.abs(actual - cpp.get(i, j)) <= limit
                                  : Tolerance.tight(actual, cpp.get(i, j)));
            }
        }
    }
}
