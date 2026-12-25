// migration-harness/cpp/probes/experimental/clv_models_probe.cpp
// Collocation points and mappings of the collocating local volatility models.

#include <ql/version.hpp>
#include <ql/experimental/models/normalclvmodel.hpp>
#include <ql/experimental/models/squarerootclvmodel.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/ornsteinuhlenbeckprocess.hpp>
#include <ql/processes/squarerootprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("experimental/clv_models", QL_VERSION, "clv_models_probe");

    template <class Model>
    void results(const std::string& name, const Model& model, const std::vector<Date>& dates, Real x) {
        for (Size i = 0; i < dates.size(); ++i) {
            const std::string at = name + ", " + std::to_string(i);
            const Array px = model.collocationPointsX(dates[i]), py = model.collocationPointsY(dates[i]);
            out.addCase(at + ", x", json::object(), std::vector<Real>(px.begin(), px.end()));
            out.addCase(at + ", y", json::object(), std::vector<Real>(py.begin(), py.end()));
        }
        const auto g = model.g();
        json values = json::array();
        for (const Time t : {1.0, 1.4, 2.0})
            for (const Real shift : {-0.3, 0.0, 0.4})
                values.push_back(g(t, x + shift));
        out.addCase(name + ", g", json::object(), values);
    }

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }
}

int main() {
    const Date today(16, September, 2015);
    const DayCounter dc = Actual365Fixed();
    const auto spot = ext::make_shared<SimpleQuote>(100.0);
    const auto bs = ext::make_shared<GeneralizedBlackScholesProcess>(
        Handle<Quote>(spot), Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.02, dc)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.05, dc)),
        Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.25, dc)));
    const auto ou = ext::make_shared<OrnsteinUhlenbeckProcess>(0.5, 0.4, 0.1, 0.2);
    const std::vector<Date> dates{today + 365, today + 730};

    results("normal", NormalCLVModel(bs, ou, dates, 5), dates, 0.15);
    results("normal, pMax", NormalCLVModel(bs, ou, dates, 5, 0.98), dates, 0.15);
    results("normal, pMin", NormalCLVModel(bs, ou, dates, 4, Null<Real>(), 0.03), dates, 0.15);
    results("normal, both", NormalCLVModel(bs, ou, dates, 4, 0.99, 0.03), dates, 0.15);
    refused("normal, dates", [&] { NormalCLVModel(bs, ou, {today + 365, today + 365}, 5); });

    const auto root = ext::make_shared<SquareRootProcess>(0.09, 1.2, 0.3, 0.1);
    const SquareRootCLVModel model(bs, root, {today + 730, today + 365}, 5, 0.99, 0.01);
    results("root", model, dates, 3.0);
    results("root, no limits", SquareRootCLVModel(bs, root, dates, 5), dates, 3.0);
    refused("root, small t", [&] { model.g()(0.5, 3.0); });
    spot->setValue(120.0);
    results("root, new spot", model, dates, 3.0);
    out.write();
    return 0;
}
