// migration-harness/cpp/probes/termstructures/yield/fixed_rate_bond_helper_probe.cpp
// Dates, quotes and notifications of the helper for fixed-rate bonds, and a curve that is made of such helpers.

#include <ql/version.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/bondhelpers.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    struct Listener : public Observer {
        int told = 0;
        void update() override { ++told; }
    };

    json number(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return json(e.what());
        }
    }
}

int main() {
    ReferenceWriter out("termstructures/yield/fixed_rate_bond_helper", QL_VERSION, "fixed_rate_bond_helper_probe");
    const Date today(16, September, 2015);
    const Thirty360 thirty360(Thirty360::BondBasis);

    // the last coupon of every bond is on a Saturday or Sunday
    const auto schedule = [&](Integer years) {
        return Schedule(Date(19, March, 2016) - 1 * Years, Date(19, March, 2016) + years * Years, 6 * Months, TARGET(),
                        Unadjusted, Unadjusted, DateGeneration::Backward, false);
    };
    const auto helper = [&](const std::string& kind, const Handle<Quote>& price, Integer years,
                            Rate rate) -> ext::shared_ptr<RateHelper> {
        const std::vector<Rate> coupons{rate};
        if (kind == "defaults")
            return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360);
        if (kind == "unadjusted")
            return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360,
                                                         Unadjusted);
        if (kind == "redemption")
            return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360,
                                                         Following, 102.0);
        if (kind == "issued later")
            return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360,
                                                         Following, 100.0, Date(21, March, 2016));
        if (kind == "payment calendar")
            return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360,
                                                         Following, 100.0, Date(), NullCalendar());
        if (kind == "ex coupon")
            return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360,
                                                         Following, 100.0, Date(), TARGET(), 7 * Days, TARGET(),
                                                         Preceding, false);
        return ext::make_shared<FixedRateBondHelper>(price, 3, 100.0, schedule(years), coupons, thirty360, Following,
                                                     100.0, Date(), Calendar(), Period(), Calendar(), Unadjusted,
                                                     false, Bond::Price::Dirty);
    };

    for (const std::string& kind :
         {"defaults", "unadjusted", "redemption", "issued later", "payment calendar", "ex coupon", "dirty"}) {
        Settings::instance().evaluationDate() = today;
        const auto price = ext::make_shared<SimpleQuote>(101.0);
        const auto h = helper(kind, Handle<Quote>(price), 2, 0.04);
        const auto listener = ext::make_shared<Listener>();
        listener->registerWith(h);
        json result;
        result["earliestDate"] = h->earliestDate().serialNumber();
        result["latestDate"] = h->latestDate().serialNumber();
        result["maturityDate"] = h->maturityDate().serialNumber();
        result["latestRelevantDate"] = h->latestRelevantDate().serialNumber();
        result["pillarDate"] = h->pillarDate().serialNumber();
        result["without curve"] = number([&] { return json(h->impliedQuote()); });
        FlatForward curve(today, 0.03, Actual365Fixed());
        h->setTermStructure(&curve);
        result["impliedQuote"] = number([&] { return json(h->impliedQuote()); });
        result["quoteError"] = number([&] { return json(h->quoteError()); });
        listener->told = 0;
        price->setValue(100.5);
        result["told of the quote"] = listener->told;
        listener->told = 0;
        // between the ex-coupon date and the coupon
        Settings::instance().evaluationDate() = Date(14, March, 2016);
        result["told of the date"] = listener->told;
        FlatForward later(Date(14, March, 2016), 0.03, Actual365Fixed());
        h->setTermStructure(&later);
        result["impliedQuote later"] = number([&] { return json(h->impliedQuote()); });
        result["earliestDate later"] = h->earliestDate().serialNumber();
        out.addCase(kind, json::object(), result);
    }

    Settings::instance().evaluationDate() = today;
    std::vector<ext::shared_ptr<RateHelper>> helpers;
    const std::vector<Real> prices{100.4, 101.0, 101.2, 100.8};
    for (Integer i = 0; i < 4; ++i)
        helpers.push_back(helper("defaults", makeQuoteHandle(prices[i]), i + 1, 0.02 + 0.004 * i));
    const PiecewiseYieldCurve<Discount, LogLinear> curve(today, helpers, Actual365Fixed());
    json nodes = json::array(), discounts = json::array();
    for (const auto& node : curve.nodes()) {
        nodes.push_back(node.first.serialNumber());
        discounts.push_back(node.second);
    }
    out.addCase("curve", json::object(), json{{"dates", nodes}, {"discounts", discounts}});
    out.write();
    return 0;
}
