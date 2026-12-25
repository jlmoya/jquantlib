// migration-harness/cpp/probes/methods/finitedifferences/utilities/local_vol_rnd_calculator_probe.cpp
// Densities of a local volatility process before and after its quotes change.

#include <ql/version.hpp>
#include <ql/methods/finitedifferences/meshers/fdm1dmesher.hpp>
#include <ql/methods/finitedifferences/utilities/localvolrndcalculator.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/localconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/timegrid.hpp>
#include "../../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("methods/finitedifferences/utilities/local_vol_rnd_calculator", QL_VERSION,
                        "local_vol_rnd_calculator_probe");

    json steps(const LocalVolRNDCalculator& calculator) { return calculator.rescaleTimeSteps(); }

    void results(const std::string& name, const LocalVolRNDCalculator& calculator) {
        const std::vector<Real>& x = calculator.mesher(1.0)->locations();
        out.addCase(name + ", mesh", json::object(), json{x.front(), x[x.size() / 3], x.back()});
        out.addCase(name + ", steps", json::object(), steps(calculator));
        json pdf = json::array(), cdf = json::array(), inverse = json::array();
        for (const Time t : {0.001, 0.005, 0.5, 1.0}) {
            for (const Real k : {90.0, 100.0, 115.0}) {
                pdf.push_back(calculator.pdf(std::log(k), t));
                if (t >= 0.5)
                    cdf.push_back(calculator.cdf(std::log(k), t));
            }
        }
        for (const Real p : {0.01, 0.4, 0.9})
            inverse.push_back(calculator.invcdf(p, 0.5));
        out.addCase(name + ", pdf", json::object(), pdf);
        out.addCase(name + ", cdf", json::object(), cdf);
        out.addCase(name + ", inverse", json::object(), inverse);
    }
}

int main() {
    const Date today(16, September, 2015);
    const DayCounter dc = Actual365Fixed();
    const auto spot = ext::make_shared<SimpleQuote>(100.0), vol = ext::make_shared<SimpleQuote>(0.25);
    const auto rate = ext::make_shared<SimpleQuote>(0.02);
    const auto r = ext::make_shared<FlatForward>(today, Handle<Quote>(rate), dc);
    const auto q = ext::make_shared<FlatForward>(today, 0.01, dc);
    const LocalVolRNDCalculator calculator(spot, r, q,
                                           ext::make_shared<LocalConstantVol>(today, Handle<Quote>(vol), dc),
                                           ext::make_shared<TimeGrid>(1.0, 21), 61);
    results("start", calculator);
    spot->setValue(110.0);
    results("spot", calculator);
    vol->setValue(0.3);
    results("volatility", calculator);
    rate->setValue(0.05);
    results("rate", calculator);
    out.write();
    return 0;
}
