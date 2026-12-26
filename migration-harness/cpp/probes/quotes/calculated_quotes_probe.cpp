// migration-harness/cpp/probes/quotes/calculated_quotes_probe.cpp
// Quotes that calculate: the search for a standard deviation with its limit of iterations and with the last result as
// the next guess, the convexity adjustment of a future when the evaluation date changes, and how often quotes on
// quotes calculate when the result is not a number.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/quotes/compositequote.hpp>
#include <ql/quotes/derivedquote.hpp>
#include <ql/quotes/eurodollarfuturesquote.hpp>
#include <ql/quotes/futuresconvadjustmentquote.hpp>
#include <ql/quotes/impliedstddevquote.hpp>
#include <ql/quotes/multicompositequote.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class Counter : public Observer {
      public:
        void update() override { ++count; }
        int count = 0;
    };
}

int main() {
    ReferenceWriter out("quotes/calculated_quotes", QL_VERSION, "calculated_quotes_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto value = [](const Quote& quote) -> json {
        try {
            return quote.value();
        } catch (const std::exception& e) {
            return e.what();
        }
    };

    for (const Natural iterations : {100, 3, 1}) {
        const json inputs{{"iterations", iterations}};
        const auto forward = ext::make_shared<SimpleQuote>(0.05), price = ext::make_shared<SimpleQuote>(0.0125);
        const ImpliedStdDevQuote implied(Option::Call, Handle<Quote>(forward), Handle<Quote>(price), 0.045, 0.3,
                                         1.0e-10, iterations);
        json values = json::array();
        values.push_back(value(implied));
        forward->setValue(0.051); // from the last result
        values.push_back(value(implied));
        price->setValue(0.001); // less than the intrinsic value
        values.push_back(value(implied));
        price->setValue(0.0125); // from zero
        values.push_back(value(implied));
        out.addCase("implied/" + std::to_string(iterations), inputs, values);

        const auto future = ext::make_shared<SimpleQuote>(95.0), call = ext::make_shared<SimpleQuote>(0.6),
                   put = ext::make_shared<SimpleQuote>(0.7);
        const EurodollarFuturesImpliedStdDevQuote eurodollar(Handle<Quote>(future), Handle<Quote>(call),
                                                             Handle<Quote>(put), 95.5, 0.15, 1.0e-10, iterations);
        json rates = json::array();
        rates.push_back(value(eurodollar));
        future->setValue(95.8); // now the price of the put is used
        rates.push_back(value(eurodollar));
        put->setValue(-0.1);
        rates.push_back(value(eurodollar));
        out.addCase("eurodollar/" + std::to_string(iterations), inputs, rates);
    }

    const auto index = ext::make_shared<Euribor3M>();
    const Date imm(16, December, 2015);
    const auto price = ext::make_shared<SimpleQuote>(99.0), volatility = ext::make_shared<SimpleQuote>(0.015),
               reversion = ext::make_shared<SimpleQuote>(0.03);
    const auto adjustment = ext::make_shared<FuturesConvAdjustmentQuote>(
        index, imm, Handle<Quote>(price), Handle<Quote>(volatility), Handle<Quote>(reversion));
    Counter counter;
    counter.registerWith(adjustment);
    json steps = json::array();
    const auto step = [&](const std::string& what, const std::function<void()>& change) {
        change();
        steps.push_back(json{{"what", what}, {"value", value(*adjustment)}, {"notifications", counter.count}});
        counter.count = 0;
    };
    step("start", [] {});
    step("next day", [&] { Settings::instance().evaluationDate() = today + 1; });
    step("same day", [&] { Settings::instance().evaluationDate() = today + 1; });
    step("later", [&] { Settings::instance().evaluationDate() = today + 60; });
    step("volatility", [&] { volatility->setValue(0.02); });
    step("after the future", [&] { Settings::instance().evaluationDate() = imm + 1; });
    step("back", [&] { Settings::instance().evaluationDate() = today; });
    out.addCase("convexity adjustment", json::object(), steps);

    json calls = json::object();
    int count = 0;
    const auto calculate = [&](const std::string& name, const Quote& quote) {
        count = 0;
        for (int i = 0; i < 3; ++i)
            quote.value();
        calls[name] = count;
    };
    const Handle<Quote> one(ext::make_shared<SimpleQuote>(-1.0));
    const auto root = [&](Real x) { ++count; return std::sqrt(x); };
    const auto root2 = [&](Real x, Real) { ++count; return std::sqrt(x); };
    const auto root3 = [&](const Array& x) { ++count; return std::sqrt(x[0]); };
    calculate("derived", DerivedQuote<decltype(root)>(one, root));
    calculate("composite", CompositeQuote<decltype(root2)>(one, one, root2));
    calculate("multi", MultiCompositeQuote<decltype(root3)>({one, one}, root3));
    out.addCase("calls when the result is not a number", json::object(), calls);

    out.write();
    return 0;
}
