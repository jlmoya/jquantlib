// migration-harness/cpp/probes/pricingengines/capfloor/mc_hull_white_capfloor_probe.cpp
//
// Caps and floors with the Monte Carlo engine of the Hull-White model: one that starts in two years, so that the first
// step is longer than the others, and one that has already fixed.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/cashflows/iborcoupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/capfloor.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/pricingengines/capfloor/analyticcapfloorengine.hpp>
#include <ql/pricingengines/capfloor/mchullwhiteengine.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/schedule.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("pricingengines/capfloor/mc_hull_white_capfloor", QL_VERSION, "mc_hull_white_capfloor_probe");

    const Date today(15, May, 2025);
    Settings::instance().evaluationDate() = today;
    Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.04, Actual365Fixed()));
    auto index = ext::make_shared<Euribor6M>(curve);
    auto model = ext::make_shared<HullWhite>(curve, 0.1, 0.01);
    index->addFixing(Date(17, February, 2025), 0.045);

    const std::vector<std::pair<std::string, Date> > starts = {{"forwardStart", Date(17, May, 2027)},
                                                               {"alreadyFixed", Date(19, February, 2025)}};
    for (const auto& s : starts) {
        const Schedule schedule(s.second, s.second + 3 * Years, 6 * Months, TARGET(), ModifiedFollowing,
                                ModifiedFollowing, DateGeneration::Forward, false);
        const Leg leg = IborLeg(schedule, index).withNotionals(100.0).withPaymentDayCounter(index->dayCounter());
        Cap cap(leg, std::vector<Rate>(1, 0.04));
        Floor floor(leg, std::vector<Rate>(1, 0.04));
        json values;
        const std::vector<std::pair<std::string, ext::shared_ptr<PricingEngine> > > engines = {
            {"analytic", ext::make_shared<AnalyticCapFloorEngine>(model)},
            {"plain", MakeMCHullWhiteCapFloorEngine<PseudoRandom>(model).withSamples(511).withSeed(42)},
            {"bridge", MakeMCHullWhiteCapFloorEngine<PseudoRandom>(model).withSamples(511).withSeed(42)
                           .withBrownianBridge()},
            {"antithetic", MakeMCHullWhiteCapFloorEngine<PseudoRandom>(model).withSamples(511).withSeed(42)
                               .withAntitheticVariate()},
            {"sobol", MakeMCHullWhiteCapFloorEngine<LowDiscrepancy>(model).withSamples(511).withSeed(42)},
            {"sobol bridge", MakeMCHullWhiteCapFloorEngine<LowDiscrepancy>(model).withSamples(511).withSeed(42)
                                 .withBrownianBridge()}};
        for (const auto& e : engines) {
            cap.setPricingEngine(e.second);
            floor.setPricingEngine(e.second);
            values[e.first] = {{"cap", cap.NPV()}, {"floor", floor.NPV()}};
            if (e.first == "sobol") {
                try {
                    cap.errorEstimate();
                } catch (const std::exception& x) {
                    values[e.first]["error estimate"] = x.what();
                }
                try {
                    MakeMCHullWhiteCapFloorEngine<LowDiscrepancy>(model).withAbsoluteTolerance(0.01);
                } catch (const std::exception& x) {
                    values[e.first]["tolerance"] = x.what();
                }
            }
        }
        out.addCase(s.first, json{{"strike", 0.04}}, values);
    }
    out.write();
    return 0;
}
