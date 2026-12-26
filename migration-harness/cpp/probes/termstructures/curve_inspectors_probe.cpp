// migration-harness/cpp/probes/termstructures/curve_inspectors_probe.cpp
// The inspectors of interpolated yield curves, the jumps of a curve seen through a handle, the curve of an index, the
// nodes of a commodity curve, and a fixed local volatility surface with an interpolation of the caller.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/experimental/commodities/commoditycurve.hpp>
#include <ql/experimental/commodities/unitofmeasure.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/math/interpolations/all.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/fixedlocalvolsurface.hpp>
#include <ql/termstructures/yield/all.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    struct Flag : Observer {
        int count = 0;
        void update() override { ++count; }
    };
}

int main() {
    ReferenceWriter out("termstructures/curve_inspectors", QL_VERSION, "curve_inspectors_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const std::vector<Date> dates = {today, today + 200, today + 700, today + 1500};
    const std::vector<Real> rates = {0.01, 0.015, 0.02, 0.0175};

    {
        json r = json::object();
        r["discounts"] = InterpolatedDiscountCurve<LogLinear>(dates, {1.0, 0.99, 0.96, 0.9}, dc).discounts();
        r["forwards"] = InterpolatedForwardCurve<BackwardFlat>(dates, rates, dc).forwards();
        r["zero rates"] = InterpolatedZeroCurve<Linear>(dates, rates, dc).zeroRates();
        r["zero rates of another compounding"] =
            InterpolatedZeroCurve<Linear>(dates, rates, dc, Linear(), Compounded, Semiannual).zeroRates();
        r["simple zero rates"] = InterpolatedSimpleZeroCurve<Linear>(dates, rates, dc).zeroRates();
        out.addCase("rates of curves", json::object(), r);
    }
    {
        const std::vector<Handle<Quote>> jumps = {Handle<Quote>(ext::make_shared<SimpleQuote>(0.999)),
                                                  Handle<Quote>(ext::make_shared<SimpleQuote>(0.998))};
        const Handle<YieldTermStructure> curve(
            ext::make_shared<InterpolatedZeroCurve<Linear>>(dates, rates, dc, TARGET(), jumps));
        json serials = json::array();
        for (const Date& d : curve->jumpDates())
            serials.push_back(d.serialNumber());
        out.addCase("jumps", json::object(), json{{"dates", serials}, {"times", curve->jumpTimes()}});
        const BMAIndex bma(curve);
        const Euribor6M euribor(curve);
        out.addCase("curve of an index", json::object(),
                    std::vector<Real>{bma.forwardingTermStructure()->discount(1.5),
                                      euribor.forwardingTermStructure()->discount(1.5)});
        out.addCase("index without a curve", json::object(),
                    std::vector<bool>{BMAIndex().forwardingTermStructure().empty(),
                                      Euribor6M().forwardingTermStructure().empty()});
    }
    {
        const CommodityCurve curve("curve", CommodityType("oil", "OIL"), USDCurrency(),
                                   UnitOfMeasure("barrel", "BBL", UnitOfMeasure::Volume), TARGET(), dates,
                                   {40.0, 42.0, 45.0, 41.0});
        json nodes = json::array();
        for (const auto& n : curve.nodes())
            nodes.push_back(json::array({n.first.serialNumber(), n.second}));
        out.addCase("commodity nodes", json::object(), nodes);
    }
    {
        const std::vector<Time> times = {0.5, 1.0, 2.0};
        const std::vector<Real> strikes = {80.0, 90.0, 100.0, 115.0, 130.0};
        const auto vols = ext::make_shared<Matrix>(5, 3);
        for (Size i = 0; i < 5; ++i)
            for (Size j = 0; j < 3; ++j)
                (*vols)[i][j] = 0.2 + 0.01 * (i - 2.0) * (i - 2.0) + 0.02 * j - 0.003 * i * j;
        FixedLocalVolSurface surface(today, times, strikes, vols, dc,
                                     FixedLocalVolSurface::InterpolatorDefaultExtrapolation,
                                     FixedLocalVolSurface::ConstantExtrapolation);
        Flag flag;
        flag.registerWith(ext::shared_ptr<Observable>(&surface, [](Observable*) {}));
        json r = json::object();
        const auto values = [&] {
            std::vector<Real> v;
            for (const Time t : {0.25, 0.5, 0.8, 1.7, 2.5})
                for (const Real k : {70.0, 85.0, 97.5, 120.0, 150.0})
                    v.push_back(surface.localVol(t, k, true));
            return v;
        };
        r["linear"] = values();
        surface.setInterpolation<Cubic>(Cubic(CubicInterpolation::Spline, false, CubicInterpolation::SecondDerivative,
                                              0.0, CubicInterpolation::SecondDerivative, 0.0));
        r["spline"] = values();
        surface.setInterpolation(BackwardFlat());
        r["backward flat"] = values();
        surface.setInterpolation<Linear>();
        r["linear again"] = values();
        r["notifications"] = flag.count;
        out.addCase("local volatility", json::object(), r);
    }
    out.write();
    return 0;
}
