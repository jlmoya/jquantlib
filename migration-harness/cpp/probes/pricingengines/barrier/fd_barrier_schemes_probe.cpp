// migration-harness/cpp/probes/pricingengines/barrier/fd_barrier_schemes_probe.cpp
// Barrier options with a rebate on small grids and every finite difference scheme.
// The case "down out" with 100 x 31 x 11 points is the one of testMethodOfLinesAndCN in test-suite/fdheston.cpp.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/barrieroption.hpp>
#include <ql/methods/finitedifferences/solvers/fdmbackwardsolver.hpp>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/pricingengines/barrier/fdblackscholesbarrierengine.hpp>
#include <ql/pricingengines/barrier/fdblackscholesrebateengine.hpp>
#include <ql/pricingengines/barrier/fdhestonbarrierengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/barrier/fd_barrier_schemes", QL_VERSION, "fd_barrier_schemes_probe");
    const Date today(21, February, 2018);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Date maturity = today + 3 * Months;

    const std::vector<std::pair<std::string, FdmSchemeDesc>> schemes = {
        {"Hundsdorfer", FdmSchemeDesc::Hundsdorfer()},
        {"MethodOfLines", FdmSchemeDesc::MethodOfLines()},
        {"CrankNicolson", FdmSchemeDesc::CrankNicolson()},
        {"Douglas", FdmSchemeDesc::Douglas()},
        {"CraigSneyd", FdmSchemeDesc::CraigSneyd()},
        {"ModifiedCraigSneyd", FdmSchemeDesc::ModifiedCraigSneyd()},
        {"ImplicitEuler", FdmSchemeDesc::ImplicitEuler()},
        {"TrBDF2", FdmSchemeDesc::TrBDF2()}};
    const std::vector<std::pair<std::string, Barrier::Type>> types = {{"DownOut", Barrier::DownOut},
                                                                      {"DownIn", Barrier::DownIn},
                                                                      {"UpOut", Barrier::UpOut},
                                                                      {"UpIn", Barrier::UpIn}};
    for (const Rate rate : {0.0, 0.04}) {
        const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.5 * rate, dc));
        const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, rate, dc));
        const auto heston = ext::make_shared<HestonModel>(
            ext::make_shared<HestonProcess>(r, q, spot, 0.09, 1.0, 0.09, 0.4, -0.75));
        const auto process = ext::make_shared<BlackScholesMertonProcess>(
            spot, q, r,
            Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.3, dc)));
        for (const auto& scheme : schemes) {
            for (const auto& type : types) {
                const bool down = type.second == Barrier::DownOut || type.second == Barrier::DownIn;
                BarrierOption option(type.second, down ? 85.0 : 115.0, 10.0,
                                     ext::make_shared<PlainVanillaPayoff>(Option::Put, 100.0),
                                     ext::make_shared<EuropeanExercise>(maturity));
                const auto value = [&](const ext::shared_ptr<PricingEngine>& engine) {
                    option.setPricingEngine(engine);
                    return json{option.NPV(), option.delta(), option.gamma(), option.theta()};
                };
                const json inputs = {{"rate", rate}, {"scheme", scheme.first}, {"type", type.first}};
                const std::string name = "/" + scheme.first + "/" + type.first + (rate == 0.0 ? "" : "/rates");
                out.addCase("heston" + name, inputs,
                            value(ext::make_shared<FdHestonBarrierEngine>(heston, 100, 31, 11, 0, scheme.second)));
                out.addCase("black" + name, inputs,
                            value(ext::make_shared<FdBlackScholesBarrierEngine>(process, 50, 41, 0, scheme.second)));
                out.addCase("rebate" + name, inputs,
                            value(ext::make_shared<FdBlackScholesRebateEngine>(process, 50, 41, 0, scheme.second)));
            }
        }
    }
    out.write();
    return 0;
}
