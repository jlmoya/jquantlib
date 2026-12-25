// migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_swaption_probabilities_probe.cpp
// Bermudan swaptions with Gaussian1dSwaptionEngine: value and exercise probabilities.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/vanillaswap.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/pricingengines/swaption/gaussian1dswaptionengine.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <ql/time/schedule.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/swaption/gaussian1d_swaption_probabilities", QL_VERSION,
                        "gaussian1d_swaption_probabilities_probe");
    const Date eval(15, January, 2026);
    Settings::instance().evaluationDate() = eval;
    const Calendar cal = TARGET();
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(eval, 0.03, Actual365Fixed()));
    const Handle<YieldTermStructure> other(ext::make_shared<FlatForward>(eval, 0.02, Actual365Fixed()));
    const auto model = ext::make_shared<Gsr>(
        curve, std::vector<Date>{eval + 1 * Years, eval + 2 * Years, eval + 5 * Years},
        std::vector<Real>{0.01, 0.012, 0.014, 0.016}, 0.01, 12.0);
    const auto index = ext::make_shared<Euribor6M>(curve);

    // the first date is over, so four exercise dates are alive
    std::vector<Date> dates = {eval - 7};
    for (Integer i = 1; i <= 4; ++i)
        dates.push_back(cal.advance(eval, i, Years));
    const Date start = cal.advance(eval, 1, Years) + 2;
    const Schedule fixed(start, start + 6 * Years, 1 * Years, cal, ModifiedFollowing, ModifiedFollowing,
                         DateGeneration::Forward, false);
    const Schedule floating(start, start + 6 * Years, 6 * Months, cal, ModifiedFollowing, ModifiedFollowing,
                            DateGeneration::Forward, false);

    int k = 0;
    for (const auto type : {Swap::Payer, Swap::Receiver})
        for (const bool ownCurve : {false, true})
            for (const int tail : {0, 1, 2}) {
                const auto swap = ext::make_shared<VanillaSwap>(type, 100.0, fixed, 0.032, Thirty360(Thirty360::European),
                                                                floating, index, 0.001, Actual360());
                Swaption swaption(swap, ext::make_shared<BermudanExercise>(dates));
                const auto engine = [&](Gaussian1dSwaptionEngine::Probabilities p) {
                    return ext::make_shared<Gaussian1dSwaptionEngine>(model, 24, 5.0, tail > 0, tail > 1,
                                                                      ownCurve ? other : Handle<YieldTermStructure>(), p);
                };
                swaption.setPricingEngine(engine(Gaussian1dSwaptionEngine::None));
                json expected{{"npv", swaption.NPV()}};
                swaption.setPricingEngine(engine(Gaussian1dSwaptionEngine::Naive));
                expected["naive"] = swaption.result<std::vector<Real>>("probabilities");
                swaption.setPricingEngine(engine(Gaussian1dSwaptionEngine::Digital));
                expected["digital"] = swaption.result<std::vector<Real>>("probabilities");
                out.addCase("case " + std::to_string(k++),
                            json{{"payer", type == Swap::Payer}, {"own_curve", ownCurve}, {"tail", tail}}, expected);
            }
    out.write();
    return 0;
}
