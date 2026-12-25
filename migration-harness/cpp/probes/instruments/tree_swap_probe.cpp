// migration-harness/cpp/probes/instruments/tree_swap_probe.cpp
// Swaps and Bermudan swaptions on a short-rate tree: payments of today with every setting for them, coupons that are
// already fixed, missing fixings, engines with a time grid of their own, and models that change.

#include <ql/version.hpp>
#include <functional>
#include <ql/cashflows/coupon.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/pricingengines/swap/discretizedswap.hpp>
#include <ql/pricingengines/swap/treeswapengine.hpp>
#include <ql/pricingengines/swaption/discretizedswaption.hpp>
#include <ql/pricingengines/swaption/treeswaptionengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    // the adjustments are a protected type
    struct Asset : DiscretizedSwap {
        using DiscretizedSwap::DiscretizedSwap;
        using Adjustment = DiscretizedAsset::CouponAdjustment;
    };

    json value(const std::function<Real()>& f) {
        try {
            return f();
        } catch (const std::exception&) {
            return "error";
        }
    }

    ext::shared_ptr<VanillaSwap> makeSwap(Swap::Type type, const Date& start, Frequency fixedFrequency,
                                          const DayCounter& fixedDayCount, const ext::shared_ptr<IborIndex>& index,
                                          BusinessDayConvention fixedConvention) {
        const Calendar cal = index->fixingCalendar();
        const Date end = start + 4 * Years;
        const Schedule fixed(start, end, Period(fixedFrequency), cal, fixedConvention, fixedConvention,
                             DateGeneration::Forward, false);
        const Schedule floating(start, end, 6 * Months, cal, ModifiedFollowing, ModifiedFollowing,
                                DateGeneration::Forward, false);
        return ext::make_shared<VanillaSwap>(type, 1000.0, fixed, 0.045, fixedDayCount, floating, index, 0.002,
                                             index->dayCounter());
    }
}

