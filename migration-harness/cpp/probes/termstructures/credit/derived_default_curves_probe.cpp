// migration-harness/cpp/probes/termstructures/credit/derived_default_curves_probe.cpp
// Default-probability curves that give only a hazard rate or only a default density, so that the survival probability
// comes from the numerical integration of their base class, and the bootstrap of a deterministic hazard rate on top of
// a one-factor affine model.

#include "../../common.hpp"
#include <ql/experimental/credit/interpolatedaffinehazardratecurve.hpp>
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/models/shortrate/onefactormodels/coxingersollross.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/defaultdensitystructure.hpp>
#include <ql/termstructures/credit/defaultprobabilityhelpers.hpp>
#include <ql/termstructures/credit/hazardratestructure.hpp>
#include <ql/termstructures/credit/piecewisedefaultcurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/weekendsonly.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

const Date today(16, September, 2015);

json attempt(const std::function<json()>& f) {
    try {
        return f();
    } catch (const std::exception& e) {
        return {{"error", e.what()}};
    }
}

class HazardOnly : public HazardRateStructure {
  public:
    HazardOnly() : HazardRateStructure(today, WeekendsOnly(), Actual365Fixed()) {}
    Date maxDate() const override { return Date::maxDate(); }

  protected:
    Real hazardRateImpl(Time t) const override { return 0.01 + 0.004 * t + 0.02 * std::exp(-t); }
};

class NoHazard : public HazardRateStructure {
  public:
    NoHazard() : HazardRateStructure(today, WeekendsOnly(), Actual365Fixed()) {}
    Date maxDate() const override { return Date::maxDate(); }
};

class DensityOnly : public DefaultDensityStructure {
  public:
    explicit DensityOnly(Real level)
    : DefaultDensityStructure(today, WeekendsOnly(), Actual365Fixed()), level_(level) {}
    Date maxDate() const override { return Date::maxDate(); }

  protected:
    Real defaultDensityImpl(Time t) const override { return level_ * std::exp(-0.05 * t); }

  private:
    Real level_;
};

json values(const DefaultProbabilityTermStructure& curve) {
    json result;
    for (const Time t : {0.0, 0.25, 1.0, 2.7, 5.0, 10.0, 30.0}) {
        result["survival"].push_back(curve.survivalProbability(t));
        result["density"].push_back(curve.defaultDensity(t));
        result["hazard"].push_back(curve.hazardRate(t));
    }
    return result;
}

std::vector<ext::shared_ptr<DefaultProbabilityHelper>>
helpers(std::vector<ext::shared_ptr<SimpleQuote>>& quotes) {
    const Handle<YieldTermStructure> discount(ext::make_shared<FlatForward>(0, WeekendsOnly(), 0.03, Actual365Fixed()));
    const std::vector<Real> spreads = {0.01, 0.0105, 0.012, 0.013, 0.0145};
    const std::vector<Period> tenors = {6 * Months, 1 * Years, 3 * Years, 5 * Years, 10 * Years};
    std::vector<ext::shared_ptr<DefaultProbabilityHelper>> result;
    for (Size i = 0; i < spreads.size(); ++i) {
        quotes.push_back(ext::make_shared<SimpleQuote>(spreads[i]));
        result.push_back(ext::make_shared<SpreadCdsHelper>(Handle<Quote>(quotes[i]), tenors[i], 0, WeekendsOnly(),
                                                           Quarterly, Following, DateGeneration::CDS2015, Actual360(),
                                                           0.4, discount));
    }
    return result;
}

template <class Curve>
json describe(const Curve& curve) {
    return attempt([&]() {
        json result;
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
            result["conditional"].push_back(curve.conditionalSurvivalProbability(t, t + 1.5, 0.02, true));
        }
        result["conditional by date"] =
            curve.conditionalSurvivalProbability(today + 365, today + 730, 0.02);
        return result;
    });
}

template <class Interpolator>
void affine(ReferenceWriter& out, const std::string& name, const ext::shared_ptr<OneFactorAffineModel>& model) {
    std::vector<ext::shared_ptr<SimpleQuote>> quotes;
    const auto instruments = helpers(quotes);
    const PiecewiseDefaultCurve<AffineHazardRate, Interpolator> curve(today, instruments, Actual365Fixed(), model);
    json expected;
    expected["before"] = describe(curve);
    for (const auto& instrument : instruments)
        expected["errors"].push_back(attempt([&] { return instrument->quoteError(); }));
    quotes[2]->setValue(0.0123);
    expected["requoted"] = describe(curve);
    expected["past"] = attempt([&] { return curve.conditionalSurvivalProbability(2.0, 1.0, 0.02, true); });
    expected["after the last date"] = attempt([&] { return curve.conditionalSurvivalProbability(1.0, 30.0, 0.02); });
    out.addCase(name, json::object(), expected);
}

}

int main() {
    ReferenceWriter out("termstructures/credit/derived_default_curves", QL_VERSION, "derived_default_curves_probe");
    Settings::instance().evaluationDate() = today;

    out.addCase("hazard rate only", json::object(), values(HazardOnly()));
    out.addCase("density only", json::object(), values(DensityOnly(0.02)));
    out.addCase("density above one", json::object(), values(DensityOnly(0.6)));
    out.addCase("no hazard rate", json::object(), attempt([] { return NoHazard().survivalProbability(1.0); }));

    affine<BackwardFlat>(out, "cox-ingersoll-ross, backward flat",
                         ext::make_shared<CoxIngersollRoss>(0.002, 0.003, 0.4, 0.02));
    affine<Linear>(out, "cox-ingersoll-ross, linear", ext::make_shared<CoxIngersollRoss>(0.002, 0.003, 0.4, 0.02));
    affine<BackwardFlat>(out, "vasicek, backward flat", ext::make_shared<Vasicek>(0.05, 0.3, 0.004, 0.002));
    affine<BackwardFlat>(out, "more than the market", ext::make_shared<CoxIngersollRoss>(0.2, 0.3, 0.4, 0.02));
    out.write();
    return 0;
}
