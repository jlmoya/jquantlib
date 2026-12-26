// migration-harness/cpp/probes/termstructures/yield/swap_helper_graph_probe.cpp
// What reaches the swap of a swap helper: how often the swap and the helper are told of a change, which coupons are still
// calculated then, and what the swap is worth before and after a deep update. The coupons of these swaps observe nothing.

#include <ql/version.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/multipleresetsswap.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/multipleresetsswaphelper.hpp>
#include <ql/termstructures/yield/oisratehelper.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include <map>
#include <string>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Date today(16, September, 2015);

    struct Counter : public Observer {
        int n = 0;
        void update() override { ++n; }
    };

    // the class of C++ does not give its swap away
    struct MultipleResetsHelper : public MultipleResetsSwapRateHelper {
        using MultipleResetsSwapRateHelper::MultipleResetsSwapRateHelper;
        ext::shared_ptr<Swap> swap() const { return swap_; }
    };

    struct Market {
        ext::shared_ptr<SimpleQuote> rate = ext::make_shared<SimpleQuote>(0.02);
        ext::shared_ptr<SimpleQuote> discountRate = ext::make_shared<SimpleQuote>(0.01);
        ext::shared_ptr<SimpleQuote> quote = ext::make_shared<SimpleQuote>(0.02);
        ext::shared_ptr<FlatForward> curve = flat(rate);
        ext::shared_ptr<FlatForward> discount = flat(discountRate);
        ext::shared_ptr<FloatingRateCouponPricer> iborPricer = ext::make_shared<BlackIborCouponPricer>();
        ext::shared_ptr<FloatingRateCouponPricer> overnightPricer =
            ext::make_shared<CompoundingOvernightIndexedCouponPricer>();
        ext::shared_ptr<RateHelper> helper;
        ext::shared_ptr<Swap> swap;

        static ext::shared_ptr<FlatForward> flat(const ext::shared_ptr<SimpleQuote>& q) {
            return ext::make_shared<FlatForward>(today, Handle<Quote>(q), Actual365Fixed());
        }

        void take(const std::string& kind) {
            const Handle<Quote> h(quote);
            const Handle<YieldTermStructure> d(discount);
            if (kind == "swap") {
                const auto made = ext::make_shared<SwapRateHelper>(
                    h, 2 * Years, TARGET(), Annual, ModifiedFollowing, Thirty360(Thirty360::BondBasis),
                    ext::make_shared<Euribor6M>(), Handle<Quote>(), 0 * Days, d, 0, Pillar::LastRelevantDate, Date(),
                    false, ext::nullopt, ext::nullopt, iborPricer);
                helper = made;
                swap = made->swap();
            } else if (kind == "ois") {
                const auto made = ext::make_shared<OISRateHelper>(
                    0, 1 * Years, h, ext::make_shared<Estr>(), d, false, 0, Following, Quarterly, Calendar(), 0 * Days,
                    0.0, Pillar::LastRelevantDate, Date(), RateAveraging::Compound, ext::nullopt, ext::nullopt,
                    Calendar(), Null<Natural>(), 0, false, overnightPricer);
                helper = made;
                swap = made->swap();
            } else {
                const auto made = ext::make_shared<MultipleResetsHelper>(0, 1 * Years, h,
                                                                         ext::make_shared<Euribor3M>(), 2, d);
                helper = made;
                swap = made->swap();
            }
            helper->setTermStructure(curve.get());
        }

        void change(const std::string& what) const {
            if (what == "curve")
                rate->setValue(0.03);
            else if (what == "discount")
                discountRate->setValue(0.02);
            else if (what == "quote")
                quote->setValue(0.03);
            else if (what == "Euribor fixing") {
                Euribor6M().addFixing(Date(14, September, 2015), 0.06, true);
                Euribor3M().addFixing(Date(14, September, 2015), 0.06, true);
            } else if (what == "Estr fixing")
                Estr().addFixing(today, 0.06, true);
            else if (what == "pricer") {
                iborPricer->update();
                overnightPricer->update();
            } else if (what == "evaluation date")
                Settings::instance().evaluationDate() = Date(21, September, 2015);
            else if (what == "helper")
                helper->update();
            else
                QL_FAIL("unknown change " << what);
        }
    };

    json calculated(const Swap& swap) {
        json result = json::array({swap.isCalculated()});
        for (const Leg& leg : swap.legs())
            for (const auto& flow : leg)
                result.push_back(flow->isCalculated());
        return result;
    }

}

int main() {
    ReferenceWriter out("termstructures/yield/swap_helper_graph", QL_VERSION, "swap_helper_graph_probe");
    for (const std::string kind : {"swap", "ois", "multiple resets"}) {
        for (const std::string what : {"curve", "discount", "quote", "Euribor fixing", "Estr fixing", "pricer",
                                       "evaluation date", "helper"}) {
            Settings::instance().evaluationDate() = today;
            for (const Day day : {14, 15, 16, 17, 18, 21}) {
                const Date d(day, September, 2015);
                Euribor6M().addFixing(d, 0.05, true);
                Euribor3M().addFixing(d, 0.05, true);
                Estr().addFixing(d, 0.05, true);
            }
            Market m;
            m.take(kind);
            json result;
            result["implied quote"] = m.helper->impliedQuote();
            result["calculated"] = calculated(*m.swap);
            result["value"] = m.swap->NPV();
            Counter swapTold, helperTold;
            swapTold.registerWith(m.swap);
            helperTold.registerWith(m.helper);
            m.change(what);
            result["swap told"] = swapTold.n;
            result["helper told"] = helperTold.n;
            result["calculated after"] = calculated(*m.swap);
            result["value after"] = m.swap->NPV();
            result["implied quote after"] = m.helper->impliedQuote();
            m.swap->deepUpdate();
            result["value after a deep update"] = m.swap->NPV();
            out.addCase(kind + ", " + what, {{"helper", kind}, {"change", what}}, result);
        }
    }
    out.write();
    return 0;
}
