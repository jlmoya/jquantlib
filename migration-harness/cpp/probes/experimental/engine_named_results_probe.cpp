// migration-harness/cpp/probes/experimental/engine_named_results_probe.cpp
//
// What the experimental option engines give besides the price, and whether they follow their quotes.

#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/exercise.hpp>
#include <ql/experimental/asian/analytic_cont_geom_av_price_heston.hpp>
#include <ql/experimental/asian/analytic_discr_geom_av_price_heston.hpp>
#include <ql/experimental/barrieroption/suowangdoublebarrierengine.hpp>
#include <ql/experimental/barrieroption/vannavolgabarrierengine.hpp>
#include <ql/experimental/barrieroption/vannavolgadoublebarrierengine.hpp>
#include <ql/experimental/forward/analytichestonforwardeuropeanengine.hpp>
#include <ql/pricingengines/barrier/analyticdoublebarrierengine.hpp>
#include <ql/instruments/asianoption.hpp>
#include <ql/instruments/forwardvanillaoption.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

#include <cmath>
#include <limits>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

    const Date today(16, September, 2015);

    json named(const Instrument& instrument) {
        json e;
        e["value"] = instrument.NPV();
        for (const auto& r : instrument.additionalResults()) {
            if (const auto* x = ext::any_cast<Real>(&r.second)) e[r.first] = *x;
            else if (const auto* v = ext::any_cast<std::vector<Real>>(&r.second)) e[r.first] = *v;
            else if (const auto* n = ext::any_cast<Size>(&r.second)) e[r.first] = *n;
            else if (const auto* d = ext::any_cast<Date>(&r.second)) e[r.first] = d->serialNumber();
            else e[r.first] = "another type";
        }
        return e;
    }

    Handle<YieldTermStructure> flat(Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    }

    struct Fx {
        ext::shared_ptr<SimpleQuote> spot = ext::make_shared<SimpleQuote>(1.3);
        ext::shared_ptr<SimpleQuote> atm = ext::make_shared<SimpleQuote>(0.089);
        ext::shared_ptr<SimpleQuote> put25 = ext::make_shared<SimpleQuote>(0.10);
        ext::shared_ptr<SimpleQuote> call25 = ext::make_shared<SimpleQuote>(0.085);
        Handle<DeltaVolQuote> atmVol, putVol, callVol;
        Handle<YieldTermStructure> domestic = flat(0.02), foreign = flat(0.035);

        Fx() {
            atmVol = Handle<DeltaVolQuote>(ext::make_shared<DeltaVolQuote>(
                Handle<Quote>(atm), DeltaVolQuote::Fwd, 1.0, DeltaVolQuote::AtmDeltaNeutral));
            putVol = Handle<DeltaVolQuote>(
                ext::make_shared<DeltaVolQuote>(-0.25, Handle<Quote>(put25), 1.0, DeltaVolQuote::Fwd));
            callVol = Handle<DeltaVolQuote>(
                ext::make_shared<DeltaVolQuote>(0.25, Handle<Quote>(call25), 1.0, DeltaVolQuote::Fwd));
        }
    };

    const ext::shared_ptr<Exercise> oneYear = ext::make_shared<EuropeanExercise>(today + 365);

    // the option before and after a change of a quote, and with the spot in the next number of the machine
    template <class Option>
    json steps(Fx& fx, const Option& option) {
        json e;
        e["first"] = named(option);
        fx.call25->setValue(0.095);
        e["call volatility"] = named(option);
        fx.spot->setValue(1.31);
        e["spot"] = named(option);
        fx.spot->setValue(std::nextafter(1.31, 2.0));
        e["next spot"] = named(option);
        return e;
    }

}

