// migration-harness/cpp/probes/math/matrixutilities/matrix_messages_probe.cpp
// What arrays, matrices and the matrix utilities say when they refuse their arguments, the reduction of a correlation
// matrix to one factor and the parametrisations of correlation matrices by angles.

#include <ql/version.hpp>
#include <ql/math/matrix.hpp>
#include <ql/math/matrixutilities/basisincompleteordered.hpp>
#include <ql/math/matrixutilities/bicgstab.hpp>
#include <ql/math/matrixutilities/choleskydecomposition.hpp>
#include <ql/math/matrixutilities/factorreduction.hpp>
#include <ql/math/matrixutilities/getcovariance.hpp>
#include <ql/math/matrixutilities/gmres.hpp>
#include <ql/math/matrixutilities/pseudosqrt.hpp>
#include <ql/math/matrixutilities/sparseilupreconditioner.hpp>
#include <ql/math/matrixutilities/sparsematrix.hpp>
#include <ql/math/matrixutilities/symmetricschurdecomposition.hpp>
#include <ql/math/matrixutilities/tapcorrelations.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("math/matrixutilities/matrix_messages", QL_VERSION, "matrix_messages_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    std::vector<std::vector<Real>> rows(const Matrix& m) {
        std::vector<std::vector<Real>> r;
        for (Size i = 0; i < m.rows(); ++i)
            r.emplace_back(m.row_begin(i), m.row_end(i));
        return r;
    }

    void arrays() {
        const Array two{1.0, 2.0}, three{1.0, 2.0, 3.0};
        Array a = two;
        refused("array +=", [&] { a += three; });
        refused("array -=", [&] { a -= three; });
        refused("array *=", [&] { a *= three; });
        refused("array /=", [&] { a /= three; });
        refused("array +", [&] { Array x = two + three; });
        refused("array -", [&] { Array x = two - three; });
        refused("array *", [&] { Array x = two * three; });
        refused("array /", [&] { Array x = two / three; });
        refused("dot product, longer", [&] { DotProduct(two, three); });
        refused("dot product, shorter", [&] { DotProduct(three, two); });
    }

    void matrices() {
        const Array two{1.0, 2.0};
        const Matrix wide(2, 3, 1.0), square(2, 2, 1.0);
        Matrix mixed(2, 3);
        mixed[0][0] = 1.0; mixed[0][1] = -2.0; mixed[0][2] = 3.5;
        mixed[1][0] = 0.25; mixed[1][1] = -4.0; mixed[1][2] = 6.0;
        const Matrix minus = -mixed;
        out.addCase("unary minus", json::object(), rows(minus));
        out.addCase("matrix after its unary minus", json::object(), rows(mixed));
        Matrix m = wide;
        refused("matrix +=", [&] { m += square; });
        refused("matrix -=", [&] { m -= square; });
        refused("matrix +", [&] { Matrix x = wide + square; });
        refused("matrix -", [&] { Matrix x = wide - square; });
        refused("matrix * matrix", [&] { Matrix x = wide * square; });
        refused("matrix * array", [&] { Array x = wide * two; });
        refused("array * matrix", [&] { Array x = Array(3, 1.0) * wide; });
        refused("inverse, not square", [&] { inverse(wide); });
        refused("inverse, singular", [&] { inverse(square); });
        refused("determinant, not square", [&] { determinant(wide); });
        refused("Schur, null matrix", [&] { SymmetricSchurDecomposition{Matrix()}; });
        refused("Schur, not square", [&] { SymmetricSchurDecomposition{wide}; });
        refused("pseudo root, not square", [&] { pseudoSqrt(wide, SalvagingAlgorithm::Spectral); });
        refused("reduced root, not square", [&] { rankReducedSqrt(wide, 2, 1.0, SalvagingAlgorithm::Spectral); });
        refused("reduced root, not square and nothing retained",
                [&] { rankReducedSqrt(wide, 2, 0.0, SalvagingAlgorithm::Spectral); });
        const Matrix negative{{1.0, 2.0}, {2.0, 1.0}};
        refused("pseudo root, negative", [&] { pseudoSqrt(negative, SalvagingAlgorithm::None); });
        refused("principal root, negative", [&] { pseudoSqrt(negative, SalvagingAlgorithm::Principal); });
        refused("reduced root, negative", [&] { rankReducedSqrt(negative, 2, 1.0, SalvagingAlgorithm::None); });
        refused("Cholesky, not square", [&] { CholeskyDecomposition(wide); });
        const std::vector<Real> volatilities{0.1, 0.2};
        refused("covariance, diagonal", [&] {
            getCovariance(volatilities.begin(), volatilities.end(), Matrix{{1.0, 0.5}, {0.5, 1.0123456789}});
        });
        refused("covariance, not square", [&] { CovarianceDecomposition{wide}; });
        refused("basis", [&] { BasisIncompleteOrdered(3).addVector(two); });
    }

    void solvers() {
        const auto twice = [](const Array& x) { return 2.0 * x; };
        const auto turn = [](const Array& x) { return Array{x[1], -x[0]}; };
        const Array b{1.0, 2.0};
        refused("BiCGStab, iterations", [&] { BiCGstab(twice, 0, 1.0e-8).solve(b); });
        refused("BiCGStab, convergence", [&] { BiCGstab(turn, 10, 1.0e-8).solve(b); });
        const auto nothing = [](const Array& x) { return Array(x.size(), Null<Real>() * 1.0e300 * 0.0); };
        refused("BiCGStab, not a number", [&] { BiCGstab(nothing, 10, 1.0e-8).solve(b); });
        refused("GMRES, iterations", [&] { GMRES(twice, 0, 1.0e-8); });
        refused("GMRES, convergence", [&] { GMRES(turn, 1, 1.0e-8).solve(b); });
        refused("GMRES, restart", [&] { GMRES(turn, 1, 1.0e-8).solveWithRestart(2, b); });
        SparseMatrix wide(2, 3);
        wide(0, 0) = 1.0;
        refused("incomplete LU", [&] { SparseILUPreconditioner{wide}; });
        refused("sparse product", [&] { prod(wide, b); });
    }

    void correlations() {
        const Matrix one{{1.0, 0.72, 0.63}, {0.72, 1.0, 0.56}, {0.63, 0.56, 1.0}};
        try {
            out.addCase("one factor", json::object(), factorReduction(one, 50));
        } catch (const std::exception& e) {
            out.addCase("one factor", json::object(), e.what());
        }
        refused("one factor, no convergence", [&] { factorReduction(one, 1); });
        refused("one factor, not square", [&] { factorReduction(Matrix(2, 3, 1.0)); });

        const Array angles{0.3, 0.7, 1.1};
        out.addCase("angles", json::object(), rows(triangularAnglesParametrization(angles, 3, 3)));
        out.addCase("angles, rank two", json::object(),
                    rows(triangularAnglesParametrization(angles, 4, 2)));
        out.addCase("market model angles", json::object(), rows(lmmTriangularAnglesParametrization(angles, 4, 4)));
        out.addCase("unconstrained", json::object(),
                    rows(triangularAnglesParametrizationUnconstrained(angles, 3, 3)));
        out.addCase("market model, unconstrained", json::object(),
                    rows(lmmTriangularAnglesParametrizationUnconstrained(angles, 4, 4)));
        out.addCase("rank three", json::object(),
                    rows(triangularAnglesParametrizationRankThree(0.4, 1.2, -0.3, 4)));
        out.addCase("rank three from an array", json::object(),
                    rows(triangularAnglesParametrizationRankThreeVectorial(angles, 4)));
        refused("angles, other number", [&] { triangularAnglesParametrization(angles, 4, 3); });
        refused("rank three, other number", [] { triangularAnglesParametrizationRankThreeVectorial({0.1, 0.2}, 4); });
    }
}

int main() {
    arrays();
    matrices();
    solvers();
    correlations();
    out.write();
    return 0;
}
