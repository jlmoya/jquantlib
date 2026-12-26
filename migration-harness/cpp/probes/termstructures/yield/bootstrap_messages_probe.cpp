// migration-harness/cpp/probes/termstructures/yield/bootstrap_messages_probe.cpp
// What the local and the global bootstrap refuse.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/math/interpolations/convexmonotoneinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/globalbootstrap.hpp>
#include <ql/termstructures/localbootstrap.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    ext::shared_ptr<RateHelper> deposit(Real rate, const Period& tenor) {
        const auto quote = rate == 0.0 ? ext::make_shared<SimpleQuote>() : ext::make_shared<SimpleQuote>(rate);
        return ext::make_shared<DepositRateHelper>(Handle<Quote>(quote), tenor, 2, TARGET(), ModifiedFollowing, true,
                                                   Actual360());
    }

}

int main() {
    ReferenceWriter out("termstructures/yield/bootstrap_messages", QL_VERSION, "bootstrap_messages_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    typedef std::vector<ext::shared_ptr<RateHelper>> Helpers;

    typedef PiecewiseYieldCurve<ForwardRate, ConvexMonotone, LocalBootstrap> Local;
    const auto local = [&](const Helpers& h, Size localisation) {
        return error([&] {
            Local(today, h, Actual365Fixed(), ConvexMonotone(), Local::bootstrap_type(localisation)).discount(0.3);
        });
    };
    const auto m = [](Real rate, Integer n) { return deposit(rate, n * Months); };
    out.addCase("local", json::object(),
                {{"one instrument", local({m(0.01, 3)}, 2)},
                 {"as many as the localisation", local({m(0.01, 3), m(0.02, 6), m(0.02, 9)}, 3)},
                 {"same pillar", local({m(0.01, 3), m(0.02, 6), m(0.03, 3)}, 2)},
                 {"no quote", local({m(0.01, 3), m(0.02, 9), m(0.0, 6)}, 2)}});

    typedef PiecewiseYieldCurve<Discount, LogLinear, GlobalBootstrap> Global;
    const auto global = [&](const Helpers& h, const Helpers& additional, const std::vector<Real>& weights) {
        return error([&] {
            Global(today, h, Actual365Fixed(), LogLinear(),
                   Global::bootstrap_type(additional, {}, std::function<Array()>(), 1e-10, nullptr, nullptr, nullptr, weights))
                .discount(0.3);
        });
    };
    out.addCase("global", json::object(),
                {{"weights", global({m(0.01, 3), m(0.02, 6)}, {}, {1.0})},
                 {"no instrument", global({}, {}, {})},
                 {"no quote", global({m(0.01, 3), m(0.0, 6)}, {}, {})},
                 {"no additional quote", global({m(0.01, 3), m(0.02, 6)}, {m(0.0, 9)}, {})}});

    out.write();
    return 0;
}
