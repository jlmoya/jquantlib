// migration-harness/cpp/probes/cashflows/cpi_coupon_volatility_probe.cpp
// Caplets and floorlets of a CPI coupon whose fixing is not known yet: what a pricer with a volatility surface gives to
// optionletPriceImp, and the errors without one.

#include <ql/version.hpp>
#include <ql/cashflows/cpicoupon.hpp>
#include <ql/cashflows/cpicouponpricer.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/inflation/interpolatedzeroinflationcurve.hpp>
#include <ql/termstructures/volatility/inflation/constantcpivolatility.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class Pricer : public CPICouponPricer {
      public:
        using CPICouponPricer::CPICouponPricer;
        mutable json arguments;
        int updates = 0;
        void update() override { ++updates; CPICouponPricer::update(); }
      protected:
        Real optionletPriceImp(Option::Type type, Real strike, Real forward, Real stdDev) const override {
            arguments = {type == Option::Call ? 1 : -1, strike, forward, stdDev};
            return forward + stdDev;
        }
    };
    template <class F> std::string error(const F& f) {
        try { f(); } catch (const std::exception& e) { return e.what(); }
        return "";
    }
}

int main() {
    ReferenceWriter out("cashflows/cpi_coupon_volatility", QL_VERSION, "cpi_coupon_volatility_probe");
    const Date today(13, August, 2007);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const auto zero = ext::make_shared<InterpolatedZeroInflationCurve<Linear>>(
        today, std::vector<Date>{Date(1, May, 2007), Date(13, August, 2017)}, std::vector<Rate>{0.025, 0.035}, Monthly, dc);
    const auto rpi = ext::make_shared<UKRPI>(Handle<ZeroInflationTermStructure>(zero));
    rpi->addFixing(Date(1, May, 2007), 206.2);
    rpi->addFixing(Date(1, June, 2007), 207.3);
    const Handle<YieldTermStructure> nominal(ext::make_shared<FlatForward>(today, 0.05, dc));
    const auto vol = ext::make_shared<SimpleQuote>(0.03);
    const Handle<CPIVolatilitySurface> surface(ext::make_shared<ConstantCPIVolatility>(
        Handle<Quote>(vol), 0, UnitedKingdom(), ModifiedFollowing, dc, 3 * Months, Monthly, false));
    const CPICoupon coupon(200.0, Date(15, August, 2010), 1000.0, Date(13, August, 2009), Date(13, August, 2010), rpi, 3 * Months, CPI::Flat,
                           dc, 0.02);
    json j;
    Pricer p(surface, nominal);
    p.initialize(coupon);
    j["caplet rate"] = p.capletRate(1.05);
    j["caplet arguments"] = p.arguments;
    j["floorlet rate"] = p.floorletRate(1.01);
    j["floorlet arguments"] = p.arguments;
    j["caplet price"] = p.capletPrice(1.05);
    j["floorlet price"] = p.floorletPrice(1.01);
    vol->setValue(0.04);
    p.capletRate(1.05);
    j["arguments after a change"] = p.arguments;

    Pricer without(nominal);
    without.initialize(coupon);
    j["empty at first"] = without.capletVolatility().empty();
    j["no volatility"] = error([&] { without.capletRate(1.05); });
    j["empty volatility"] = error([&] { without.setCapletVolatility(Handle<CPIVolatilitySurface>()); });
    without.setCapletVolatility(surface);
    j["empty after setting"] = without.capletVolatility().empty();
    j["caplet rate after setting"] = without.capletRate(1.05);

    // both ways of giving the volatility observe the handle
    RelinkableHandle<CPIVolatilitySurface> link;
    Pricer linked(link, nominal);
    link.linkTo(*surface);
    j["updates of a linked one"] = linked.updates;
    Pricer later(nominal);
    later.setCapletVolatility(link);
    link.linkTo(ext::make_shared<ConstantCPIVolatility>(Handle<Quote>(vol), 0, UnitedKingdom(), ModifiedFollowing, dc, 3 * Months, Monthly, false));
    j["updates of one set later"] = later.updates;

    Pricer rates(surface);
    rates.initialize(coupon);
    j["rate without discount"] = rates.capletRate(1.05);
    j["price without discount"] = error([&] { rates.capletPrice(1.05); });

    CPICouponPricer base(surface, nominal);
    base.initialize(coupon);
    j["base pricer"] = error([&] { base.capletRate(1.05); });
    out.addCase("CPI coupon", json::object(), j);
    out.write();
    return 0;
}