int main() {
    ReferenceWriter out("instruments/tree_swap", QL_VERSION, "tree_swap_probe");
    const DayCounter dc = Actual365Fixed();
    const Handle<YieldTermStructure> none;

    // 15 June 2023 is 2 coupons after the start, 14 June the day before, 20 July in the middle of a coupon
    const Date start(15, June, 2022);
    for (const Date& today : {Date(14, June, 2023), Date(15, June, 2023), Date(16, June, 2023), Date(20, July, 2023)}) {
        for (const int include : {-1, 0, 1}) {
            for (const bool fixings : {true, false}) {
                Settings::instance().evaluationDate() = today;
                if (include < 0)
                    Settings::instance().includeTodaysCashFlows() = ext::nullopt;
                else
                    Settings::instance().includeTodaysCashFlows() = (include == 1);
                IndexManager::instance().clearHistories();
                const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.04, dc));
                const auto index = ext::make_shared<Euribor6M>(curve);
                if (fixings) {
                    index->addFixing(Date(13, December, 2022), 0.031);
                    index->addFixing(Date(13, June, 2023), 0.037);
                }
                const auto swap = makeSwap(include == 0 ? Swap::Receiver : Swap::Payer, start, Annual,
                                           Thirty360(Thirty360::BondBasis), index, ModifiedFollowing);
                const auto hullWhite = ext::make_shared<HullWhite>(curve, 0.05, 0.008);
                const auto vasicek = ext::make_shared<Vasicek>(0.04, 0.05, 0.045, 0.008);
                VanillaSwap::arguments arguments;
                swap->setupArguments(&arguments);
                const DiscretizedSwap asset(arguments, today, dc);
                const std::vector<Time> times = asset.mandatoryTimes();
                json r;
                r["times"] = times;
                r["steps"] = value([&] {
                    swap->setPricingEngine(ext::make_shared<TreeVanillaSwapEngine>(hullWhite, 40));
                    return swap->NPV();
                });
                r["grid"] = value([&] {
                    swap->setPricingEngine(ext::make_shared<TreeVanillaSwapEngine>(
                        hullWhite, TimeGrid(times.begin(), times.end(), 25)));
                    return swap->NPV();
                });
                r["vasicek"] = value([&] {
                    swap->setPricingEngine(ext::make_shared<TreeVanillaSwapEngine>(vasicek, 30, curve));
                    return swap->NPV();
                });
                const auto adjusted = [&](Asset::Adjustment fixed, Asset::Adjustment floating, Size n) {
                    Asset a(arguments, today, dc,
                            std::vector<Asset::Adjustment>(arguments.fixedPayDates.size() + n, fixed),
                            std::vector<Asset::Adjustment>(arguments.floatingPayDates.size(), floating));
                    const ext::shared_ptr<Lattice> lattice = hullWhite->tree(TimeGrid(times.begin(), times.end(), 20));
                    a.initialize(lattice, *std::max_element(times.begin(), times.end()));
                    a.rollback(0.0);
                    return a.presentValue();
                };
                r["post"] = value([&] { return adjusted(Asset::Adjustment::post, Asset::Adjustment::post, 0); });
                r["post and pre"] = value([&] { return adjusted(Asset::Adjustment::post, Asset::Adjustment::pre, 0); });
                r["wrong size"] = value([&] { return adjusted(Asset::Adjustment::pre, Asset::Adjustment::pre, 1); });
                out.addCase("swap/" + std::to_string(today.serialNumber()) + "/" + std::to_string(include) + "/" +
                                (fixings ? "fixings" : "none"),
                            json::object(), r);
            }
        }
    }

    // swaptions whose exercise dates are a few days from the coupon dates, on swaps that have started or not
    Settings::instance().includeTodaysCashFlows() = ext::nullopt;
    const std::vector<DayCounter> dayCounts = {Thirty360(Thirty360::BondBasis), ActualActual(ActualActual::ISMA)};
    for (const Date& today : {Date(10, June, 2022), Date(20, July, 2023)}) {
        for (const Integer shift : {-9, -5, -2, 0, 3}) {
            for (Size d = 0; d < dayCounts.size(); ++d) {
                Settings::instance().evaluationDate() = today;
                IndexManager::instance().clearHistories();
                const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.04, dc));
                const auto index = ext::make_shared<Euribor6M>(curve);
                index->addFixing(Date(13, June, 2023), 0.037);
                index->addFixing(Date(13, June, 2022), 0.021);
                const auto swap = makeSwap(Swap::Payer, Date(15, June, 2022), d == 0 ? Annual : Semiannual,
                                           dayCounts[d], index, d == 0 ? Unadjusted : ModifiedFollowing);
                std::vector<Date> exercises;
                for (const auto& c : swap->fixedLeg()) {
                    const Date date = ext::dynamic_pointer_cast<Coupon>(c)->accrualStartDate() + shift;
                    if (date > today)
                        exercises.push_back(date);
                }
                const auto quote = ext::make_shared<SimpleQuote>(0.04);
                const Handle<YieldTermStructure> moving(
                    ext::make_shared<FlatForward>(today, Handle<Quote>(quote), dc));
                const auto model = ext::make_shared<HullWhite>(moving, 0.05, 0.008);
                Swaption swaption(swap, ext::make_shared<BermudanExercise>(exercises));
                json r;
                r["steps"] = value([&] {
                    swaption.setPricingEngine(ext::make_shared<TreeSwaptionEngine>(model, 40));
                    return swaption.NPV();
                });
                Swaption::arguments arguments;
                swaption.setupArguments(&arguments);
                const std::vector<Time> times = DiscretizedSwaption(arguments, today, dc).mandatoryTimes();
                r["times"] = times;
                const TimeGrid grid(times.begin(), times.end(), 25);
                swaption.setPricingEngine(ext::make_shared<TreeSwaptionEngine>(model, grid));
                r["grid"] = value([&] { return swaption.NPV(); });
                const auto european = ext::make_shared<VanillaSwap>(*swap);
                european->setPricingEngine(ext::make_shared<TreeVanillaSwapEngine>(
                    model, TimeGrid(times.begin(), times.end(), 25)));
                r["swap on the grid"] = value([&] { return european->NPV(); });
                quote->setValue(0.03);
                r["grid, another curve"] = value([&] { return swaption.NPV(); });
                r["swap, another curve"] = value([&] { return european->NPV(); });
                out.addCase("swaption/" + std::to_string(today.serialNumber()) + "/" + std::to_string(shift) + "/" +
                                std::to_string(d),
                            json::object(), r);
            }
        }
    }
    out.write();
    return 0;
}
