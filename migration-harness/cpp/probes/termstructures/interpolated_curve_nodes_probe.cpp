// migration-harness/cpp/probes/termstructures/interpolated_curve_nodes_probe.cpp
// What the interpolated curves refuse at construction, zero curves with another compounding, spread curves on a base
// that comes later, and inflation curves that get their seasonality in the constructor.

#include <ql/version.hpp>
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/interpolateddefaultdensitycurve.hpp>
#include <ql/termstructures/credit/interpolatedhazardratecurve.hpp>
#include <ql/termstructures/credit/interpolatedsurvivalprobabilitycurve.hpp>
#include <ql/termstructures/inflation/interpolatedyoyinflationcurve.hpp>
#include <ql/termstructures/inflation/interpolatedzeroinflationcurve.hpp>
#include <ql/termstructures/inflation/piecewiseyoyinflationcurve.hpp>
#include <ql/termstructures/inflation/piecewisezeroinflationcurve.hpp>
#include <ql/termstructures/inflation/seasonality.hpp>
#include <ql/termstructures/yield/discountcurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/forwardcurve.hpp>
#include <ql/termstructures/yield/interpolatedsimplezerocurve.hpp>
#include <ql/termstructures/yield/spreaddiscountcurve.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    struct Counter : public Observer {
        int notified = 0;
        void update() override { ++notified; }
    };

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    typedef std::function<void(const std::vector<Date>&, const std::vector<Real>&, const DayCounter&)> Make;
}

