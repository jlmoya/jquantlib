// QuantLib v1.44.1: a rejected moving yield curve releases its evaluation-date subscription.
#include "../common.hpp"
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    struct MovingCurve : YieldTermStructure {
        MovingCurve(const Calendar& cal, const std::vector<Date>& dates)
        : YieldTermStructure(0, cal, Actual365Fixed(), {}, dates) {}
        Date maxDate() const override { return Date::maxDate(); }
        DiscountFactor discountImpl(Time) const override { return 1.0; }
    };
}

int main() {
    ReferenceWriter out("termstructures/moving_yield_registration", QL_VERSION, "moving_yield_registration_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const ext::shared_ptr<Observable> date = Settings::instance().evaluationDate();
    const Handle<Quote> rate(ext::make_shared<SimpleQuote>(0.03));
    const Actual365Fixed dc;
    const auto refused = [&](const std::string& name, auto construct) {
        // Each registered Observer holds one shared pointer to its observable.
        const auto before = date.use_count();
        try {
            construct();
            throw std::logic_error("curve unexpectedly accepted");
        } catch (const Error& e) {
            out.addCase(name, json::object(), {{"error", e.what()}, {"subscriptions", date.use_count() - before}});
        }
    };
    refused("rate", [&] { FlatForward(0, Calendar(), 0.03, dc); });
    refused("quote", [&] { FlatForward(0, Calendar(), rate, dc); });
    refused("empty jumps", [&] { MovingCurve(Calendar(), {}); });
    refused("mismatched jumps", [&] { MovingCurve(NullCalendar(), {today + 90}); });
    const auto before = date.use_count();
    FlatForward curve(2, NullCalendar(), rate, dc);
    Settings::instance().evaluationDate() = today + 1;
    out.addCase("accepted", json::object(), {{"subscriptions", date.use_count() - before},
                                            {"reference", curve.referenceDate().serialNumber()}});
    out.write();
}
