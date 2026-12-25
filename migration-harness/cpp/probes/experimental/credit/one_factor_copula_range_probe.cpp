// migration-harness/cpp/probes/experimental/credit/one_factor_copula_range_probe.cpp
// Integrals of the one-factor copulas with a maximum of their own. The lower end stays at -5 whatever the maximum is.

#include "../../common.hpp"
#include <ql/experimental/credit/onefactorgaussiancopula.hpp>
#include <ql/experimental/credit/onefactorstudentcopula.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/one_factor_copula_range", QL_VERSION,
                                      "experimental/credit/one_factor_copula_range_probe.cpp");
    const Handle<Quote> rho(ext::make_shared<SimpleQuote>(0.3));
    for (Real maximum : {3.0, 5.0, 8.0}) {
        const Size steps = 60;
        const std::vector<std::pair<std::string, ext::shared_ptr<OneFactorCopula> > > copulas = {
            {"gaussian", ext::make_shared<OneFactorGaussianCopula>(rho, maximum, steps)},
            {"student", ext::make_shared<OneFactorStudentCopula>(rho, 5, 4, maximum, steps)},
            {"gaussian_student", ext::make_shared<OneFactorGaussianStudentCopula>(rho, 5, maximum, steps)},
            {"student_gaussian", ext::make_shared<OneFactorStudentGaussianCopula>(rho, 4, maximum, steps)}};
        for (const auto& copula : copulas) {
            std::vector<Real> integrals;
            for (Real p : {0.001, 0.05, 0.4, 0.9}) integrals.push_back(copula.second->integral(p));
            out.addCase(copula.first + "_" + std::to_string(int(maximum)), {{"maximum", maximum}, {"steps", steps}},
                        integrals);
        }
    }
    out.write();
    return 0;
}
