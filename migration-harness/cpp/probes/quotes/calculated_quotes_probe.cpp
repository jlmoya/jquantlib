// migration-harness/cpp/probes/quotes/calculated_quotes_probe.cpp
// Quotes that calculate: the search for a standard deviation with its limit of iterations and with the last result as
// the next guess, the convexity adjustment of a future when the evaluation date changes, how often quotes on quotes
// calculate when the result is not a number, and quotes on lazy quotes: what they give and what they are told.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/quotes/compositequote.hpp>
#include <ql/quotes/derivedquote.hpp>
#include <ql/quotes/eurodollarfuturesquote.hpp>
#include <ql/quotes/forwardswapquote.hpp>
#include <ql/quotes/futuresconvadjustmentquote.hpp>
#include <ql/quotes/impliedstddevquote.hpp>
#include <ql/quotes/multicompositequote.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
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

    // a quote on a lazy quote, with an observer of each of them
    typedef std::vector<std::pair<std::string, std::function<void()>>> Changes;
    const auto twice = [](Real x) { return 2.0 * x; };
    const auto follow = [&](const std::string& name, const ext::shared_ptr<Quote>& quote, const Changes& changes) {
        const DerivedQuote<decltype(twice)> derived(Handle<Quote>(quote), twice);
        const auto lazy = ext::dynamic_pointer_cast<LazyObject>(quote);
        Counter direct, indirect;
        direct.registerWith(quote);
        indirect.registerWith(ext::make_shared<DerivedQuote<decltype(twice)>>(derived));
        json results = json::array();
        const auto record = [&](const std::string& what) {
            json r{{"what", what}, {"notifications", direct.count}, {"calculated", lazy->isCalculated()}};
            r["valid"] = quote->isValid();
            r["derived valid"] = derived.isValid();
            r["derived value"] = value(derived);
            r["value"] = value(*quote);
            results.push_back(r);
            direct.count = 0;
        };
        record("start");
        for (const auto& c : changes) {
            c.second();
            record(c.first);
        }
        for (const auto& c : changes)
            c.second();
        record("all changes");
        lazy->freeze();
        changes.front().second();
        record("frozen");
        lazy->unfreeze();
        record("unfrozen");
        std::string refusal = "none";
        try {
            lazy->recalculate();
        } catch (const std::exception& e) {
            refusal = e.what();
        }
        record("recalculated");
        results.back()["refusal"] = refusal;
        lazy->alwaysForwardNotifications();
        for (const auto& c : changes)
            c.second();
        record("all changes, each forwarded");
        out.addCase("quote on a quote/" + name, json::object(), results);
    };
    const auto add = [](const ext::shared_ptr<SimpleQuote>& q, Real x) { return [=] { q->setValue(q->value() + x); }; };
    {
        const auto forward = ext::make_shared<SimpleQuote>(0.05), premium = ext::make_shared<SimpleQuote>(0.0125);
        follow("implied",
               ext::make_shared<ImpliedStdDevQuote>(Option::Call, Handle<Quote>(forward), Handle<Quote>(premium), 0.045,
                                                    0.3, 1.0e-10),
               {{"forward", add(forward, 0.001)}, {"price", add(premium, 0.0005)}, {"same price", add(premium, 0.0)}});
    }
    {
        const auto future = ext::make_shared<SimpleQuote>(95.0), call = ext::make_shared<SimpleQuote>(0.6),
                   put = ext::make_shared<SimpleQuote>(0.7);
        follow("eurodollar",
               ext::make_shared<EurodollarFuturesImpliedStdDevQuote>(Handle<Quote>(future), Handle<Quote>(call),
                                                                     Handle<Quote>(put), 95.5, 0.15, 1.0e-10),
               {{"future", add(future, 0.1)}, {"call", add(call, 0.05)}, {"put", add(put, 0.05)}});
        follow("eurodollar without a call",
               ext::make_shared<EurodollarFuturesImpliedStdDevQuote>(
                   Handle<Quote>(ext::make_shared<SimpleQuote>(95.0)), Handle<Quote>(), Handle<Quote>(put), 95.5),
               {{"put", add(put, 0.05)}});
    }
    {
        Settings::instance().evaluationDate() = today;
        const auto rate = ext::make_shared<SimpleQuote>(0.03), spread = ext::make_shared<SimpleQuote>(0.001);
        const Handle<YieldTermStructure> curve(
            ext::make_shared<FlatForward>(0, TARGET(), Handle<Quote>(rate), Actual360()));
        follow("forward swap",
               ext::make_shared<ForwardSwapQuote>(ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, curve),
                                                  Handle<Quote>(spread), 2 * Years),
               {{"rate", add(rate, 0.001)}, {"spread", add(spread, 0.0005)}, {"next day", [] {
                     Settings::instance().evaluationDate() = Date(Settings::instance().evaluationDate()) + 1;
                 }}});
    }

    out.write();
    return 0;
}
