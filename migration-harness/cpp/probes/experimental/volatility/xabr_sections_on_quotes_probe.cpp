// migration-harness/cpp/probes/experimental/volatility/xabr_sections_on_quotes_probe.cpp
// The SVI and no-arbitrage SABR smile sections on quotes: values after each change of the market, and how often
// they notify their observers.

#include "../../common.hpp"
#include <ql/experimental/volatility/noarbsabrinterpolatedsmilesection.hpp>
#include <ql/experimental/volatility/sviinterpolatedsmilesection.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    struct Counter : Observer {
        int notified = 0;
        void update() override { ++notified; }
    };

    template <class S>
    json state(const S& s, Counter& counter) {
        const int notified = counter.notified;
        counter.notified = 0;
        std::vector<Real> volatility, variance;
        for (Real k : {0.015, 0.031, 0.05}) {
            volatility.push_back(s.volatility(k));
            variance.push_back(s.variance(k));
        }
        return {{"notified", notified}, {"exercise_time", s.exerciseTime()}, {"min_strike", s.minStrike()},
                {"max_strike", s.maxStrike()}, {"atm_level", s.atmLevel()}, {"rms_error", s.rmsError()},
                {"max_error", s.maxError()}, {"volatility", volatility}, {"variance", variance}};
    }

    template <class Make>
    void run(jqml_harness::ReferenceWriter& out, const std::string& name, bool floating, const Make& make) {
        const Date today(15, January, 2024);
        Settings::instance().evaluationDate() = today;
        auto forward = ext::make_shared<SimpleQuote>(0.03), atm = ext::make_shared<SimpleQuote>(0.18);
        std::vector<Real> strikes = {0.020, 0.025, 0.030, 0.035, 0.040};
        std::vector<ext::shared_ptr<SimpleQuote> > quotes;
        std::vector<Handle<Quote> > vols;
        for (Real v : {0.225, 0.190, 0.178, 0.163, 0.166}) {
            quotes.push_back(ext::make_shared<SimpleQuote>(floating ? v - 0.18 : v));
            vols.emplace_back(quotes.back());
        }
        if (floating)
            for (Real& k : strikes) k -= 0.03;
        auto s = make(today + 18 * Months, Handle<Quote>(forward), strikes, floating, Handle<Quote>(atm), vols);
        Counter counter;
        counter.registerWith(s);
        json expected;
        forward->setValue(0.0305);
        expected["before_the_first"] = counter.notified;
        forward->setValue(0.03);
        expected["first"] = state(*s, counter);
        forward->setValue(0.032);
        forward->setValue(0.031);
        expected["forward"] = state(*s, counter);
        atm->setValue(0.19);
        expected["atm"] = state(*s, counter);
        quotes[1]->setValue(quotes[1]->value() + 0.01);
        expected["volatility"] = state(*s, counter);
        quotes[0]->reset();
        expected["without_first"] = state(*s, counter);
        s->freeze();
        forward->setValue(0.029);
        expected["frozen"] = state(*s, counter);
        s->unfreeze();
        expected["unfrozen"] = state(*s, counter);
        Settings::instance().evaluationDate() = today + 3 * Months;
        expected["later"] = state(*s, counter);
        s->recalculate();
        expected["recalculated"] = state(*s, counter);
        s->alwaysForwardNotifications();
        forward->setValue(0.0302);
        forward->setValue(0.0301);
        expected["always"] = state(*s, counter);
        s->forwardFirstNotificationOnly();
        forward->setValue(0.0302);
        forward->setValue(0.0301);
        expected["first_only"] = state(*s, counter);
        out.addCase(name + (floating ? "_floating" : "_absolute"), {{"strikes", strikes}, {"floating", floating}},
                    expected);
    }
}

int main() {
    jqml_harness::ReferenceWriter out("experimental/volatility/xabr_sections_on_quotes", QL_VERSION,
                                      "experimental/volatility/xabr_sections_on_quotes_probe.cpp");
    const Real null = Null<Real>();
    for (bool floating : {false, true}) {
        run(out, "svi", floating,
            [&](const Date& d, const auto& f, const auto& k, bool fl, const auto& a, const auto& v) {
                return ext::make_shared<SviInterpolatedSmileSection>(d, f, k, fl, a, v, null, null, 0.2, null, 0.05,
                                                                     false, false, true, false, true);
            });
        run(out, "no_arb_sabr", floating,
            [&](const Date& d, const auto& f, const auto& k, bool fl, const auto& a, const auto& v) {
                return ext::make_shared<NoArbSabrInterpolatedSmileSection>(d, f, k, fl, a, v, 0.028, 0.55, 0.30, -0.10,
                                                                           true, true, true, true);
            });
    }
    out.write();
    return 0;
}
