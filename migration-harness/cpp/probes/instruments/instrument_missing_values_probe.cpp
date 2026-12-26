// migration-harness/cpp/probes/instruments/instrument_missing_values_probe.cpp
// What stands for a missing number and what does not: Null<Real> is missing, NaN is a value like any other. And what
// instruments say when a number or a pricer is missing.

#include <ql/version.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/overnightindexedcouponpricer.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/instruments/bonds/convertiblebonds.hpp>
#include <ql/instruments/cpiswap.hpp>
#include <ql/instruments/makemultipleresetsswap.hpp>
#include <ql/instruments/makevanillaswap.hpp>
#include <ql/instruments/makeyoyinflationcapfloor.hpp>
#include <ql/instruments/overnightindexfuture.hpp>
#include <ql/instruments/stock.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <cmath>
#include <functional>
#include <limits>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json refusal(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    json number(Real x) {
        if (std::isnan(x))
            return "NaN";
        return x;
    }

    struct NoArguments : public virtual PricingEngine::arguments {
        void validate() const override {}
    };

    template <class R>
    class FixedEngine : public GenericEngine<NoArguments, R> {
      public:
        explicit FixedEngine(std::function<void(R&)> set) : set_(std::move(set)) {}
        void calculate() const override { set_(this->results_); }

      private:
        std::function<void(R&)> set_;
    };

    class Contract : public Instrument {
      public:
        bool isExpired() const override { return false; }
        void setupArguments(PricingEngine::arguments*) const override {}
    };

}

int main() {
    ReferenceWriter out("instruments/missing_values", QL_VERSION, "instrument_missing_values_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.02, dc));
    const auto ibor = ext::make_shared<Euribor6M>(curve);
    const auto ibor3m = ext::make_shared<Euribor3M>(curve);
    const Real nan = std::numeric_limits<Real>::quiet_NaN();

    json rates;
    for (const auto& [name, rate] : std::map<std::string, Real>{{"missing", Null<Real>()}, {"NaN", nan}}) {
        const ext::shared_ptr<VanillaSwap> vanilla = MakeVanillaSwap(2 * Years, ibor, rate);
        const ext::shared_ptr<MultipleResetsSwap> resets =
            MakeMultipleResetsSwap(2 * Years, ibor3m, 2).withFixedRate(rate);
        rates[name] = {{"vanilla", number(vanilla->fixedRate())}, {"vanilla NPV", number(vanilla->NPV())},
                       {"resets", number(resets->fixedRate())}, {"resets NPV", number(resets->NPV())}};
    }
    out.addCase("fixed rate", json::object(), rates);

    const auto rpi = ext::make_shared<UKRPI>();
    const Schedule schedule(Date(20, October, 2015), Date(20, October, 2017), 6 * Months, TARGET(), Following,
                            Following, DateGeneration::Forward, false);
    json nominals;
    for (const auto& [name, nominal] : std::map<std::string, Real>{{"missing", Null<Real>()}, {"NaN", nan}}) {
        const CPISwap swap(Swap::Payer, 100.0, true, 0.0, dc, schedule, Following, 2, ibor, 0.01, 250.0, dc, schedule,
                           Following, 3 * Months, rpi, CPI::Flat, nominal);
        nominals[name] = number(swap.inflationNominal());
    }
    out.addCase("inflation nominal", json::object(), nominals);

    const auto yoy = ext::make_shared<YoYInflationIndex>(rpi);
    json strikes;
    for (const auto& [name, strike] : std::map<std::string, Real>{{"missing", Null<Real>()}, {"NaN", nan}}) {
        strikes[name] = refusal([&, strike = strike] {
            MakeYoYInflationCapFloor(YoYInflationCapFloor::Cap, yoy, 2, TARGET(), 3 * Months, CPI::Flat)
                .withStrike(strike)
                .withAtmStrike(curve);
        });
    }
    out.addCase("strike", json::object(), strikes);

    json results;
    const auto show = [&](const std::string& name, const Instrument& instrument) {
        json r;
        try {
            r["NPV"] = number(instrument.NPV());
        } catch (const std::exception& e) {
            r["NPV"] = e.what();
        }
        try {
            r["error"] = number(instrument.errorEstimate());
        } catch (const std::exception& e) {
            r["error"] = e.what();
        }
        results[name] = r;
    };
    const auto priced = [&](const std::string& name, const std::function<void(Instrument::results&)>& set) {
        Contract contract;
        contract.setPricingEngine(ext::make_shared<FixedEngine<Instrument::results>>(set));
        show(name, contract);
    };
    priced("set to nothing", [](Instrument::results&) {});
    priced("missing", [](Instrument::results& r) { r.value = r.errorEstimate = Null<Real>(); });
    priced("NaN", [=](Instrument::results& r) { r.value = r.errorEstimate = nan; });
    priced("values", [](Instrument::results& r) {
        r.value = 1.5;
        r.errorEstimate = 0.25;
    });
    show("stock", Stock(Handle<Quote>(ext::make_shared<SimpleQuote>(12.5))));
    RelinkableHandle<Quote> convexity;
    const OvernightIndexFuture future(ext::make_shared<Sofr>(curve), Date(16, December, 2015), Date(16, March, 2016),
                                      convexity);
    show("overnight future", future);
    convexity.linkTo(ext::make_shared<SimpleQuote>(0.001));
    show("overnight future with a convexity adjustment", future);
    out.addCase("results", json::object(), results);

    json bond;
    for (const std::string what : {"conversion ratio", "low conversion ratio", "redemption", "low redemption"}) {
        ConvertibleBond::arguments a;
        a.exercise = ext::make_shared<EuropeanExercise>(today + 365);
        a.conversionRatio = what == "conversion ratio" ? Null<Real>() : what == "low conversion ratio" ? -1.25 : 2.5;
        a.redemption = what == "redemption" ? Null<Real>() : what == "low redemption" ? -2.5 : 100.0;
        a.settlementDate = today;
        a.settlementDays = 3;
        a.cashflows.push_back(ext::make_shared<SimpleCashFlow>(100.0, today + 365));
        bond[what] = refusal([&] { a.validate(); });
    }
    out.addCase("convertible bond", json::object(), bond);

    const Date start(16, November, 2015), end(16, May, 2016);
    const auto overnight =
        ext::make_shared<OvernightIndexedCoupon>(end, 100.0, start, end, ext::make_shared<Estr>(curve));
    CappedFlooredOvernightIndexedCoupon capped(overnight, 0.04, 0.01);
    json pricer;
    pricer["none"] = refusal([&] { capped.setPricer(nullptr); });
    pricer["none for the underlying"] = refusal([&] { overnight->setPricer(nullptr); });
    pricer["overnight"] =
        refusal([&] { capped.setPricer(ext::make_shared<CompoundingOvernightIndexedCouponPricer>()); });
    pricer["none, by setCouponPricer"] = refusal([&] {
        setCouponPricer({ext::make_shared<CappedFlooredOvernightIndexedCoupon>(overnight, 0.04, 0.01)}, nullptr);
    });
    out.addCase("coupon pricer", json::object(), pricer);
    out.write();
    return 0;
}
