// migration-harness/cpp/probes/termstructures/yield/futures_rate_helper_probe.cpp
// FuturesRateHelper: the dates, the implied quote and the convexity adjustment for every type of futures, with an end
// date, with none, and with one before the start, what it refuses, and what it hears of its quotes.

#include "../../common.hpp"
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <cmath>
#include <functional>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

const Date today(16, September, 2015);

class Flag : public Observer {
  public:
    bool up = false;
    void update() override { up = true; }
};

json describe(const std::function<ext::shared_ptr<FuturesRateHelper>()>& make) {
    try {
        const auto helper = make();
        json result = {{"earliest", helper->earliestDate().serialNumber()},
                       {"maturity", helper->maturityDate().serialNumber()},
                       {"pillar", helper->pillarDate().serialNumber()},
                       {"latest", helper->latestDate().serialNumber()},
                       {"latest relevant", helper->latestRelevantDate().serialNumber()},
                       {"convexity", helper->convexityAdjustment()},
                       {"quote", helper->quote()->value()}};
        FlatForward curve(today, 0.03, Actual365Fixed());
        curve.enableExtrapolation();
        helper->setTermStructure(&curve);
        try {
            const Real implied = helper->impliedQuote();
            result["implied"] = std::isnan(implied) ? json("NaN") : json(implied);
        } catch (const std::exception& e) {
            result["implied"] = e.what();
        }
        return result;
    } catch (const std::exception& e) {
        return e.what();
    }
}

}

int main() {
    ReferenceWriter out("termstructures/yield/futures_rate_helper", QL_VERSION, "futures_rate_helper_probe");
    Settings::instance().evaluationDate() = today;
    const auto price = ext::make_shared<SimpleQuote>(97.5);
    const auto convexity = ext::make_shared<SimpleQuote>(0.0004);
    const Handle<Quote> p(price), c(convexity);
    const Actual360 dc;
    const auto index = ext::make_shared<Euribor3M>();
    const TARGET calendar;
    const std::vector<std::pair<std::string, Futures::Type>> types = {
        {"imm", Futures::IMM}, {"asx", Futures::ASX}, {"custom", Futures::Custom}};
    // the third Wednesday, the second Friday, and neither of them
    const std::vector<std::pair<std::string, Date>> starts = {{"wednesday", Date(16, December, 2015)},
                                                              {"friday", Date(11, December, 2015)},
                                                              {"monday", Date(7, December, 2015)}};
    for (const auto& futures : types) {
        const Futures::Type type = futures.second;
        for (const auto& from : starts) {
            const Date start = from.second;
            const std::string name = futures.first + ", " + from.first + ", ";
            for (const auto& to : std::vector<std::pair<std::string, Date>>{
                     {"three months", start + 3 * Months}, {"no end", Date()}, {"start", start}, {"past", start - 7}}) {
                const Date end = to.second;
                if (type == Futures::Custom && end == Date())
                    continue; // every date of the helper is then empty
                out.addCase(name + "to " + to.first, json::object(), {
                    {"numbers", describe([&] {
                         return ext::make_shared<FuturesRateHelper>(97.5, start, end, dc, 0.0004, type);
                     })},
                    {"quotes", describe([&] {
                         return ext::make_shared<FuturesRateHelper>(p, start, end, dc, c, type);
                     })}});
            }
            out.addCase(name + "months", json::object(), {
                {"numbers", describe([&] {
                     return ext::make_shared<FuturesRateHelper>(97.5, start, 3, calendar, ModifiedFollowing, true, dc,
                                                                0.0004, type);
                 })},
                {"quotes", describe([&] {
                     return ext::make_shared<FuturesRateHelper>(p, start, 3, calendar, ModifiedFollowing, true, dc, c,
                                                                type);
                 })}});
            out.addCase(name + "index", json::object(), {
                {"numbers", describe([&] {
                     return ext::make_shared<FuturesRateHelper>(97.5, start, index, 0.0004, type);
                 })},
                {"quotes", describe([&] {
                     return ext::make_shared<FuturesRateHelper>(p, start, index, c, type);
                 })}});
        }
    }

    // default arguments
    const Date start(16, December, 2015), end(18, March, 2016), monday(7, December, 2015);
    json defaults;
    defaults["months"] = describe([&] {
        return ext::make_shared<FuturesRateHelper>(p, start, 3, calendar, ModifiedFollowing, true, dc);
    });
    defaults["end"] = describe([&] { return ext::make_shared<FuturesRateHelper>(p, start, end, dc); });
    defaults["end, convexity"] = describe([&] { return ext::make_shared<FuturesRateHelper>(p, start, end, dc, c); });
    defaults["index"] = describe([&] { return ext::make_shared<FuturesRateHelper>(p, start, index); });
    defaults["months, monday"] = describe([&] {
        return ext::make_shared<FuturesRateHelper>(p, monday, 3, calendar, ModifiedFollowing, true, dc);
    });
    defaults["end, monday"] = describe([&] { return ext::make_shared<FuturesRateHelper>(p, monday, end, dc); });
    defaults["index, monday"] = describe([&] { return ext::make_shared<FuturesRateHelper>(p, monday, index); });
    defaults["no date"] = describe([&] { return ext::make_shared<FuturesRateHelper>(p, Date(), index); });
    out.addCase("defaults", json::object(), defaults);

    const auto helper = ext::make_shared<FuturesRateHelper>(p, start, end, dc, c, Futures::Custom);
    Flag flag;
    flag.registerWith(helper);
    json heard;
    try {
        helper->impliedQuote();
    } catch (const std::exception& e) {
        heard["no curve"] = e.what();
    }
    convexity->setValue(0.0005);
    heard["convexity"] = flag.up;
    heard["new convexity"] = helper->convexityAdjustment();
    flag.up = false;
    price->setValue(97.6);
    heard["price"] = flag.up;
    out.addCase("notifications", json::object(), heard);
    out.write();
    return 0;
}