int main() {
    ReferenceWriter out("termstructures/interpolated_curve_nodes", QL_VERSION, "interpolated_curve_nodes_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter act = Actual365Fixed();
    const DayCounter thirty = Thirty360(Thirty360::European);

    // what they refuse
    const std::vector<std::pair<std::string, Make> > curves = {
        {"zero", [](const auto& d, const auto& x, const auto& dc) { InterpolatedZeroCurve<Linear>(d, x, dc); }},
        {"simple zero",
         [](const auto& d, const auto& x, const auto& dc) { InterpolatedSimpleZeroCurve<Linear>(d, x, dc); }},
        {"forward", [](const auto& d, const auto& x, const auto& dc) { InterpolatedForwardCurve<Linear>(d, x, dc); }},
        {"discount",
         [](const auto& d, const auto& x, const auto& dc) { InterpolatedDiscountCurve<LogLinear>(d, x, dc); }},
        {"spread",
         [&](const auto& d, const auto& x, const auto& dc) {
             InterpolatedSpreadDiscountCurve<LogLinear>(
                 Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.02, dc)), d, x);
         }},
        {"hazard rate",
         [](const auto& d, const auto& x, const auto& dc) { InterpolatedHazardRateCurve<Linear>(d, x, dc); }},
        {"default density",
         [](const auto& d, const auto& x, const auto& dc) { InterpolatedDefaultDensityCurve<Linear>(d, x, dc); }},
        {"survival probability",
         [](const auto& d, const auto& x, const auto& dc) { InterpolatedSurvivalProbabilityCurve<LogLinear>(d, x, dc); }},
        {"zero inflation",
         [&](const auto& d, const auto& x, const auto& dc) {
             InterpolatedZeroInflationCurve<Linear>(today, d, x, Monthly, dc);
         }},
        {"yoy inflation",
         [&](const auto& d, const auto& x, const auto& dc) {
             InterpolatedYoYInflationCurve<Linear>(today, d, x, Monthly, dc);
         }},
    };
    const std::vector<Date> dates = {today, today + 180, today + 360};
    const Date d30(30, October, 2015), d31(31, October, 2015);
    for (const auto& c : curves) {
        const Make& make = c.second;
        json e;
        e["one date"] = error([&] { make({today}, {1.0}, act); });
        e["two values"] = error([&] { make(dates, {1.0, 0.9}, act); });
        e["wrong order"] = error([&] { make({today, today + 360, today + 180}, {1.0, 0.9, 0.8}, act); });
        e["same time"] = error([&] { make({today, d30, d31}, {1.0, 0.9, 0.8}, thirty); });
        e["low start"] = error([&] { make(dates, {0.99, 0.98, 0.97}, act); });
        e["negative"] = error([&] { make(dates, {1.0, -0.1, 0.9}, act); });
        e["very negative"] = error([&] { make(dates, {1.0, 0.9, -1.1}, act); });
        e["rising"] = error([&] { make(dates, {1.0, 0.8, 0.8125}, act); });
        out.addCase("refused by " + c.first, json::object(), e);
    }

    // zero rates that are not continuous
    for (const auto& c : std::vector<std::tuple<std::string, Compounding, Frequency> >{
             {"continuous", Continuous, Annual},
             {"simple", Simple, Annual},
             {"annual", Compounded, Annual},
             {"quarterly", Compounded, Quarterly}}) {
        InterpolatedZeroCurve<Linear> curve({today, today + 90, today + 400, today + 1000}, {0.01, 0.015, 0.02, 0.025},
                                            act, Calendar(), Linear(), std::get<1>(c), std::get<2>(c));
        out.addCase("zero curve, " + std::get<0>(c), json::object(),
                    {{"data", curve.data()}, {"discount", {curve.discount(0.1), curve.discount(1.0), curve.discount(2.7)}}});
    }

    // the two mixed compoundings have a meaning only for a leg, not for a single time
    {
        json e;
        for (const auto c : {SimpleThenCompounded, CompoundedThenSimple})
            e[c == SimpleThenCompounded ? "simple then compounded" : "compounded then simple"] = error([&] {
                InterpolatedZeroCurve<Linear>({today, today + 90, today + 400}, {0.01, 0.015, 0.02}, act, Calendar(),
                                              Linear(), c, Semiannual);
            });
        out.addCase("refused compoundings", json::object(), e);
    }

    // spreads over a base that comes later
    {
        RelinkableHandle<YieldTermStructure> base;
        auto spread = ext::make_shared<InterpolatedSpreadDiscountCurve<LogLinear> >(
            base, std::vector<Date>{today, today + 365, today + 1095}, std::vector<Real>{1.0, 0.99, 0.96});
        Counter counter;
        counter.registerWith(spread);
        json e;
        e["without base"] = error([&] { spread->discount(1.0); });
        base.linkTo(ext::make_shared<InterpolatedZeroCurve<Linear> >(
            std::vector<Date>{today, today + 730}, std::vector<Real>{0.02, 0.03}, act));
        e["notified"] = counter.notified;
        e["max date"] = spread->maxDate().serialNumber();
        e["discount"] = {spread->discount(0.5), spread->discount(1.5)};
        e["beyond the base"] = error([&] { spread->discount(2.5, true); });
        base->enableExtrapolation();
        e["extrapolated"] = {spread->discount(2.5, true), spread->discount(4.0, true)};
        out.addCase("spread curve on a later base", json::object(), e);
    }

    // seasonality in the constructor
    {
        const std::vector<Date> nodes = {Date(1, June, 2015), Date(1, September, 2016), Date(1, September, 2018)};
        const std::vector<Real> rates = {0.02, 0.025, 0.03};
        std::vector<Rate> factors = {1.0030, 1.0010, 1.0050, 1.0030, 1.0050, 1.0070,
                                     0.9990, 0.9990, 1.0050, 1.0030, 1.0030, 0.9970};
        const Date start(1, January, 2014);
        const auto seasonality = ext::make_shared<MultiplicativePriceSeasonality>(start, Monthly, factors);
        const auto kerkhof = ext::make_shared<KerkhofSeasonality>(start, factors);
        std::vector<Rate> moving(factors);
        moving.insert(moving.end(), factors.begin(), factors.end());
        moving[17] = 1.02;
        const auto inconsistent = ext::make_shared<MultiplicativePriceSeasonality>(start, Monthly, moving);
        const std::vector<Date> at = {Date(1, September, 2015), Date(20, February, 2016), Date(1, July, 2018)};
        const auto zero = [&](const ext::shared_ptr<Seasonality>& s) {
            InterpolatedZeroInflationCurve<Linear> c(today, nodes, rates, Monthly, act, s);
            std::vector<Real> r;
            for (const auto& d : at)
                r.push_back(c.zeroRate(d));
            return r;
        };
        const auto yoy = [&](const ext::shared_ptr<Seasonality>& s) {
            InterpolatedYoYInflationCurve<Linear> c(today, nodes, rates, Monthly, act, s);
            std::vector<Real> r;
            for (const auto& d : at)
                r.push_back(c.yoyRate(d));
            return r;
        };
        json e;
        e["zero"] = zero(seasonality);
        e["zero without"] = zero({});
        e["zero kerkhof"] = zero(kerkhof);
        e["yoy"] = yoy(seasonality);
        e["yoy kerkhof"] = error([&] { yoy(kerkhof); });
        e["zero inconsistent"] = error([&] { zero(inconsistent); });
        e["yoy inconsistent"] = error([&] { yoy(inconsistent); });
        e["piecewise zero inconsistent"] = error([&] {
            PiecewiseZeroInflationCurve<Linear>(today, nodes[0], Monthly, act, {}, inconsistent);
        });
        e["piecewise yoy inconsistent"] = error([&] {
            PiecewiseYoYInflationCurve<Linear>(today, nodes[0], 0.02, Monthly, act, {}, inconsistent);
        });
        const InterpolatedZeroInflationCurve<Linear> c(today, nodes, rates, Monthly, act);
        e["base date"] = c.baseDate().serialNumber();
        e["base rate"] = error([&] { c.baseRate(); });
        e["calendar"] = c.calendar().empty();
        e["yoy base rate"] = InterpolatedYoYInflationCurve<Linear>(today, nodes, rates, Monthly, act).baseRate();
        e["factors missing"] = error([&] { MultiplicativePriceSeasonality(start, Monthly, {}); });
        e["seven factors"] = error([&] {
            MultiplicativePriceSeasonality(start, Monthly, std::vector<Rate>(factors.begin(), factors.begin() + 7));
        });
        e["annual factors"] = error([&] { MultiplicativePriceSeasonality(start, Annual, factors); });
        e["24 kerkhof factors"] = error([&] { KerkhofSeasonality(start, moving).seasonalityFactor(at[0]); });
        out.addCase("inflation curves with a seasonality", json::object(), e);
    }
    out.write();
    return 0;
}
