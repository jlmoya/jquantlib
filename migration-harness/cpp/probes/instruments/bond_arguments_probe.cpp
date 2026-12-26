// migration-harness/cpp/probes/instruments/bond_arguments_probe.cpp
// The last arguments of the bond constructors (ex-coupon period, payment lag, first-period day counter), and the
// payment calendar and delay of the equity total return swap.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/indexes/equityindex.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/instruments/bonds/amortizingfixedratebond.hpp>
#include <ql/instruments/bonds/amortizingfloatingratebond.hpp>
#include <ql/instruments/bonds/cpibond.hpp>
#include <ql/instruments/bonds/fixedratebond.hpp>
#include <ql/instruments/bonds/floatingratebond.hpp>
#include <ql/instruments/equitytotalreturnswap.hpp>
#include <ql/pricingengines/bond/discountingbondengine.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json flows(const Leg& leg) {
        json result = json::array();
        for (const auto& c : leg)
            result.push_back({{"date", c->date().serialNumber()},
                              {"amount", c->amount()},
                              {"ex", c->exCouponDate().serialNumber()}});
        return result;
    }
}

int main() {
    ReferenceWriter out("instruments/bond_arguments", QL_VERSION, "bond_arguments_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    const auto euribor = ext::make_shared<Euribor6M>(curve);
    euribor->addFixing(Date(11, March, 2015), 0.012);
    euribor->addFixing(Date(12, March, 2015), 0.013);
    euribor->addFixing(Date(11, September, 2015), 0.014);
    euribor->addFixing(Date(10, September, 2015), 0.015);
    euribor->addFixing(Date(12, January, 2015), 0.016);
    euribor->addFixing(Date(13, January, 2015), 0.017);
    const DayCounter thirty = Thirty360(Thirty360::BondBasis);
    const Schedule schedule(Date(15, January, 2015), Date(15, March, 2017), 6 * Months, TARGET(), Unadjusted,
                            Unadjusted, DateGeneration::Backward, false); // the first period is short
    const auto engine = ext::make_shared<DiscountingBondEngine>(curve);
    const std::vector<Real> notionals = {100.0, 80.0, 90.0, 60.0, 30.0}, redemptions = {100.0, 101.0, 102.0};

    const auto add = [&](const std::string& name, const ext::shared_ptr<Bond>& bond) {
        bond->setPricingEngine(engine);
        json accrued = json::array(), notional = json::array();
        for (const Date& d : {Date(1, March, 2015), Date(10, March, 2015), Date(9, September, 2015),
                              Date(18, September, 2015), Date(8, March, 2017)}) {
            accrued.push_back(bond->accruedAmount(d));
            notional.push_back(bond->notional(d));
        }
        out.addCase(name, json::object(),
                    {{"flows", flows(bond->cashflows())},
                     {"accrued", accrued},
                     {"notional", notional},
                     {"NPV", bond->NPV()},
                     {"clean price", bond->cleanPrice()},
                     {"settlement", bond->settlementDate().serialNumber()}});
    };
    const std::vector<Rate> coupons = {0.04, 0.05};
    add("fixed/first period",
        ext::make_shared<FixedRateBond>(2, 100.0, schedule, coupons, thirty, Following, 100.0, Date(), Calendar(),
                                        Period(), Calendar(), Unadjusted, false, Actual360()));
    add("fixed/all", ext::make_shared<FixedRateBond>(
                         2, 100.0, schedule, coupons, thirty, ModifiedFollowing, 101.0, Date(15, January, 2015),
                         UnitedStates(UnitedStates::GovernmentBond), 7 * Days, NullCalendar(), Preceding, false,
                         Actual365Fixed()));
    const std::vector<Real> gearings = {1.0, 0.9};
    const std::vector<Spread> spreads = {0.001, 0.002};
    add("floating/ex-coupon",
        ext::make_shared<FloatingRateBond>(2, 100.0, schedule, euribor, Actual360(), Following, 2, gearings, spreads,
                                           std::vector<Rate>(), std::vector<Rate>(), false, 100.0, Date(), 1 * Weeks,
                                           TARGET(), Preceding, false));
    add("floating/fixing convention",
        ext::make_shared<FloatingRateBond>(2, 100.0, schedule, euribor, Actual360(), Following, 3, gearings, spreads,
                                           std::vector<Rate>(), std::vector<Rate>(), false, 100.0, Date(), Period(),
                                           Calendar(), Unadjusted, false, Following));
    add("amortizing fixed/lag",
        ext::make_shared<AmortizingFixedRateBond>(2, notionals, schedule, coupons, thirty, Following, Date(), Period(),
                                                  Calendar(), Unadjusted, false, std::vector<Real>{100.0}, 2));
    add("amortizing fixed/all", ext::make_shared<AmortizingFixedRateBond>(
                                    2, notionals, schedule, coupons, thirty, ModifiedFollowing,
                                    Date(15, January, 2015), 7 * Days, TARGET(), Unadjusted, false, redemptions, 1));
    add("amortizing fixed/issue", ext::make_shared<AmortizingFixedRateBond>(2, notionals, schedule, coupons, thirty,
                                                                          Following, Date(20, January, 2015)));
    add("amortizing floating/plain",
        ext::make_shared<AmortizingFloatingRateBond>(2, notionals, schedule, euribor, Actual360()));
    add("amortizing floating/issue",
        ext::make_shared<AmortizingFloatingRateBond>(2, notionals, schedule, euribor, Actual360(), Following, 2,
                                                     gearings, spreads, std::vector<Rate>(), std::vector<Rate>(),
                                                     false, Date(20, January, 2015)));
    add("amortizing floating/all",
        ext::make_shared<AmortizingFloatingRateBond>(
            2, notionals, schedule, euribor, Actual360(), ModifiedFollowing, 2, gearings, spreads,
            std::vector<Rate>(), std::vector<Rate>(), false, Date(15, January, 2015), 7 * Days, TARGET(), Unadjusted,
            false, redemptions, 3));

    // an inflation bond whose fixings are all known, with a short first period
    const auto rpi = ext::make_shared<UKRPI>();
    for (int i = 0; i < 24; ++i)
        rpi->addFixing(Date(1, October, 2013) + i * Months, 250.0 + 0.7 * i + (i % 3) * 0.2);
    const Schedule inflationSchedule(Date(15, May, 2014), Date(15, July, 2015), 6 * Months, TARGET(), Unadjusted,
                                     Unadjusted, DateGeneration::Backward, false);
    for (int kind = 0; kind < 3; ++kind) {
        const auto bond =
            kind == 0 ? ext::make_shared<CPIBond>(3, 1000.0, 249.0, 3 * Months, rpi, CPI::Flat, inflationSchedule,
                                                  coupons, thirty)
                      : ext::make_shared<CPIBond>(3, 1000.0, kind == 1, 249.0, 2 * Months, rpi, CPI::Linear,
                                                  inflationSchedule, coupons, Actual365Fixed(), Following,
                                                  Date(15, May, 2014), UnitedStates(UnitedStates::GovernmentBond),
                                                  7 * Days, TARGET(), Preceding, false);
        json accrued = json::array();
        for (const Date& d : {Date(1, July, 2014), Date(12, January, 2015), Date(8, April, 2015)})
            accrued.push_back(bond->accruedAmount(d));
        out.addCase("inflation/" + std::to_string(kind), json::object(),
                    {{"flows", flows(bond->cashflows())}, {"accrued", accrued}, {"growth only", bond->growthOnly()}});
    }

    // equity total return swaps
    const auto spot = ext::make_shared<SimpleQuote>(8700.0);
    const auto equity = ext::make_shared<EquityIndex>(
        "eqIndex", TARGET(), USDCurrency(), curve,
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.01, Actual365Fixed())),
        Handle<Quote>(spot));
    const ext::shared_ptr<IborIndex> libor = ext::make_shared<USDLibor>(3 * Months, curve);
    const ext::shared_ptr<OvernightIndex> sofr = ext::make_shared<Sofr>(curve);
    const Schedule quarters(Date(18, September, 2015), Date(18, December, 2016), 3 * Months, TARGET(), Following,
                            Following, DateGeneration::Backward, false);
    const auto swapEngine = ext::make_shared<DiscountingSwapEngine>(curve);
    for (const bool overnight : {false, true}) {
        for (int kind = 0; kind < 4; ++kind) {
            const Calendar calendar =
                kind == 0 ? Calendar() : (kind == 1 ? Calendar(TARGET()) : Calendar(UnitedStates(UnitedStates::SOFR)));
            const Natural delay = kind == 0 ? 2 : (kind == 1 ? 0 : 5);
            const BusinessDayConvention convention = kind == 3 ? Preceding : Following;
            const auto swap = overnight ? ext::make_shared<EquityTotalReturnSwap>(
                                              Swap::Payer, 1.0e6, quarters, equity, sofr, Actual360(), 0.002, 1.1,
                                              calendar, convention, delay)
                                        : ext::make_shared<EquityTotalReturnSwap>(
                                              Swap::Receiver, 1.0e6, quarters, equity, libor, Actual360(), 0.002, 1.1,
                                              calendar, convention, delay);
            swap->setPricingEngine(swapEngine);
            out.addCase("equity/" + std::string(overnight ? "overnight/" : "ibor/") + std::to_string(kind),
                        json::object(),
                        {{"equity flows", flows(swap->equityLeg())},
                         {"interest flows", flows(swap->interestRateLeg())},
                         {"NPV", swap->NPV()},
                         {"fair margin", swap->fairMargin()}});
        }
    }
    out.write();
    return 0;
}
