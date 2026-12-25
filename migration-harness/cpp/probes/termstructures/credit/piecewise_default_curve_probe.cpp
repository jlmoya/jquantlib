// migration-harness/cpp/probes/termstructures/credit/piecewise_default_curve_probe.cpp
// PiecewiseDefaultCurve: its constructors with a reference date and with settlement days, with and without jumps, what
// it does when a quote, a jump or the evaluation date changes, and the options and failures of its bootstrap.

#include "../../common.hpp"
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/cubicinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/defaultprobabilityhelpers.hpp>
#include <ql/termstructures/credit/piecewisedefaultcurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/weekendsonly.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {

const Date today(17, June, 2026);

class Flag : public Observer {
  public:
    bool up = false;
    void update() override { up = true; }
};

struct Market {
    std::vector<ext::shared_ptr<SimpleQuote>> quotes;
    std::vector<ext::shared_ptr<DefaultProbabilityHelper>> helpers;

    explicit Market(const std::vector<Real>& spreads = {0.01, 0.0105, 0.012, 0.013, 0.0145},
                    const std::vector<Period>& tenors = {6 * Months, 1 * Years, 3 * Years, 5 * Years, 10 * Years}) {
        const Handle<YieldTermStructure> discount(
            ext::make_shared<FlatForward>(0, WeekendsOnly(), 0.03, Actual365Fixed()));
        for (Size i = 0; i < spreads.size(); ++i) {
            quotes.push_back(ext::make_shared<SimpleQuote>(spreads[i]));
            helpers.push_back(ext::make_shared<SpreadCdsHelper>(Handle<Quote>(quotes[i]), tenors[i], 0, WeekendsOnly(),
                                                                Quarterly, Following, DateGeneration::CDS2015,
                                                                Actual360(), 0.4, discount));
        }
    }
};

struct Jumps {
    std::vector<ext::shared_ptr<SimpleQuote>> quotes;
    std::vector<Handle<Quote>> handles;

    explicit Jumps(const std::vector<Real>& values) {
        for (const Real value : values) {
            quotes.push_back(ext::make_shared<SimpleQuote>(value));
            handles.emplace_back(quotes.back());
        }
    }
};

json attempt(const std::function<json()>& f) {
    try {
        return f();
    } catch (const std::exception& e) {
        const std::string message = e.what();
        return {{"error", message.substr(message.rfind('\n') + 1)}};
    }
}

template <class Curve>
json describe(const Curve& curve) {
    return attempt([&]() {
        json result;
        result["reference_date"] = curve.referenceDate().serialNumber();
        result["max_date"] = curve.maxDate().serialNumber();
        for (const auto& node : curve.nodes()) {
            result["dates"].push_back(node.first.serialNumber());
            result["data"].push_back(node.second);
        }
        result["times"] = curve.times();
        for (const Time t : {0.0, 0.3, 1.0, 2.2, 5.0, 12.0}) {
            result["survival"].push_back(curve.survivalProbability(t, true));
            result["density"].push_back(curve.defaultDensity(t, true));
            result["hazard"].push_back(curve.hazardRate(t, true));
        }
        for (const Date& d : curve.jumpDates())
            result["jump_dates"].push_back(d.serialNumber());
        for (const Time t : curve.jumpTimes())
            result["jump_times"].push_back(t);
        return result;
    });
}

