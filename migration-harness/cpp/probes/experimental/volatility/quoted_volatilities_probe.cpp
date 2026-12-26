// migration-harness/cpp/probes/experimental/volatility/quoted_volatilities_probe.cpp
// Volatility curves and surfaces on quotes: values, what an observer hears, and the errors of wrong visitors and wrong
// input. ExtendedBlackVarianceSurface is left out, its setVariances() reads and writes behind the end of its data.

#include "../../common.hpp"
#include <ql/experimental/volatility/abcdatmvolcurve.hpp>
#include <ql/experimental/volatility/equityfxvolsurface.hpp>
#include <ql/experimental/volatility/extendedblackvariancecurve.hpp>
#include <ql/experimental/volatility/sabrvolsurface.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/patterns/visitor.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    struct Counter : public Observer {
        int notified = 0;
        void update() override { ++notified; }
        int since() {
            const int n = notified;
            notified = 0;
            return n;
        }
    };

    template <class T>
    struct VisitorOf : public AcyclicVisitor, public Visitor<T> {
        bool visited = false;
        void visit(T&) override { visited = true; }
    };

    json result(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    template <class T, class C>
    json visit(C& c) {
        return result([&]() -> json {
            VisitorOf<T> v;
            c.accept(v);
            return v.visited ? "visited" : "not visited";
        });
    }

    struct AtmCurve : public BlackAtmVolCurve {
        AtmCurve() : BlackAtmVolCurve(0, TARGET(), Following, Actual360()) {}
        Date maxDate() const override { return referenceDate() + 10 * Years; }
        Real minStrike() const override { return 0.0; }
        Real maxStrike() const override { return 1.0; }
        Real atmVarianceImpl(Time t) const override { return atmVolImpl(t) * atmVolImpl(t) * t; }
        Volatility atmVolImpl(Time t) const override { return 0.3 - 0.01 * t; }
    };

    struct EquitySurface : public EquityFXVolSurface {
        EquitySurface() : EquityFXVolSurface(0, TARGET()) {}
        Date maxDate() const override { return Date::maxDate(); }
        Real minStrike() const override { return 0.0; }
        Real maxStrike() const override { return 1.0; }
        ext::shared_ptr<SmileSection> smileSectionImpl(Time) const override { return {}; }
    };

    std::vector<Handle<Quote> > handles(const std::vector<Real>& values) {
        std::vector<Handle<Quote> > h;
        for (Real v : values)
            h.emplace_back(ext::make_shared<SimpleQuote>(v));
        return h;
    }

}

