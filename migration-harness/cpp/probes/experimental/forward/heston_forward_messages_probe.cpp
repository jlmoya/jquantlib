// migration-harness/cpp/probes/experimental/forward/heston_forward_messages_probe.cpp
// The volatilities of the variance that the analytic engine for forward-starting options in the Heston model takes.

#include <ql/version.hpp>
#include <ql/experimental/forward/analytichestonforwardeuropeanengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("experimental/forward/heston_forward_messages", QL_VERSION, "heston_forward_messages_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    for (const Real sigma : {-0.3, 0.05, 0.1, 0.11, 0.3}) {
        const json inputs = {{"sigma", sigma}};
        const std::string name = "sigma " + std::to_string(sigma);
        try {
            const AnalyticHestonForwardEuropeanEngine engine(
                ext::make_shared<HestonProcess>(curve, curve, spot, 0.04, 1.0, 0.04, sigma, -0.5));
            out.addCase(name, inputs, "no error");
        } catch (const std::exception& e) {
            out.addCase(name, inputs, e.what());
        }
    }
    out.write();
    return 0;
}
