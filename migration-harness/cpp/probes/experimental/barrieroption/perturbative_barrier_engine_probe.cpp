// migration-harness/cpp/probes/experimental/barrieroption/perturbative_barrier_engine_probe.cpp
//
// PerturbativeBarrierOptionEngine of C++ v1.44.1: the market of testPerturbative* (test-suite/barrieroption.cpp:1281) and
// variations of it, all orders, with several numbers of points; and its messages.
//
// The evaluation date is fixed. Only times enter, so that the date itself does not matter.

#include <string>
#include <vector>
#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/exercise.hpp>
#include <ql/experimental/barrieroption/perturbativebarrieroptionengine.hpp>
#include <ql/instruments/barrieroption.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancecurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual360.hpp>

using namespace jqml_harness;

namespace {

namespace ql = QuantLib;
using QuantLib::Real;
using QuantLib::Size;

const ql::Date TODAY(15, ql::September, 2024);

struct Case {
    std::string name;
    Real strike, barrier, r, q;
    int days;
    int order;
    bool zeroGamma;
    Size npoint, npoint2;
};

ql::ext::shared_ptr<ql::GeneralizedBlackScholesProcess> process(const Case& c) {
    const ql::DayCounter dc = ql::Actual360();
    return ql::ext::make_shared<ql::BlackScholesMertonProcess>(
        ql::Handle<ql::Quote>(ql::ext::make_shared<ql::SimpleQuote>(100.0)),
        ql::Handle<ql::YieldTermStructure>(ql::ext::make_shared<ql::FlatForward>(TODAY, c.q, dc)),
        ql::Handle<ql::YieldTermStructure>(ql::ext::make_shared<ql::FlatForward>(TODAY, c.r, dc)),
        ql::Handle<ql::BlackVolTermStructure>(ql::ext::make_shared<ql::BlackVarianceCurve>(
            TODAY, std::vector<ql::Date>{TODAY + 90, TODAY + 180}, std::vector<Real>{0.105, 0.11}, dc)));
}

Real price(const Case& c, ql::Barrier::Type type = ql::Barrier::UpOut, Real rebate = 0.0,
           ql::Option::Type optionType = ql::Option::Put) {
    ql::BarrierOption option(type, c.barrier, rebate,
                             ql::ext::make_shared<ql::PlainVanillaPayoff>(optionType, c.strike),
                             ql::ext::make_shared<ql::EuropeanExercise>(TODAY + c.days));
    option.setPricingEngine(ql::ext::make_shared<ql::PerturbativeBarrierOptionEngine>(
        process(c), c.order, c.zeroGamma, c.npoint, c.npoint2));
    return option.NPV();
}

json inputs(const Case& c) {
    return {{"S", 100.0}, {"q", c.q}, {"r", c.r}, {"strike", c.strike}, {"barrier", c.barrier}, {"rebate", 0.0},
            {"vol_90", 0.105}, {"vol_180", 0.11}, {"order", c.order}, {"zeroGamma", c.zeroGamma},
            {"barrierType", "UpOut"}, {"optionType", "Put"}, {"daysToExercise", c.days}, {"today", "2024-09-15"},
            {"npoint", c.npoint}, {"npoint2", c.npoint2}};
}

template <class F>
std::string message(const F& f) {
    try {
        f();
    } catch (const std::exception& e) {
        return e.what();
    }
    return "no message";
}

} // namespace

int main() {
    ReferenceWriter out("experimental/perturbative_barrier_engine", QL_VERSION, "perturbative_barrier_engine_probe");
    ql::Settings::instance().evaluationDate() = TODAY;

    const std::vector<Case> cases = {
        {"up_out_put_strike101_barrier101_order0", 101.0, 101.0, 0.03, 0.02, 180, 0, false, 1000, 100},
        {"up_out_put_strike101_barrier101_order1", 101.0, 101.0, 0.03, 0.02, 180, 1, false, 1000, 100},
        {"order0_zero_gamma", 101.0, 101.0, 0.03, 0.02, 180, 0, true, 1000, 100},
        {"order0_strike_below", 95.0, 110.0, 0.05, 0.01, 180, 0, false, 1000, 100},
        {"order0_strike_above", 120.0, 105.0, 0.01, 0.06, 180, 0, false, 1000, 100},
        {"order1_zero_gamma", 101.0, 101.0, 0.03, 0.02, 180, 1, true, 1000, 100},
        {"order1_strike_below", 95.0, 110.0, 0.05, 0.01, 180, 1, false, 1000, 100},
        {"order1_strike_above", 120.0, 105.0, 0.01, 0.06, 180, 1, false, 1000, 100},
        {"order1_one_point", 101.0, 101.0, 0.03, 0.02, 180, 1, false, 1, 100},
        {"order1_37_points", 101.0, 101.0, 0.03, 0.02, 180, 1, false, 37, 1},
        {"order2_fast", 101.0, 101.0, 0.03, 0.02, 180, 2, false, 100, 10},
        {"order2_one_point", 101.0, 101.0, 0.03, 0.02, 180, 2, false, 1, 1},
        {"order2_zero_gamma", 101.0, 101.0, 0.03, 0.02, 180, 2, true, 11, 4},
        {"order2_strike_below", 95.0, 110.0, 0.05, 0.01, 180, 2, false, 11, 4},
        {"order2_strike_below_zero_gamma", 95.0, 110.0, 0.05, 0.01, 180, 2, true, 4, 11},
        {"order2_strike_above", 120.0, 105.0, 0.01, 0.06, 180, 2, false, 11, 4},
        {"order2_near_barrier", 105.0, 100.5, 0.03, 0.02, 180, 2, false, 11, 4},
        {"order2_short", 101.0, 101.0, 0.03, 0.02, 30, 2, false, 11, 4},
        {"order2_full", 101.0, 101.0, 0.03, 0.02, 180, 2, false, 1000, 100},
    };
    for (const Case& c : cases)
        out.addCase(c.name, inputs(c), price(c));

    const auto with = [&](int order, Size npoint, Size npoint2) {
        return Case{"", 101.0, 101.0, 0.03, 0.02, 180, order, false, npoint, npoint2};
    };
    out.addCase("messages", json::object(), {
        {"down_out", message([&] { price(with(1, 0, 1), ql::Barrier::DownOut, 1.0); })},
        {"rebate", message([&] { price(with(1, 0, 1), ql::Barrier::UpOut, 1.0, ql::Option::Call); })},
        {"call", message([&] { price(with(3, 0, 1), ql::Barrier::UpOut, 0.0, ql::Option::Call); })},
        {"order_3", message([&] { price(with(3, 0, 1)); })},
        {"no_points", message([&] { price(with(0, 0, 1)); })},
        {"no_points2", message([&] { price(with(0, 1, 0)); })},
    });

    out.write();
    return 0;
}
