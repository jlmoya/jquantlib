// migration-harness/cpp/probes/termstructures/volatility/equityfx/model_surfaces_probe.cpp
// The Black volatilities of a Heston model that is replaced or changed, and local volatilities where the
// formula of Dupire fails.

#include <ql/version.hpp>
#include <stdexcept>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/patterns/observable.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancesurface.hpp>
#include <ql/termstructures/volatility/equityfx/hestonblackvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/noexceptlocalvolsurface.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    class Counter : public Observer {
      public:
        int count = 0;
        void update() override { ++count; }
    };

    class BrokenQuote : public Quote {
      public:
        Real value() const override { throw std::runtime_error("not an error of the library"); }
        bool isValid() const override { return true; }
    };

    // Options worth next to nothing are left out: at 0.1 years and a strike of 150 the volatility of C++ itself
    // moves by 3e-7 when v0 changes by its last bit.
    json grid(const BlackVolTermStructure& surface) {
        json values = json::array();
        for (Time t : {0.5, 1.0, 3.0})
            for (Real k : {60.0, 95.0, 105.0, 125.0})
                values.push_back(surface.blackVol(t, k, true));
        values.push_back(surface.atmLevel(2.0));
        return values;
    }

    json localVol(const LocalVolSurface& surface, Time t, Real s) {
        try {
            return surface.localVol(t, s, true);
        } catch (const Error&) {
            return "error";
        } catch (const std::exception&) {
            return "other error";
        }
    }
}

int main() {
    ReferenceWriter out("termstructures/volatility/equityfx/model_surfaces", QL_VERSION, "model_surfaces_probe");
    const Date today(15, January, 2026);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.05, dc));
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.02, dc));
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));

    const auto model = [&](Real v0, Real kappa, Real theta, Real sigma, Real rho) {
        return ext::make_shared<HestonModel>(
            ext::make_shared<HestonProcess>(r, q, spot, v0, kappa, theta, sigma, rho));
    };
    const auto first = model(0.04, 2.0, 0.04, 0.3, -0.5), second = model(0.09, 1.2, 0.06, 0.5, 0.2);
    RelinkableHandle<HestonModel> handle(first);
    const auto surface = ext::make_shared<HestonBlackVolSurface>(handle);
    const HestonBlackVolSurface other(handle, AnalyticHestonEngine::OptimalCV,
                                      AnalyticHestonEngine::Integration::gaussLaguerre(96));
    Counter counter;
    counter.registerWith(surface);
    json heston = {{"first", grid(*surface)}, {"first, other formula", grid(other)}};
    handle.linkTo(second);
    heston["notifications of the link"] = counter.count;
    heston["second"] = grid(*surface);
    heston["second, other formula"] = grid(other);
    Array params = second->params();
    params[0] = 0.08;
    second->setParams(params);
    heston["notifications of the parameters"] = counter.count;
    heston["changed"] = grid(*surface);
    first->setParams(first->params());
    heston["notifications of the old model"] = counter.count;
    out.addCase("heston", json::object(), heston);

    // the smile is too steep for Dupire's formula in some places, and the variance falls after a year
    const std::vector<Date> dates = {today + 182, today + 365, today + 730};
    const std::vector<Real> strikes = {60.0, 80.0, 100.0, 120.0, 160.0};
    Matrix vols(5, 3);
    const Real v[5][3] = {{0.70, 0.50, 0.30}, {0.30, 0.30, 0.25}, {0.20, 0.25, 0.22}, {0.45, 0.24, 0.10},
                          {0.10, 0.23, 0.21}};
    for (Size i = 0; i < 5; ++i)
        for (Size j = 0; j < 3; ++j)
            vols[i][j] = v[i][j];
    const Handle<BlackVolTermStructure> black(ext::make_shared<BlackVarianceSurface>(
        today, NullCalendar(), dates, strikes, vols, dc));
    const LocalVolSurface plain(black, r, q, spot);
    const NoExceptLocalVolSurface noExcept(black, r, q, spot, 0.42), fixedSpot(black, r, q, 100.0, 0.42);
    json local = json::object();
    for (Time t : {0.0, 0.2, 0.7, 1.3, 1.9})
        for (Real s : {55.0, 70.0, 90.0, 100.0, 115.0, 121.0, 140.0, 158.0})
            local[std::to_string(int(10 * t + 0.5)) + "/" + std::to_string(int(s))] = {
                localVol(plain, t, s), localVol(noExcept, t, s), localVol(fixedSpot, t, s)};
    const Handle<Quote> unset(ext::make_shared<SimpleQuote>()), broken(ext::make_shared<BrokenQuote>());
    local["unset spot"] = {localVol(LocalVolSurface(black, r, q, unset), 1.0, 100.0),
                           localVol(NoExceptLocalVolSurface(black, r, q, unset, 0.42), 1.0, 100.0)};
    local["broken spot"] = {localVol(LocalVolSurface(black, r, q, broken), 1.0, 100.0),
                            localVol(NoExceptLocalVolSurface(black, r, q, broken, 0.42), 1.0, 100.0)};
    out.addCase("noExcept", {{"overwrite", 0.42}}, local);
    out.write();
    return 0;
}