template <class Traits, class Interpolator>
void curves(jqml_harness::ReferenceWriter& out, const std::string& name) {
    typedef PiecewiseDefaultCurve<Traits, Interpolator> Curve;
    Settings::instance().evaluationDate() = today;
    {
        const Market market;
        const auto curve = ext::make_shared<Curve>(today, market.helpers, Actual365Fixed());
        json expected;
        expected["before"] = describe(*curve);
        Flag flag;
        flag.registerWith(curve);
        market.quotes[2]->setValue(0.0123);
        expected["notified"] = flag.up;
        expected["requoted"] = describe(*curve);
        out.addCase("reference_date_" + name, json::object(), expected);
    }
    {
        const Market market;
        const Jumps jumps({0.9995, 0.999});
        const auto curve =
            ext::make_shared<Curve>(2, WeekendsOnly(), market.helpers, Actual365Fixed(), jumps.handles);
        json expected;
        expected["before"] = describe(*curve);
        Flag flag;
        flag.registerWith(curve);
        Settings::instance().evaluationDate() = Date(5, January, 2027);
        expected["notified"] = flag.up;
        expected["moved"] = describe(*curve);
        out.addCase("settlement_days_" + name, json::object(), expected);
        Settings::instance().evaluationDate() = today;
    }
    {
        const Market market;
        const Jumps jumps({0.999, 0.998});
        const auto curve = ext::make_shared<Curve>(today, market.helpers, Actual365Fixed(), jumps.handles,
                                                   std::vector<Date>{Date(1, September, 2026), Date(1, June, 2028)});
        json expected;
        expected["before"] = describe(*curve);
        Flag flag;
        flag.registerWith(curve);
        jumps.quotes[0]->setValue(0.9995);
        expected["notified"] = flag.up;
        expected["jumped"] = describe(*curve);
        out.addCase("jumps_" + name, json::object(), expected);
    }
}

} // namespace

