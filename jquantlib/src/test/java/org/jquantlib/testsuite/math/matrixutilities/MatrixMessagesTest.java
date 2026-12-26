/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.matrixutilities;

import java.util.function.Supplier;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.BasisIncompleteOrdered;
import org.jquantlib.math.matrixutilities.BiCGStab;
import org.jquantlib.math.matrixutilities.CholeskyDecomposition;
import org.jquantlib.math.matrixutilities.CovarianceDecomposition;
import org.jquantlib.math.matrixutilities.FactorReduction;
import org.jquantlib.math.matrixutilities.GMRES;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.PseudoSqrt;
import org.jquantlib.math.matrixutilities.SparseILUPreconditioner;
import org.jquantlib.math.matrixutilities.SparseMatrix;
import org.jquantlib.math.matrixutilities.SymmetricSchurDecomposition;
import org.jquantlib.math.matrixutilities.TapCorrelations;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * What arrays, matrices and the matrix utilities say when they refuse their arguments, the reduction of a correlation
 * matrix to one factor and the parametrisations of correlation matrices by angles, against C++. Reference:
 * {@code migration-harness/cpp/probes/math/matrixutilities/matrix_messages_probe.cpp}.
 */
public class MatrixMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/matrixutilities/matrix_messages");

    private final ReferenceCheck check = new ReferenceCheck();

    private static Array array(final double... values) {
        return new Array(values);
    }

    private static Matrix ones(final int rows, final int columns) {
        return new Matrix(rows, columns).fill(1.0);
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private void matrix(final String name, final Supplier<Matrix> calculated) {
        final org.json.JSONArray rows = (org.json.JSONArray) REFERENCE.getCase(name).expectedRaw();
        for ( int i = 0; i < rows.length(); ++i ) {
            final int row = i;
            check.values(name + ", row " + i, rows.get(i), () -> {
                final Matrix m = calculated.get();
                final double[] values = new double[m.cols()];
                for ( int j = 0; j < values.length; ++j ) {
                    values[j] = m.get(row, j);
                }
                return values;
            });
        }
        check.value(name + ", number of rows", rows.length(), () -> calculated.get().rows());
    }

    @Test
    public void arrays() {
        final Array two = array(1.0, 2.0);
        final Array three = array(1.0, 2.0, 3.0);
        refused("array +=", () -> two.addAssign(three));
        refused("array -=", () -> two.subAssign(three));
        refused("array *=", () -> two.mulAssign(three));
        refused("array /=", () -> two.divAssign(three));
        refused("array +", () -> two.add(three));
        refused("array -", () -> two.sub(three));
        refused("array *", () -> two.mul(three));
        refused("array /", () -> two.div(three));
        refused("dot product, longer", () -> two.dotProduct(three));
        refused("dot product, shorter", () -> three.dotProduct(two));
        check.assertNoDifference();
    }

    @Test
    public void matrices() {
        final Array two = array(1.0, 2.0);
        final Matrix wide = ones(2, 3);
        final Matrix square = ones(2, 2);
        final Matrix m = new Matrix(new double[][] {{1.0, -2.0, 3.5}, {0.25, -4.0, 6.0}});
        final Matrix minus = m.negative();
        matrix("unary minus", () -> minus);
        matrix("matrix after its unary minus", () -> m);
        refused("matrix +=", () -> wide.addAssign(square));
        refused("matrix -=", () -> wide.subAssign(square));
        refused("matrix +", () -> wide.add(square));
        refused("matrix -", () -> wide.sub(square));
        refused("matrix * matrix", () -> wide.mul(square));
        refused("matrix * array", () -> wide.mul(two));
        refused("array * matrix", () -> array(1.0, 1.0, 1.0).mul(wide));
        refused("inverse, not square", wide::inverse);
        refused("inverse, singular", square::inverse);
        refused("determinant, not square", wide::determinant);
        refused("Schur, null matrix", () -> new SymmetricSchurDecomposition(new Matrix(0, 0)));
        refused("Schur, null matrix", () -> new SymmetricSchurDecomposition(new Matrix()));
        refused("Schur, not square", () -> new SymmetricSchurDecomposition(wide));
        refused("pseudo root, not square", () -> PseudoSqrt.pseudoSqrt(wide, PseudoSqrt.SalvagingAlgorithm.Spectral));
        refused("reduced root, not square",
                () -> PseudoSqrt.rankReducedSqrt(wide, 2, 1.0, PseudoSqrt.SalvagingAlgorithm.Spectral));
        refused("reduced root, not square and nothing retained",
                () -> PseudoSqrt.rankReducedSqrt(wide, 2, 0.0, PseudoSqrt.SalvagingAlgorithm.Spectral));
        final Matrix negative = new Matrix(new double[][] {{1.0, 2.0}, {2.0, 1.0}});
        refused("pseudo root, negative", () -> PseudoSqrt.pseudoSqrt(negative, PseudoSqrt.SalvagingAlgorithm.None));
        refused("principal root, negative", () -> PseudoSqrt.pseudoSqrt(negative, PseudoSqrt.SalvagingAlgorithm.Principal));
        refused("reduced root, negative",
                () -> PseudoSqrt.rankReducedSqrt(negative, 2, 1.0, PseudoSqrt.SalvagingAlgorithm.None));
        refused("Cholesky, not square", () -> CholeskyDecomposition.CholeskyDecomposition(wide, false));
        refused("covariance, diagonal", () -> CovarianceDecomposition.getCovariance(new double[] {0.1, 0.2},
                new Matrix(new double[][] {{1.0, 0.5}, {0.5, 1.0123456789}})));
        refused("covariance, not square", () -> new CovarianceDecomposition(wide));
        refused("basis", () -> new BasisIncompleteOrdered(3).addVector(two));
        check.assertNoDifference();
    }

    @Test
    public void solvers() {
        final Array b = array(1.0, 2.0);
        refused("BiCGStab, iterations", () -> new BiCGStab(x -> x.mul(2.0), 0, 1.0e-8).solve(b));
        refused("BiCGStab, convergence",
                () -> new BiCGStab(x -> array(x.get(1), -x.get(0)), 10, 1.0e-8).solve(b));
        refused("BiCGStab, not a number",
                () -> new BiCGStab(x -> array(Double.NaN, Double.NaN), 10, 1.0e-8).solve(b));
        refused("GMRES, iterations", () -> new GMRES(x -> x.mul(2.0), 0, 1.0e-8));
        refused("GMRES, convergence", () -> new GMRES(x -> array(x.get(1), -x.get(0)), 1, 1.0e-8).solve(b));
        refused("GMRES, restart",
                () -> new GMRES(x -> array(x.get(1), -x.get(0)), 1, 1.0e-8).solveWithRestart(2, b));
        final SparseMatrix wide = new SparseMatrix(2, 3);
        wide.set(0, 0, 1.0);
        refused("incomplete LU", () -> new SparseILUPreconditioner(wide));
        refused("sparse product", () -> wide.mul(b));
        check.assertNoDifference();
    }

    @Test
    public void correlations() {
        final Matrix one = new Matrix(new double[][] {{1.0, 0.72, 0.63}, {0.72, 1.0, 0.56}, {0.63, 0.56, 1.0}});
        check.values("one factor", REFERENCE.getCase("one factor").expectedRaw(),
                () -> FactorReduction.factorReduction(one, 50));
        check.value("the matrix stays as it was", 1.0, () -> one.get(0, 0));
        refused("one factor, no convergence", () -> FactorReduction.factorReduction(one, 1));
        refused("one factor, not square", () -> FactorReduction.factorReduction(ones(2, 3)));

        final Array angles = array(0.3, 0.7, 1.1);
        matrix("angles", () -> TapCorrelations.triangularAnglesParametrization(angles, 3, 3));
        matrix("angles, rank two", () -> TapCorrelations.triangularAnglesParametrization(angles, 4, 2));
        matrix("market model angles", () -> TapCorrelations.lmmTriangularAnglesParametrization(angles, 4, 4));
        matrix("unconstrained", () -> TapCorrelations.triangularAnglesParametrizationUnconstrained(angles, 3, 3));
        matrix("market model, unconstrained",
                () -> TapCorrelations.lmmTriangularAnglesParametrizationUnconstrained(angles, 4, 4));
        matrix("rank three", () -> TapCorrelations.triangularAnglesParametrizationRankThree(0.4, 1.2, -0.3, 4));
        matrix("rank three from an array",
                () -> TapCorrelations.triangularAnglesParametrizationRankThreeVectorial(angles, 4));
        refused("angles, other number", () -> TapCorrelations.triangularAnglesParametrization(angles, 4, 3));
        refused("rank three, other number",
                () -> TapCorrelations.triangularAnglesParametrizationRankThreeVectorial(array(0.1, 0.2), 4));
        check.assertNoDifference();
    }
}
