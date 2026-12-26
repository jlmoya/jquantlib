// migration-harness/cpp/probes/instruments/instrument_inspectors_probe.cpp
// Small inspectors of instruments, models and indexes, and the critical price of Barone-Adesi and Whaley.

#include <ql/version.hpp>
#include <ql/cashflows/dividend.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/instruments/inflationcapfloor.hpp>
#include <ql/instruments/stock.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/pricingengines/vanilla/baroneadesiwhaleyengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/inflationtermstructure.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json text(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    class NoArguments : public Instrument {
      public:
        bool isExpired() const override { return false; }
    };

    class NoEngine : public PricingEngine {
      public:
        arguments* getArguments() const override { return nullptr; }
        const results* getResults() const override { return nullptr; }
        void reset() override {}
        void calculate() const override {}
    };

}

int main() {
    ReferenceWriter out("instruments/instrument_inspectors", QL_VERSION, "instrument_inspectors_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;

    const FractionalDividend dividend(0.04, 250.0, today), open(0.04, today);
    out.addCase("fractional dividend", json::object(),
                json{{"rate", dividend.rate()}, {"nominal", dividend.nominal()}, {"amount", dividend.amount()},
                     {"rate only", open.rate()}, {"no nominal", open.nominal() == Null<Real>()}});

    {
        const USDLibor libor(3 * Months);
        json holidays = json::array();
        for (Date d(1, January, 2016); d <= Date(31, December, 2016); ++d)
            if (!libor.jointCalendar().isWeekend(d.weekday()) && libor.jointCalendar().isHoliday(d))
                holidays.push_back(d.serialNumber());
        out.addCase("joint calendar", json::object(),
                    json{{"name", libor.jointCalendar().name()}, {"holidays", holidays}});
    }

    {
        const auto cap = [] {
            return YoYInflationCapFloor(YoYInflationCapFloor::Cap, Leg(), std::vector<Rate>{0.03});
        };
        out.addCase("implied volatility", json::object(), text([&] {
            cap().impliedVolatility(1.0, Handle<YoYInflationTermStructure>(), 0.1);
        }));
    }
    {
        NoArguments instrument;
        out.addCase("no engine", json::object(), json{{"null", instrument.pricingEngine() == nullptr},
                                                       {"npv", text([&] { instrument.NPV(); })}});
        const auto engine = ext::make_shared<NoEngine>();
        instrument.setPricingEngine(engine);
        out.addCase("no arguments", json::object(), json{{"same", instrument.pricingEngine() == engine},
                                                          {"npv", text([&] { instrument.NPV(); })}});
    }

    {
        const Vasicek vasicek(0.03, 0.2, 0.04, 0.01, 0.15);
        out.addCase("vasicek", json::object(), std::vector<Real>{vasicek.a(), vasicek.b(), vasicek.lambda(),
                                                                 vasicek.sigma(), vasicek.r0()});
        const ConstantParameter parameter(1.5, BoundaryConstraint(1.0, 2.0));
        out.addCase("constraint of a parameter", json::object(),
                    std::vector<bool>{parameter.constraint().empty(), parameter.constraint().test(Array(1, 1.25)),
                                      parameter.constraint().test(Array(1, 2.5)), Parameter().constraint().empty(),
                                      Parameter().constraint().test(Array(1, 2.5))});
        out.addCase("size of an empty parameter", json::object(), Parameter().size());
    }
    {
        const auto call = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
        const auto put = ext::make_shared<PlainVanillaPayoff>(Option::Put, 100.0);
        using BAW = BaroneAdesiWhaleyApproximationEngine;
        out.addCase("critical price", json::object(),
                    json{{"values", std::vector<Real>{BAW::criticalPrice(call, 0.95, 0.9, 0.04),
                                                      BAW::criticalPrice(put, 0.95, 0.9, 0.04),
                                                      BAW::criticalPrice(put, 0.95, 0.9, 0.04, 1.0e-2),
                                                      BAW::criticalPrice(call, 0.97, 0.99, 0.09, 1.0e-10)}},
                         {"negative rate", text([&] { BAW::criticalPrice(put, 1.01, 0.9, 0.04); })}});
    }
    out.write();
    return 0;
}
