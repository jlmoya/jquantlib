// migration-harness/cpp/probes/processes/heston_pdf_probe.cpp
// Joint density of the logarithm of the spot and the variance. The integration bound comes from a fourth derivative
// by finite differences, so for many inputs the density moves a lot when an input changes by its last bit; those here
// move by less than 1e-9.

#include <ql/version.hpp>
#include <ql/processes/hestonprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("processes/heston_pdf", QL_VERSION, "heston_pdf_probe");
    const Date today(15, May, 2026);
    const auto curve = [&](Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    };
    const Handle<Quote> s0(ext::make_shared<SimpleQuote>(100.0));
    const auto r = curve(0.03), q = curve(0.01);

    struct Input { Real kappa, sigma, v0; Time t; };
    json cases = json::array();
    for (const Input& i : {Input{1.0, 0.2, 0.04, 10.0}, Input{1.0, 0.2, 0.2, 3.0}, Input{1.0, 0.5, 0.2, 10.0},
                           Input{1.0, 0.5, 0.5, 0.5}, Input{1.0, 1.0, 0.5, 3.0}, Input{2.0, 0.2, 0.04, 10.0},
                           Input{2.0, 0.5, 0.2, 3.0}, Input{2.0, 0.5, 0.5, 1.0}, Input{2.0, 1.0, 0.5, 10.0},
                           Input{4.0, 0.2, 0.04, 10.0}})
        for (const Real dx : {-0.1, 0.2}) {
            const HestonProcess process(r, q, s0, i.v0, i.kappa, i.v0, i.sigma, -0.5);
            const Real x = std::log(100.0) + dx, v = 0.9 * i.v0;
            cases.push_back({{"kappa", i.kappa}, {"sigma", i.sigma}, {"v0", i.v0}, {"t", i.t}, {"x", x}, {"v", v},
                             {"pdf", process.pdf(x, v, i.t)}, {"pdfWithEps", process.pdf(x, v, i.t, 1.0e-5)}});
        }
    out.addCase("pdf", {{"spot", 100.0}, {"r", 0.03}, {"q", 0.01}, {"rho", -0.5}}, cases);
    out.write();
    return 0;
}
