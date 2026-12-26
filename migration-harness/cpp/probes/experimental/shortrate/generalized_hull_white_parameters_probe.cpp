// migration-harness/cpp/probes/experimental/shortrate/generalized_hull_white_parameters_probe.cpp
// The parameters of the generalized Hull-White model, constant and interpolated in several ways, before and after they
// are changed, its short-rate tree with and without a transformation of the rate, and the linear interpolation that is
// flat outside of its points.

#include "../../common.hpp"
#include <ql/discretizedasset.hpp>
#include <ql/experimental/shortrate/generalizedhullwhite.hpp>
#include <ql/math/interpolations/backwardflatinterpolation.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

const Date today(16, September, 2015);

json numbers(GeneralizedHullWhite& model) {
    json result;
    const Array params = model.params();
    result["params"] = std::vector<Real>(params.begin(), params.end());
    result["fixed reversion"] = model.fixedReversion();
    result["a"] = model.a();
    result["sigma"] = model.sigma();
    for (const Time t : {0.0, 0.5, 1.0, 1.7, 3.0, 8.0}) {
        result["speed"].push_back(model.speed()(t));
        result["vol"].push_back(model.vol()(t));
    }
    result["discount bond"] = {model.discountBond(0.0, 3.0, 0.03), model.discountBond(1.0, 5.0, 0.03)};
    result["call"] = model.discountBondOption(Option::Call, 0.9, 1.0, 4.0);
    result["put"] = model.discountBondOption(Option::Put, 0.9, 1.0, 4.0);
    const auto dynamics = model.HWdynamics();
    result["short rate"] = dynamics->shortRate(2.0, 0.01);
    result["variable"] = dynamics->variable(2.0, 0.05);
    const auto lattice = model.tree(TimeGrid(4.0, 16));
    DiscretizedDiscountBond bond;
    bond.initialize(lattice, 4.0);
    bond.rollback(1.0);
    result["on the tree"] = std::vector<Real>(bond.values().begin(), bond.values().end());
    bond.rollback(0.0);
    result["at the root"] = bond.values()[0];
    return result;
}

void changed(ReferenceWriter& out, const std::string& name, GeneralizedHullWhite& model) {
    json expected;
    expected["before"] = numbers(model);
    Array params = model.params();
    for (Size i = 0; i < params.size(); ++i)
        params[i] *= 1.5 + 0.1 * Real(i);
    model.setParams(params);
    expected["after"] = numbers(model);
    out.addCase(name, json::object(), expected);
}

json values(const Interpolation& i) {
    json result;
    for (const Real x : {-1.0, 0.0, 0.4, 1.0, 2.5, 4.0, 6.0}) {
        result["value"].push_back(i(x, true));
        result["derivative"].push_back(i.derivative(x, true));
        result["second derivative"].push_back(i.secondDerivative(x, true));
        result["primitive"].push_back(i.primitive(x, true));
    }
    return result;
}

}

int main() {
    ReferenceWriter out("experimental/shortrate/generalized_hull_white_parameters", QL_VERSION,
                        "generalized_hull_white_parameters_probe");
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.04, Actual365Fixed()));
    const std::vector<Date> one = {today}, three = {today, today + 365, today + 1095}, two = {today, today + 730};
    const std::vector<Real> speed = {0.05, 0.08, 0.06}, vol = {0.01, 0.014}, volOfLog = {0.2, 0.25};

    GeneralizedHullWhite constant(curve, 0.05, 0.01), byDefault(curve);
    changed(out, "constant", constant);
    changed(out, "default", byDefault);
    GeneralizedHullWhite single(curve, one, one, {0.05}, {0.01});
    changed(out, "one date", single);
    GeneralizedHullWhite linearFlat(curve, three, two, speed, vol);
    changed(out, "linear flat", linearFlat);
    GeneralizedHullWhite traits(curve, three, two, speed, vol, BackwardFlat(), Linear());
    changed(out, "backward flat and linear", traits);
    const std::function<Real(Real)> log = [](Real x) { return std::log(x); };
    const std::function<Real(Real)> exp = [](Real x) { return std::exp(x); };
    GeneralizedHullWhite lognormal(curve, three, two, speed, volOfLog, log, exp);
    changed(out, "lognormal", lognormal);
    GeneralizedHullWhite lognormalTraits(curve, three, two, speed, volOfLog, LinearFlat(), BackwardFlat(), log, exp);
    changed(out, "lognormal with traits", lognormalTraits);

    json refused;
    const auto text = [](const std::function<void()>& f) -> json {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "accepted";
    };
    refused["dynamics"] = text([&] { constant.dynamics(); });
    refused["speeds"] = text([&] { GeneralizedHullWhite(curve, three, two, {0.05}, vol); });
    refused["volatilities"] = text([&] { GeneralizedHullWhite(curve, three, two, speed, {0.01}); });
    out.addCase("refused", json::object(), refused);

    const std::vector<Real> x = {0.0, 1.0, 4.0}, y = {2.0, 3.0, 1.5}, x1 = {1.0}, y1 = {0.7};
    json interpolation;
    interpolation["three points"] = values(LinearFlatInterpolation(x.begin(), x.end(), y.begin()));
    interpolation["factory"] = values(LinearFlat().interpolate(x.begin(), x.end(), y.begin()));
    const LinearFlatInterpolation point(x1.begin(), x1.end(), y1.begin());
    for (const Real at : {0.0, 1.0, 3.0})
        interpolation["one point"].push_back(point(at, true));
    interpolation["outside"] = text([&] { LinearFlatInterpolation(x.begin(), x.end(), y.begin())(5.0); });
    interpolation["no point"] = text([&] { LinearFlatInterpolation(x.begin(), x.begin(), y.begin()); });
    interpolation["required points"] = Size(LinearFlat::requiredPoints);
    interpolation["global"] = bool(LinearFlat::global);
    out.addCase("linear flat interpolation", json::object(), interpolation);
    out.write();
    return 0;
}