int main() {
    jqml_harness::ReferenceWriter out("termstructures/credit/piecewise_default_curve", QL_VERSION,
                                      "termstructures/credit/piecewise_default_curve_probe.cpp");
    curves<HazardRate, BackwardFlat>(out, "hazard_backward_flat");
    curves<HazardRate, Linear>(out, "hazard_linear");
    curves<HazardRate, Cubic>(out, "hazard_cubic");
    curves<SurvivalProbability, LogLinear>(out, "survival_log_linear");
    curves<SurvivalProbability, Linear>(out, "survival_linear");
    curves<DefaultDensity, BackwardFlat>(out, "density_backward_flat");
    curves<DefaultDensity, Linear>(out, "density_linear");

    typedef PiecewiseDefaultCurve<HazardRate, BackwardFlat> Flat;
    typedef PiecewiseDefaultCurve<HazardRate, Cubic> Smooth;
    typedef PiecewiseDefaultCurve<SurvivalProbability, LogLinear> Survival;
    const DayCounter dc = Actual365Fixed();
    {
        const Market market({0.01, 0.0101, 0.0103, 0.0104, 0.0106});
        const Cubic spline(CubicInterpolation::Spline, false, CubicInterpolation::SecondDerivative, 0.0,
                           CubicInterpolation::SecondDerivative, 0.0);
        json expected;
        expected["reference_date"] = describe(Smooth(today, market.helpers, dc, spline));
        expected["settlement_days"] = describe(Smooth(1, WeekendsOnly(), market.helpers, dc, spline));
        expected["accuracy"] =
            describe(Smooth(today, market.helpers, dc, spline, Smooth::bootstrap_type(1e-5)));
        expected["accuracy_settlement_days"] = describe(
            Smooth(1, WeekendsOnly(), market.helpers, dc, spline, Smooth::bootstrap_type(1e-5)));
        out.addCase("interpolator", json::object(), expected);
    }
    {
        const Market market;
        json expected;
        expected["accuracy"] = describe(Flat(today, market.helpers, dc, Flat::bootstrap_type(1e-4)));
        expected["bounds"] =
            describe(Flat(today, market.helpers, dc, Flat::bootstrap_type(Null<Real>(), 0.002, 0.1)));
        expected["bounds_too_narrow"] =
            describe(Flat(today, market.helpers, dc, Flat::bootstrap_type(Null<Real>(), 0.002, 0.015)));
        expected["bounds_extended"] = describe(
            Flat(today, market.helpers, dc, Flat::bootstrap_type(Null<Real>(), 0.002, 0.015, 4, 1.5, 1.2)));
        expected["bounds_fallback"] = describe(Flat(
            today, market.helpers, dc,
            Flat::bootstrap_type(Null<Real>(), 0.002, 0.015, 2, 1.1, 1.2, true, 7)));
        expected["settlement_days"] =
            describe(Flat(3, WeekendsOnly(), market.helpers, dc, Flat::bootstrap_type(1e-4)));
        expected["few_evaluations"] = describe(
            Flat(today, market.helpers, dc,
                 Flat::bootstrap_type(Null<Real>(), Null<Real>(), Null<Real>(), 1, 2.0, 2.0, false, 10, 4)));
        expected["max_factor"] = attempt([&]() {
            return describe(Flat(today, market.helpers, dc,
                                 Flat::bootstrap_type(Null<Real>(), Null<Real>(), Null<Real>(), 2, 0.5)));
        });
        expected["min_factor"] = attempt([&]() {
            return describe(Flat(today, market.helpers, dc,
                                 Flat::bootstrap_type(Null<Real>(), Null<Real>(), Null<Real>(), 2, 2.0, 0.5)));
        });
        // Not reached within the iterations: the loop needs a global interpolator.
        expected["no_convergence"] = describe(
            Smooth(today, market.helpers, dc, Smooth::bootstrap_type(1e-300)));
        expected["no_convergence_fallback"] = describe(
            Smooth(today, market.helpers, dc,
                   Smooth::bootstrap_type(1e-300, Null<Real>(), Null<Real>(), 1, 2.0, 2.0, true)));
        out.addCase("bootstrap", json::object(), expected);
    }
    {
        json expected;
        expected["no_helpers"] = attempt([&]() {
            return describe(Flat(today, std::vector<ext::shared_ptr<Flat::traits_type::helper>>(), dc));
        });
        const Market market;
        expected["one_expired"] = describe(
            Flat(Date(22, June, 2026), Market({0.01, 0.012, 0.014}, {0 * Months, 1 * Years, 5 * Years}).helpers, dc));
        expected["all_expired"] = describe(Flat(Date(4, January, 2047), market.helpers, dc));
        expected["same_pillar"] =
            describe(Flat(today, Market({0.01, 0.02, 0.03}, {1 * Years, 3 * Years, 3 * Years}).helpers, dc));
        expected["not_sorted"] =
            describe(Flat(today, Market({0.02, 0.01}, {3 * Years, 1 * Years}).helpers, dc));
        const Market invalid;
        invalid.quotes[1]->reset();
        expected["invalid_quote"] = describe(Flat(today, invalid.helpers, dc));
        const Market impossible({0.005, 0.0001}, {5 * Years, 6 * Years});
        expected["negative_hazard"] = describe(Flat(today, impossible.helpers, dc));
        expected["negative_hazard_survival"] = describe(Survival(today, impossible.helpers, dc));
        const Jumps jumps({0.999, 0.999});
        expected["jump_dates"] = attempt([&]() {
            return describe(Flat(today, market.helpers, dc, jumps.handles, {Date(1, September, 2026)}));
        });
        jumps.quotes[1]->setValue(1.01);
        expected["jump_value"] = describe(Flat(today, market.helpers, dc, jumps.handles));
        jumps.quotes[1]->reset();
        expected["jump_quote"] = describe(Flat(today, market.helpers, dc, jumps.handles));
        out.addCase("refused", json::object(), expected);
    }
    {
        // After a failure, and after a quote made the last solution a bad guess.
        const Market market;
        const Flat curve(today, market.helpers, dc);
        json expected;
        market.quotes[0]->reset();
        expected["invalid"] = describe(curve);
        market.quotes[0]->setValue(0.01);
        expected["valid"] = describe(curve);
        market.quotes[0]->setValue(0.05);
        market.quotes[1]->setValue(0.05);
        market.quotes[2]->setValue(0.05);
        market.quotes[3]->setValue(0.05);
        market.quotes[4]->setValue(0.05);
        expected["bad_guess"] = describe(curve);
        out.addCase("recovers", json::object(), expected);
    }
    {
        const Market market;
        Flat curve(today, market.helpers, dc);
        json expected;
        expected["before"] = describe(curve);
        curve.freeze();
        market.quotes[4]->setValue(0.0135);
        expected["frozen"] = describe(curve);
        curve.recalculate();
        expected["recalculated"] = describe(curve);
        market.quotes[4]->setValue(0.0155);
        expected["still_frozen"] = describe(curve);
        curve.unfreeze();
        expected["unfrozen"] = describe(curve);
        out.addCase("frozen", json::object(), expected);
    }
    out.write();
    return 0;
}