int main() {
    jqml_harness::ReferenceWriter out("experimental/volatility/quoted_volatilities", QL_VERSION,
                                      "quoted_volatilities_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    Counter counter;

    {
        const std::vector<Date> dates = {today + 6 * Months, today + 1 * Years, today + 2 * Years};
        const auto quote = ext::make_shared<SimpleQuote>(0.22);
        RelinkableHandle<Quote> last(ext::make_shared<SimpleQuote>(0.25));
        const auto curve = ext::make_shared<ExtendedBlackVarianceCurve>(
            today, dates, std::vector<Handle<Quote> >{handles({0.20})[0], Handle<Quote>(quote), last}, Actual365Fixed());
        counter.registerWith(curve);
        const auto variances = [&]() {
            json v = json::array();
            for (Time t : {0.25, 0.75, 1.5, 2.0})
                v.push_back(curve->blackVariance(t, 100.0));
            return v;
        };
        json steps = json::array();
        steps.push_back({{"variances", variances()}, {"notified", counter.since()}});
        quote->setValue(0.24);
        steps.push_back({{"variances", variances()}, {"notified", counter.since()}});
        last.linkTo(ext::make_shared<SimpleQuote>(0.3));
        steps.push_back({{"variances", variances()}, {"notified", counter.since()}});
        counter.unregisterWithAll();
        out.addCase("variance curve", json::object(),
                    {{"steps", steps}, {"minStrike", curve->minStrike()}, {"maxStrike", curve->maxStrike()}});
    }

    const std::vector<Period> atmTenors = {1 * Years, 2 * Years, 3 * Years, 5 * Years, 7 * Years, 10 * Years};
    const std::vector<Handle<Quote> > atmVols = handles({0.30, 0.28, 0.26, 0.24, 0.23, 0.22});
    const auto abcdCurve = ext::make_shared<AbcdAtmVolCurve>(0, TARGET(), atmTenors, atmVols);
    const auto atmCurve = ext::make_shared<AtmCurve>();
    out.addCase("abcd strikes", json::object(),
                {{"minStrike", abcdCurve->minStrike()}, {"maxStrike", abcdCurve->maxStrike()}});

    {
        const Handle<YieldTermStructure> forwarding(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
        const auto index = ext::make_shared<Euribor6M>(forwarding);
        const std::vector<Real> spreads = {-0.01, -0.005, 0.0, 0.005, 0.01};
        const auto quote = ext::make_shared<SimpleQuote>(0.015);
        RelinkableHandle<Quote> link(ext::make_shared<SimpleQuote>(0.012));
        std::vector<std::vector<Handle<Quote> > > volSpreads = {handles({0.03, 0.01, 0.0, 0.01, 0.025}),
                                                               handles({0.025, 0.008, 0.0, 0.009, 0.02})};
        volSpreads[0][4] = Handle<Quote>(quote);
        volSpreads[1][4] = link;
        const auto surface = ext::make_shared<SabrVolSurface>(
            index, Handle<BlackAtmVolCurve>(atmCurve), std::vector<Period>{1 * Years, 2 * Years}, spreads, volSpreads);
        counter.registerWith(surface);
        const auto smile = [&]() {
            json v = json::array();
            const auto section = surface->smileSection(today + 18 * Months, false);
            for (Real x : {-0.01, -0.0025, 0.0, 0.0075})
                v.push_back(section->volatility(section->atmLevel() + x));
            return json{{"atm", section->atmLevel()}, {"exerciseTime", section->exerciseTime()}, {"volatilities", v}};
        };
        json steps = json::array();
        steps.push_back({{"smile", smile()}, {"notified", counter.since()}});
        quote->setValue(0.02);
        steps.push_back({{"smile", smile()}, {"notified", counter.since()}});
        link.linkTo(ext::make_shared<SimpleQuote>(0.01));
        steps.push_back({{"smile", smile()}, {"notified", counter.since()}});
        counter.unregisterWithAll();
        const Date late = today + 11 * Years;
        out.addCase("sabr surface", {{"late", late.serialNumber()}},
                    {{"steps", steps},
                     {"minStrike", surface->minStrike()},
                     {"maxStrike", surface->maxStrike()},
                     {"late", result([&]() -> json { return surface->smileSection(late, false)->atmLevel(); })},
                     {"late, extrapolated",
                      result([&]() -> json { return surface->smileSection(late, true)->atmLevel(); })}});

        out.addCase("visitors", json::object(),
                    {{"abcd as abcd", visit<AbcdAtmVolCurve>(*abcdCurve)},
                     {"abcd as atm curve", visit<BlackAtmVolCurve>(*abcdCurve)},
                     {"sabr as sabr", visit<SabrVolSurface>(*surface)},
                     {"sabr as rate surface", visit<InterestRateVolSurface>(*surface)},
                     {"sabr as surface", visit<BlackVolSurface>(*surface)},
                     {"sabr as atm curve", visit<BlackAtmVolCurve>(*surface)}});
        EquitySurface equity;
        out.addCase("visitors of the bases", json::object(),
                    {{"atm curve as atm curve", visit<BlackAtmVolCurve>(*atmCurve)},
                     {"atm curve as surface", visit<BlackVolSurface>(*atmCurve)},
                     {"equity as equity", visit<EquityFXVolSurface>(equity)},
                     {"equity as surface", visit<BlackVolSurface>(equity)}});

        const auto sabr = [&](const std::vector<Real>& s) {
            return result([&]() -> json {
                SabrVolSurface(index, Handle<BlackAtmVolCurve>(atmCurve), {1 * Years, 2 * Years}, s, volSpreads);
                return "no error";
            });
        };
        out.addCase("sabr input", json::object(),
                    {{"one strike", sabr({0.0})},
                     {"wrong order", sabr({-0.01, 0.0, -0.0025, 0.005, 0.01})},
                     {"wrong number", sabr({-0.01, 0.0, 0.01})}});
    }

    const auto abcd = [&](const std::vector<Period>& tenors, const std::vector<bool>& flags) {
        return result([&]() -> json {
            AbcdAtmVolCurve(0, TARGET(), tenors, atmVols, flags);
            return "no error";
        });
    };
    out.addCase("abcd input", json::object(),
                {{"no tenor", abcd({}, {true})},
                 {"wrong number", abcd({1 * Years, 2 * Years}, {true})},
                 {"zero tenor", abcd({0 * Days, 2 * Years, 3 * Years, 5 * Years, 7 * Years, 10 * Years}, {true})},
                 {"wrong order", abcd({1 * Years, 2 * Years, 18 * Months, 5 * Years, 7 * Years, 10 * Years}, {true})},
                 {"wrong flags", abcd(atmTenors, {true, false})}});
    out.write();
    return 0;
}
