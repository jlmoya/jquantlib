// migration-harness/cpp/probes/instruments/instrument_basics_probe.cpp
// Instruments hear of a new evaluation date also when none of their inputs does; the order and the type of Bermudan
// exercises; a CPI swap whose inflation leg has a fixed rate of zero.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/instruments/compositeinstrument.hpp>
#include <ql/instruments/cpiswap.hpp>
#include <ql/instruments/stock.hpp>
#include <ql/instruments/swap.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/instruments/varianceswap.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/pricingengines/vanilla/analyticeuropeanengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    class Counter : public Observer {
      public:
        int count = 0;
        void update() override { ++count; }
    };

}

int main() {
    ReferenceWriter out("instruments/instrument_basics", QL_VERSION, "instrument_basics_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;

    // nothing here moves with the evaluation date
    const auto spot = ext::make_shared<SimpleQuote>(100.0);
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
    const Handle<BlackVolTermStructure> vol(
        ext::make_shared<BlackConstantVol>(today, TARGET(), 0.2, Actual365Fixed()));
    const auto process = ext::make_shared<BlackScholesMertonProcess>(Handle<Quote>(spot), curve, curve, vol);

    const auto stock = ext::make_shared<Stock>(Handle<Quote>(spot));
    const auto option =
        ext::make_shared<VanillaOption>(ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0),
                                        ext::make_shared<EuropeanExercise>(today + 365));
    option->setPricingEngine(ext::make_shared<AnalyticEuropeanEngine>(process));
    const auto swap = ext::make_shared<Swap>(Leg{ext::make_shared<SimpleCashFlow>(100.0, today + 200)},
                                             Leg{ext::make_shared<SimpleCashFlow>(101.0, today + 300)});
    swap->setPricingEngine(ext::make_shared<DiscountingSwapEngine>(curve));
    const auto composite = ext::make_shared<CompositeInstrument>();
    composite->add(ext::make_shared<Stock>(Handle<Quote>(spot)));

    const std::vector<std::pair<std::string, ext::shared_ptr<Instrument>>> instruments = {
        {"stock", stock}, {"option", option}, {"swap", swap}, {"composite", composite}};
    for (const auto& [name, instrument] : instruments) {
        Settings::instance().evaluationDate() = today;
        Counter counter;
        counter.registerWith(instrument);
        json seen = json::array();
        const auto step = [&] { seen.push_back(counter.count); counter.count = 0; };
        instrument->NPV();
        Settings::instance().evaluationDate() = today + 1;
        step();
        Settings::instance().evaluationDate() = today + 2;  // not calculated in between
        step();
        instrument->NPV();
        Settings::instance().evaluationDate() = today + 2;  // the same date
        step();
        Settings::instance().evaluationDate() = today + 3;
        step();
        out.addCase("notifications/" + name, json::object(), seen);
        Settings::instance().evaluationDate() = today;
    }

    const auto exercise = [&](const std::string& name, const std::vector<Date>& dates, bool payoffAtExpiry) {
        const BermudanExercise e(dates, payoffAtExpiry);
        json serials = json::array();
        for (const Date& d : e.dates())
            serials.push_back(d.serialNumber());
        out.addCase("exercise/" + name, json::object(),
                    json{{"type", e.type() == Exercise::Bermudan ? "Bermudan" : "other"},
                         {"payoffAtExpiry", e.payoffAtExpiry()},
                         {"dates", serials},
                         {"last", e.lastDate().serialNumber()}});
    };
    exercise("one date", {today + 10}, false);
    exercise("one date at expiry", {today + 10}, true);
    exercise("in disorder", {today + 30, today + 10, today + 20}, true);

    const auto euribor = ext::make_shared<Euribor6M>(curve);
    const auto ukrpi = ext::make_shared<UKRPI>();
    ukrpi->addFixing(Date(1, June, 2015), 258.9);
    const Schedule schedule(Date(18, September, 2015), Date(18, September, 2017), 6 * Months, TARGET(),
                            ModifiedFollowing, ModifiedFollowing, DateGeneration::Backward, false);
    // both legs without inflation: only the last flow depends on the index, and it refers to a known fixing
    CPISwap cpi(CPISwap::Payer, 100.0, false, 0.001, Actual360(), schedule, ModifiedFollowing, 2, euribor, 0.0, 250.0,
                Actual365Fixed(), schedule, ModifiedFollowing, 27 * Months, ukrpi, CPI::Flat, 90.0);
    cpi.setPricingEngine(ext::make_shared<DiscountingSwapEngine>(curve));
    json flows = json::array();
    for (const auto& cf : cpi.cpiLeg())
        flows.push_back({{"date", cf->date().serialNumber()}, {"amount", cf->amount()}});
    out.addCase("cpi swap without rate", json::object(),
                {{"flows", flows},
                 {"NPV", cpi.NPV()},
                 {"fixedLegNPV", cpi.fixedLegNPV()},
                 {"floatLegNPV", cpi.floatLegNPV()},
                 {"fixedLegBPS", cpi.legBPS(0)},
                 {"fairRate", cpi.fairRate()},
                 {"fairSpread", cpi.fairSpread()}});
    out.write();
    return 0;
}
