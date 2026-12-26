// Use a step with only its end outside one curve, so the order of evaluation
// of the two discounts in YieldTermStructure::forwardRate cannot affect the error.

#include <ql/processes/hestonprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include "common.hpp"

using namespace QuantLib;
using jqml_harness::ReferenceWriter;
using json = nlohmann::json;

int main() {
    ReferenceWriter out("processes/heston_curve_range", QL_VERSION, "heston_curve_range_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<Quote> s0(ext::make_shared<SimpleQuote>(100.0));
    const auto curve = [&](int years) {
        return Handle<YieldTermStructure>(ext::make_shared<ZeroCurve>(
            std::vector<Date>{today, today + 365, today + years * 365},
            std::vector<Rate>{0.02, 0.04, 0.05}, Actual365Fixed()));
    };
    const auto shortCurve = curve(3), longCurve = curve(5);
    const std::vector<Real> draws = {0.3, -0.8, 0.4};
    const std::vector<std::pair<std::string, HestonProcess::Discretization>> schemes = {
        {"PartialTruncation", HestonProcess::PartialTruncation},
        {"FullTruncation", HestonProcess::FullTruncation},
        {"Reflection", HestonProcess::Reflection},
        {"NonCentralChiSquareVariance", HestonProcess::NonCentralChiSquareVariance},
        {"QuadraticExponential", HestonProcess::QuadraticExponential},
        {"QuadraticExponentialMartingale", HestonProcess::QuadraticExponentialMartingale},
        {"BroadieKayaExactSchemeLobatto", HestonProcess::BroadieKayaExactSchemeLobatto},
        {"BroadieKayaExactSchemeLaguerre", HestonProcess::BroadieKayaExactSchemeLaguerre},
        {"BroadieKayaExactSchemeTrapezoidal", HestonProcess::BroadieKayaExactSchemeTrapezoidal}};

    for (const auto& [name, scheme] : schemes) {
        for (const bool shortRiskFree : {true, false}) {
            const HestonProcess process(shortRiskFree ? shortCurve : longCurve,
                                        shortRiskFree ? longCurve : shortCurve,
                                        s0, 0.04, 1.2, 0.05, 0.3, -0.6, scheme);
            const auto key = name + (shortRiskFree ? " risk-free" : " dividend");
            const Time t0 = 3.0, dt = 1.0;
            const json inputs = {{"t0", t0}, {"dt", dt}};
            try {
                process.evolve(t0, Array{95.0, 0.04}, dt, Array(draws.begin(), draws.begin() + process.factors()));
                out.addCase(key, inputs, "no error");
            } catch (const std::exception& e) {
                out.addCase(key, inputs, e.what());
            }
        }
    }
    out.write();
}