int main() {
    ReferenceWriter out("experimental/engine_named_results", QL_VERSION, "engine_named_results_probe");
    Settings::instance().evaluationDate() = today;

    const std::vector<std::pair<std::string, Barrier::Type>> types = {{"down in", Barrier::DownIn},
                                                                      {"up in", Barrier::UpIn},
                                                                      {"down out", Barrier::DownOut},
                                                                      {"up out", Barrier::UpOut}};
    for (const auto& type : types)
        for (bool adapt : {false, true})
            for (bool touched : {false, true}) {
                Fx fx;
                const bool up = type.second == Barrier::UpIn || type.second == Barrier::UpOut;
                const Real barrier = up != touched ? 1.5 : 1.15;
                BarrierOption option(type.second, barrier, 0.0,
                                     ext::make_shared<PlainVanillaPayoff>(up ? Option::Call : Option::Put, 1.32), oneYear);
                option.setPricingEngine(ext::make_shared<VannaVolgaBarrierEngine>(
                    fx.atmVol, fx.putVol, fx.callVol, Handle<Quote>(fx.spot), fx.domestic, fx.foreign, adapt, 0.045));
                out.addCase("vanna volga, " + type.first + (adapt ? ", adapted" : "") + (touched ? ", touched" : ""),
                            {{"type", int(type.second)}, {"barrier", barrier}, {"adapted", adapt}, {"call", up}},
                            steps(fx, option));
            }

    for (DoubleBarrier::Type type : {DoubleBarrier::KnockIn, DoubleBarrier::KnockOut})
        for (bool adapt : {false, true})
            for (Real low : {1.15, 1.35})
                for (bool suoWang : {false, true}) {
                    Fx fx;
                    DoubleBarrierOption option(type, low, 1.5, 0.0,
                                               ext::make_shared<PlainVanillaPayoff>(Option::Call, 1.32), oneYear);
                    ext::shared_ptr<PricingEngine> engine;
                    if (suoWang)
                        engine = ext::make_shared<VannaVolgaDoubleBarrierEngine<SuoWangDoubleBarrierEngine>>(
                            fx.atmVol, fx.putVol, fx.callVol, Handle<Quote>(fx.spot), fx.domestic, fx.foreign, adapt, 0.045);
                    else
                        engine = ext::make_shared<VannaVolgaDoubleBarrierEngine<AnalyticDoubleBarrierEngine>>(
                            fx.atmVol, fx.putVol, fx.callVol, Handle<Quote>(fx.spot), fx.domestic, fx.foreign, adapt, 0.045);
                    option.setPricingEngine(engine);
                    out.addCase(std::string("double vanna volga, ") + (type == DoubleBarrier::KnockIn ? "in" : "out") +
                                    (adapt ? ", adapted" : "") + (low > 1.3 ? ", touched" : "") +
                                    (suoWang ? ", Suo Wang" : ""),
                                {{"type", int(type)}, {"low", low}, {"adapted", adapt}, {"suo wang", suoWang}},
                                steps(fx, option));
                }

    {
        const auto process = ext::make_shared<BlackScholesMertonProcess>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(100.0)), flat(0.02), flat(0.05),
            Handle<BlackVolTermStructure>(
                ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.2, Actual365Fixed())));
        for (DoubleBarrier::Type type : {DoubleBarrier::KnockIn, DoubleBarrier::KnockOut})
            for (Option::Type side : {Option::Call, Option::Put}) {
                DoubleBarrierOption option(type, 75.0, 140.0, 3.0,
                                           ext::make_shared<PlainVanillaPayoff>(side, 102.0), oneYear);
                option.setPricingEngine(ext::make_shared<SuoWangDoubleBarrierEngine>(process));
                out.addCase(std::string("Suo Wang, ") + (type == DoubleBarrier::KnockIn ? "in" : "out") +
                                (side == Option::Call ? ", call" : ", put"),
                            {{"type", int(type)}, {"side", int(side)}}, named(option));
            }
    }

    const auto spot = ext::make_shared<SimpleQuote>(100.0);
    const auto heston = ext::make_shared<HestonProcess>(flat(0.05), flat(0.02), Handle<Quote>(spot), 0.09, 1.15,
                                                        0.0348, 0.39, -0.64);
    const auto withChange = [&](const Instrument& option) {
        json e;
        e["first"] = named(option);
        spot->setValue(104.0);
        e["spot"] = named(option);
        spot->setValue(100.0);
        return e;
    };
    for (Option::Type side : {Option::Call, Option::Put}) {
        const std::string name = side == Option::Call ? "call" : "put";
        const auto payoff = ext::make_shared<PlainVanillaPayoff>(side, 95.0);
        for (Integer reset : {0, 90}) {
            ForwardVanillaOption option(1.05, today + reset, ext::make_shared<PlainVanillaPayoff>(side, 0.0), oneYear);
            option.setPricingEngine(ext::make_shared<AnalyticHestonForwardEuropeanEngine>(heston));
            out.addCase("forward Heston, " + name + ", " + std::to_string(reset) + " days",
                        {{"side", int(side)}, {"reset", reset}}, withChange(option));
        }
        ContinuousAveragingAsianOption continuous(Average::Geometric, payoff, oneYear);
        continuous.setPricingEngine(ext::make_shared<AnalyticContinuousGeometricAveragePriceAsianHestonEngine>(heston));
        out.addCase("continuous average, " + name, {{"side", int(side)}}, withChange(continuous));
        for (Size past : {0, 2}) {
            std::vector<Date> fixings;
            for (Integer i = 1; i <= 6; ++i) fixings.push_back(today + 60 * i);
            DiscreteAveragingAsianOption discrete(Average::Geometric, past == 0 ? 1.0 : 98.0 * 103.0, past, fixings, payoff,
                                                  oneYear);
            discrete.setPricingEngine(ext::make_shared<AnalyticDiscreteGeometricAveragePriceAsianHestonEngine>(heston));
            out.addCase("discrete average, " + name + ", " + std::to_string(past) + " past fixings",
                        {{"side", int(side)}, {"past", past}}, withChange(discrete));
        }
    }

    out.write();
    return 0;
}
