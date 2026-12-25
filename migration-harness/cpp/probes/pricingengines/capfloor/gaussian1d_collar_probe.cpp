// migration-harness/cpp/probes/pricingengines/capfloor/gaussian1d_collar_probe.cpp
// Gaussian1dCapFloorEngine: running caps, floors and collars with a gearing, optionlet by optionlet.

#include <ql/version.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/capfloor.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/pricingengines/capfloor/gaussian1dcapfloorengine.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/schedule.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/capfloor/gaussian1d_collar", QL_VERSION, "gaussian1d_collar_probe");
    const Date eval(15, January, 2026);
    Settings::instance().evaluationDate() = eval;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(eval, 0.03, Actual365Fixed()));
    const Handle<YieldTermStructure> other(ext::make_shared<FlatForward>(eval, 0.02, Actual365Fixed()));
    const auto model = ext::make_shared<Gsr>(
        curve, std::vector<Date>{eval + 1 * Years, eval + 2 * Years, eval + 5 * Years},
        std::vector<Real>{0.01, 0.012, 0.014, 0.016}, 0.01, 12.0);
    const auto index = ext::make_shared<Euribor6M>(curve);

    // the first coupon started two months ago with a rate that is known
    const Date start(17, November, 2025);
    index->addFixing(index->fixingDate(start), 0.041);
    const Leg leg = IborLeg(Schedule(start, start + 3 * Years, 6 * Months, TARGET(), ModifiedFollowing,
                                     ModifiedFollowing, DateGeneration::Forward, false), index)
                        .withNotionals(100.0)
                        .withGearings(1.5);

    int k = 0;
    for (const auto type : {CapFloor::Cap, CapFloor::Floor, CapFloor::Collar})
        for (const bool ownCurve : {false, true})
            for (const int tail : {0, 1, 2}) {
                const std::vector<Rate> caps(1, 0.05), floors(1, type == CapFloor::Floor ? 0.07 : 0.04);
                const auto option =
                    type == CapFloor::Cap ? CapFloor(type, leg, caps) :
                    type == CapFloor::Floor ? CapFloor(type, leg, floors) : CapFloor(type, leg, caps, floors);
                CapFloor priced(option);
                priced.setPricingEngine(ext::make_shared<Gaussian1dCapFloorEngine>(
                    model, 32, 5.0, tail > 0, tail > 1, ownCurve ? other : Handle<YieldTermStructure>()));
                out.addCase("case " + std::to_string(k++),
                            json{{"type", type == CapFloor::Cap ? "Cap" : type == CapFloor::Floor ? "Floor" : "Collar"},
                                 {"own_curve", ownCurve}, {"tail", tail}},
                            json{{"npv", priced.NPV()},
                                 {"optionlets", priced.result<std::vector<Real>>("optionletsPrice")}});
            }
    out.write();
    return 0;
}
