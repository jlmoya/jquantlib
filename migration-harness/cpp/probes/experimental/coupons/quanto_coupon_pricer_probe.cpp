// migration-harness/cpp/probes/experimental/coupons/quanto_coupon_pricer_probe.cpp
// Ibor coupons with a quanto adjustment: lognormal, shifted and normal volatilities, a fixing in the future, in arrears
// and already known, with cap and floor; and the fixing given by the caller, also when it is not a number.

#include <ql/version.hpp>
#include <ql/cashflows/capflooredcoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/experimental/coupons/quantocouponpricer.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/volatility/optionlet/constantoptionletvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include <limits>
#include <tuple>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json value(const std::function<Real()>& f) {
        try {
            const Real x = f();
            return std::isnan(x) ? json("nan") : json(x);
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    class Pricer : public BlackIborQuantoCouponPricer {
      public:
        using BlackIborQuantoCouponPricer::BlackIborQuantoCouponPricer;
        using BlackIborQuantoCouponPricer::adjustedFixing;
    };
}

int main() {
    ReferenceWriter out("experimental/coupons/quanto_coupon_pricer", QL_VERSION, "quanto_coupon_pricer_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto index = ext::make_shared<Euribor6M>(curve);
    index->addFixing(Date(1, September, 2015), 0.031);
    const Handle<BlackVolTermStructure> fxVol(
        ext::make_shared<BlackConstantVol>(today, TARGET(), 0.15, Actual365Fixed()));

    const std::vector<std::tuple<std::string, VolatilityType, Real, Real>> volatilities = {
        {"lognormal", ShiftedLognormal, 0.25, 0.0}, {"shifted", ShiftedLognormal, 0.2, 0.02}, {"normal", Normal, 0.008, 0.0}};
    for (const auto& [name, type, volatility, shift] : volatilities) {
        const Handle<OptionletVolatilityStructure> capletVol(ext::make_shared<ConstantOptionletVolatility>(
            today, TARGET(), Following, volatility, Actual365Fixed(), type, shift));
        const auto correlation = ext::make_shared<SimpleQuote>(0.4);
        const auto pricer = ext::make_shared<Pricer>(fxVol, Handle<Quote>(correlation), capletVol);
        json results;
        const auto coupon = [&](const std::string& what, const Date& start, bool inArrears) {
            const Date end = TARGET().advance(start, 6 * Months, ModifiedFollowing);
            const auto plain = ext::make_shared<IborCoupon>(end, 100.0, start, end, 2, index, 1.2, 0.001, Date(),
                                                            Date(), Actual360(), inArrears);
            const auto collared = ext::make_shared<CappedFlooredIborCoupon>(end, 100.0, start, end, 2, index, 1.2,
                                                                            0.001, 0.045, 0.025, Date(), Date(),
                                                                            Actual360(), inArrears);
            plain->setPricer(pricer);
            collared->setPricer(pricer);
            results[what + ", rate"] = value([&] { return plain->rate(); });
            results[what + ", collared rate"] = value([&] { return collared->rate(); });
            pricer->initialize(*plain);
            results[what + ", adjusted fixing"] = value([&] { return pricer->adjustedFixing(); });
            results[what + ", adjusted fixing of 0.05"] = value([&] { return pricer->adjustedFixing(0.05); });
            results[what + ", adjusted fixing of nan"] =
                value([&] { return pricer->adjustedFixing(std::numeric_limits<Real>::quiet_NaN()); });
        };
        coupon("future", Date(20, September, 2017), false);
        coupon("in arrears", Date(20, September, 2017), true);
        coupon("fixed", Date(3, September, 2015), false);
        correlation->setValue(-0.3);
        coupon("other correlation", Date(20, September, 2017), false);
        out.addCase(name, json::object(), results);
    }
    out.write();
    return 0;
}
