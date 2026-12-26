// migration-harness/cpp/probes/termstructures/yield/flat_forward_notifications_probe.cpp
// How often a flat curve, which is a lazy object, tells its observers of a change, whether it is calculated afterwards
// and what it gives, also to an observer that asks while it is told.

#include <ql/version.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <map>
#include <string>
#include <vector>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Date today(16, September, 2015), maturity(18, September, 2017);

    struct Listener : public Observer {
        const FlatForward* asked = nullptr;
        int told = 0;
        json seen = json::array();
        void update() override {
            ++told;
            if (asked != nullptr)
                seen.push_back(asked->discount(maturity));
        }
    };

    struct Market {
        ext::shared_ptr<SimpleQuote> rate = ext::make_shared<SimpleQuote>(0.03);
        RelinkableHandle<Quote> handle;

        ext::shared_ptr<FlatForward> curve(const std::string& kind) {
            if (kind != "empty handle")
                handle.linkTo(rate);
            if (kind == "moving")
                return ext::make_shared<FlatForward>(2, TARGET(), handle, Actual365Fixed(), Compounded, Semiannual);
            if (kind == "moving, no quote")
                return ext::make_shared<FlatForward>(2, TARGET(), 0.03, Actual365Fixed());
            if (kind == "no quote")
                return ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed());
            return ext::make_shared<FlatForward>(today, handle, Actual365Fixed());
        }

        json step(FlatForward& curve, Listener& listener, const std::string& what) {
            json result;
            listener.told = 0;
            listener.seen = json::array();
            try {
                if (what == "ask")
                    result["value"] = curve.discount(maturity);
                else if (what == "quote")
                    rate->setValue(rate->value() * 1.1);
                else if (what == "no value")
                    rate->reset();
                else if (what == "value again")
                    rate->setValue(0.05);
                else if (what == "link")
                    handle.linkTo(rate);
                else if (what == "next day")
                    Settings::instance().evaluationDate() = Date(Settings::instance().evaluationDate()) + 1;
                else if (what == "update")
                    curve.update();
                else if (what == "freeze")
                    curve.freeze();
                else if (what == "unfreeze")
                    curve.unfreeze();
                else if (what == "recalculate")
                    curve.recalculate();
                else if (what == "always forward")
                    curve.alwaysForwardNotifications();
                else if (what == "forward first only")
                    curve.forwardFirstNotificationOnly();
                else
                    QL_FAIL("unknown step " << what);
            } catch (Error& e) {
                result["error"] = e.what();
            }
            result["told"] = listener.told;
            result["seen"] = listener.seen;
            result["calculated"] = curve.isCalculated();
            return result;
        }
    };

}

int main() {
    ReferenceWriter out("termstructures/yield/flat_forward_notifications", QL_VERSION,
                        "flat_forward_notifications_probe");
    const std::vector<std::string> changes = {"quote", "ask",  "quote",    "quote", "ask",      "update",
                                              "ask",   "next day", "next day", "ask", "next day", "ask"};
    const std::map<std::string, std::vector<std::string>> scripts = {
        {"changes", changes},
        {"frozen", {"ask", "freeze", "quote", "ask", "quote", "unfreeze", "ask", "quote", "freeze", "ask", "unfreeze",
                    "ask"}},
        {"recalculated", {"recalculate", "quote", "recalculate", "recalculate", "freeze", "quote", "recalculate",
                          "ask", "unfreeze", "ask"}},
        {"all notifications", {"always forward", "quote", "quote", "ask", "quote", "next day", "forward first only",
                               "quote", "ask", "quote"}},
        {"no value", {"no value", "ask", "ask", "update", "update", "ask", "value again", "value again", "ask"}},
        {"handle", {"ask", "ask", "link", "ask", "quote", "ask", "recalculate"}}};

    for (const std::string kind : {"fixed", "no quote", "moving", "moving, no quote", "empty handle"}) {
        for (const auto& script : scripts) {
            if (kind.find("no quote") != std::string::npos && script.first != "changes" && script.first != "frozen")
                continue;
            for (const bool asks : {false, true}) {
                // an observer that cannot get an answer stops the notification
                if (asks && (script.first == "no value" || kind == "empty handle"))
                    continue;
                Settings::instance().evaluationDate() = today;
                Market m;
                const auto curve = m.curve(kind);
                Listener listener;
                if (asks)
                    listener.asked = curve.get();
                listener.registerWith(curve);
                json results = json::array();
                results.push_back(curve->isCalculated());
                for (const std::string& what : script.second)
                    results.push_back(m.step(*curve, listener, what));
                out.addCase(kind + ", " + script.first + (asks ? ", the observer asks" : ""),
                            {{"curve", kind}, {"steps", script.second}, {"asks", asks}}, results);
            }
        }
    }
    out.write();
    return 0;
}
