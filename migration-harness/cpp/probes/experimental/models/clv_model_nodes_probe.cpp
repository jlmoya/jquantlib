// migration-harness/cpp/probes/experimental/models/clv_model_nodes_probe.cpp
// Collocation points and mapping of NormalCLVModel and SquareRootCLVModel, with and without limits of the quantiles, and
// what the two refuse, and the distribution of the asset price. A time after the last date is left out for the square-root model, which reads behind the end of
// its map there before it checks.

#include "../../common.hpp"
#include <ql/experimental/models/normalclvmodel.hpp>
#include <ql/experimental/models/squarerootclvmodel.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/ornsteinuhlenbeckprocess.hpp>
#include <ql/processes/squarerootprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    json list(const Array& a) { return std::vector<Real>(a.begin(), a.end()); }

    json result(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    template <class M>
    json points(const M& m, const std::vector<Date>& dates, const std::vector<Time>& times,
                const std::vector<Real>& xs) {
        json x = json::array(), y = json::array(), g = json::array();
        for (const Date& d : dates) {
            x.push_back(list(m.collocationPointsX(d)));
            y.push_back(list(m.collocationPointsY(d)));
        }
        const auto f = m.g();
        for (Time t : times)
            for (Real v : xs)
                g.push_back(f(t, v));
        return {{"x", x}, {"y", y}, {"g", g}};
    }

}

int main() {
    jqml_harness::ReferenceWriter out("experimental/models/clv_model_nodes", QL_VERSION, "clv_model_nodes_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const auto bs = ext::make_shared<GeneralizedBlackScholesProcess>(
        Handle<Quote>(ext::make_shared<SimpleQuote>(100.0)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.04, dc)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.10, dc)),
        Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.25, dc)));
    const auto ou = ext::make_shared<OrnsteinUhlenbeckProcess>(2.3, 0.35, 100.0, 100.0);
    const auto cir = ext::make_shared<SquareRootProcess>(0.09, 1.2, 0.3, 0.1);
    const std::vector<Date> dates{today + 6 * Months, today + 1 * Years, today + 2 * Years};
    const std::vector<Time> times{0.75, 1.5};
    const Real none = Null<Real>();
    struct Limits {
        std::string name;
        Real pMax, pMin;
    };
    for (const Limits& l : std::vector<Limits>{
             {"no limits", none, none}, {"upper", 0.99, none}, {"lower", none, 0.02}, {"both", 0.99, 0.02}}) {
        out.addCase("normal, " + l.name, json::object(),
                    points(NormalCLVModel(bs, ou, dates, 5, l.pMax, l.pMin), dates, times, {99.9, 100.0, 100.2}));
        out.addCase("square root, " + l.name, json::object(),
                    points(SquareRootCLVModel(bs, cir, dates, 5, l.pMax, l.pMin), dates, times, {4.0, 8.0, 15.0}));
    }
    json cdf = json::array(), inverse = json::array();
    const SquareRootCLVModel model(bs, cir, dates, 5);
    for (const Date& d : dates) {
        for (Real k = 10.0; k < 300.0; k += 20.0)
            cdf.push_back(model.cdf(d, k));
        for (const Real q : {1e-10, 0.01, 0.3, 0.5, 0.9, 0.9999})
            inverse.push_back(model.invCDF(d, q));
    }
    out.addCase("distribution", json::object(), {{"cdf", cdf}, {"inverse", inverse}});
    out.addCase("errors", json::object(),
                {{"dates in the wrong order", result([&]() -> json {
                      NormalCLVModel(bs, ou, {dates[1], dates[0]}, 5);
                      return "no error";
                  })},
                 {"time before the first date",
                  result([&]() -> json { return SquareRootCLVModel(bs, cir, dates, 5).g()(0.25, 1.0); })}});
    out.write();
    return 0;
}
