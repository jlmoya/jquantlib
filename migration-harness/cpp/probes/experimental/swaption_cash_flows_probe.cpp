// migration-harness/cpp/probes/experimental/swaption_cash_flows_probe.cpp
// The cash flows of swaptions on a swap with an Ibor index and on an overnight indexed swap.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/basismodels/swaptioncfs.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/makeois.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("experimental/swaption_cash_flows", QL_VERSION, "swaption_cash_flows_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const auto flat = [&](const Rate r) {
        return Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, Actual365Fixed()));
    };
    const Handle<YieldTermStructure> forecast = flat(0.025), discount = flat(0.02);
    const auto euribor = ext::make_shared<Euribor6M>(forecast);
    const auto estr = ext::make_shared<Estr>(forecast);

    // the second swap has begun: only the coupons that start later count
    for (const Date& start : {Date(18, September, 2016), Date(20, March, 2015)}) {
        const ext::shared_ptr<VanillaSwap> vanilla =
            MakeVanillaSwap(3 * Years, euribor, 0.03).withEffectiveDate(start).withNominal(100.0);
        const ext::shared_ptr<OvernightIndexedSwap> overnight =
            MakeOIS(3 * Years, estr, 0.03).withEffectiveDate(start).withNominal(100.0).withPaymentLag(2);
        const std::vector<Date> dates{Date(10, September, 2015), Date(14, September, 2016), Date(14, September, 2017)};
        const ext::shared_ptr<Exercise> european = ext::make_shared<EuropeanExercise>(dates[1]);
        const ext::shared_ptr<Exercise> bermudan = ext::make_shared<BermudanExercise>(dates);
        const auto add = [&](const std::string& name, const ext::shared_ptr<Swaption>& swaption) {
            for (const bool continuous : {true, false}) {
                const SwaptionCashFlows c(swaption, discount, continuous);
                out.addCase(name + (continuous ? ", continuous" : ", simple"), json::object(),
                            {{"float times", c.floatTimes()},
                             {"float weights", c.floatWeights()},
                             {"fixed times", c.fixedTimes()},
                             {"fixed weights", c.fixedWeights()},
                             {"annuity weights", c.annuityWeights()},
                             {"exercise times", c.exerciseTimes()}});
            }
        };
        const std::string from = "from " + std::to_string(start.serialNumber());
        add("vanilla " + from, ext::make_shared<Swaption>(vanilla, european));
        add("overnight " + from, ext::make_shared<Swaption>(overnight, bermudan));
    }
    out.write();
    return 0;
}
