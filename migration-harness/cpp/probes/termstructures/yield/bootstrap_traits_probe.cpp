// migration-harness/cpp/probes/termstructures/yield/bootstrap_traits_probe.cpp
// Reference values for what GlobalBootstrap asks of the traits of yield and inflation curves: a guess for the whole
// curve, whether it still has to be transformed, and the transforms, where there are any.

#include <ql/version.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/inflation/inflationtraits.hpp>
#include <ql/termstructures/yield/bootstraptraits.hpp>
#include <ql/termstructures/yield/discountcurve.hpp>
#include <ql/termstructures/yield/forwardcurve.hpp>
#include <ql/termstructures/yield/interpolatedsimplezerocurve.hpp>
#include <ql/termstructures/yield/spreadbootstraptraits.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <string>
#include <type_traits>
#include <vector>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Date today(16, September, 2015);

    template <class Traits, class Curve, class = void>
    struct HasTransforms : std::false_type {};
    template <class Traits, class Curve>
    struct HasTransforms<Traits,
                         Curve,
                         std::void_t<decltype(Traits::transformDirect(Real(), Size(), (const Curve*)nullptr))>>
    : std::true_type {};

    std::vector<Real> values(const Array& a) {
        return {a.begin(), a.end()};
    }

    // x: values of the unconstrained variable; y: values of the curve
    template <class Traits, class Curve>
    void add(ReferenceWriter& out, const std::string& name, const Curve& curve, const std::vector<Real>& y) {
        const Curve* c = &curve;
        const std::vector<Real> x = {-0.35, 0.0, 0.02, 1.5};
        const std::pair<Array, bool> valid = Traits::globalGuess(c, true);
        const std::pair<Array, bool> invalid = Traits::globalGuess(c, false);
        json expected = json{{"valid", values(valid.first)},
                             {"valid_needs_transform", valid.second},
                             {"invalid", values(invalid.first)},
                             {"invalid_needs_transform", invalid.second},
                             {"has_transforms", HasTransforms<Traits, Curve>::value}};
        if constexpr (HasTransforms<Traits, Curve>::value) {
            json direct = json::array(), inverse = json::array();
            for (Size i = 1; i < c->times().size(); ++i) {
                std::vector<Real> d, v;
                for (const Real value : x)
                    d.push_back(Traits::transformDirect(value, i, c));
                for (const Real value : y)
                    v.push_back(Traits::transformInverse(value, i, c));
                direct.push_back(d);
                inverse.push_back(v);
            }
            expected["direct"] = direct;
            expected["inverse"] = inverse;
        }
        out.addCase(name, json{{"times", c->times()}, {"data", c->data()}, {"x", x}, {"y", y}}, expected);
    }
}

int main() {
    ReferenceWriter out("termstructures/yield/bootstrap_traits", QL_VERSION, "bootstrap_traits_probe");
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const std::vector<Date> dates = {today,           today + 6 * Months, today + 1 * Years,
                                     today + 2 * Years, today + 5 * Years,  today + 10 * Years};
    const std::vector<Real> discounts = {1.0, 0.985, 0.968, 0.930, 0.815, 0.640};
    const std::vector<Rate> rates = {0.030, 0.031, -0.005, 0.035, 0.0405, 0.0446};

    const InterpolatedDiscountCurve<LogLinear> discount(dates, discounts, dc, TARGET());
    add<Discount>(out, "discount", discount, {0.5, 0.87, 1.0, 1.02});
    add<detail::SpreadTraits<Discount>>(out, "spread_discount", discount, {0.5, 0.87, 1.0, 1.02});
    add<ZeroYield>(out, "zero_yield", InterpolatedZeroCurve<Linear>(dates, rates, dc, TARGET()), {});
    add<ForwardRate>(out, "forward_rate", InterpolatedForwardCurve<Linear>(dates, rates, dc, TARGET()), {});
    add<SimpleZeroYield>(out, "simple_zero_yield", InterpolatedSimpleZeroCurve<Linear>(dates, rates, dc, TARGET()),
                         {-0.05, 0.0, 0.05, 1.0});
    add<ZeroInflationTraits>(out, "zero_inflation",
                             InterpolatedZeroInflationCurve<Linear>(today, dates, rates, Monthly, dc), {});
    add<YoYInflationTraits>(out, "yoy_inflation",
                            InterpolatedYoYInflationCurve<Linear>(today, dates, rates, Monthly, dc), {});
    out.write();
    return 0;
}
