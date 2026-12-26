// migration-harness/cpp/probes/instruments/wrong_casts_probe.cpp
// Instruments with a payoff or an exercise of another class than the one they cast it to, and engines that give the
// results of another instrument: what C++ says, and what it accepts.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/experimental/callablebonds/callablebond.hpp>
#include <ql/instruments/forward.hpp>
#include <ql/instruments/impliedvolatility.hpp>
#include <ql/instruments/lookbackoption.hpp>
#include <ql/instruments/multiassetoption.hpp>
#include <ql/instruments/oneassetoption.hpp>
#include <ql/instruments/vanillaswingoption.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    // accepts everything and gives the value 1.5
    template <class A, class R>
    class TestEngine : public GenericEngine<A, R> {
      public:
        void calculate() const override { this->results_.value = 1.5; }
    };

    template <class R>
    class GreekEngine : public GenericEngine<Option::arguments, R> {
      public:
        void calculate() const override {
            this->results_.value = 1.5;
            this->results_.delta = 0.25;
        }
    };

    struct OtherResults : public PricingEngine::results {
        void reset() override {}
    };
    class NoValueEngine : public GenericEngine<Option::arguments, OtherResults> {
      public:
        void calculate() const override {}
    };

    class TestForward : public Forward {
      public:
        TestForward(const ext::shared_ptr<Payoff>& payoff, const Handle<YieldTermStructure>& curve)
        : Forward(Actual365Fixed(), NullCalendar(), Following, 0, payoff, Date(16, September, 2015),
                  Date(16, September, 2016), curve) {}
        Real spotValue() const override { return 100.0; }
        Real spotIncome(const Handle<YieldTermStructure>&) const override { return 4.0; }

      protected:
        void performCalculations() const override {
            underlyingSpotValue_ = spotValue();
            underlyingIncome_ = spotIncome(incomeDiscountCurve_);
            Forward::performCalculations();
        }
    };

    class SpreadResultsEngine : public GenericEngine<CallableBond::arguments, Instrument::results> {
      public:
        void calculate() const override { results_.value = 100.0 - 1000.0 * arguments_.spread; }
    };

    class TestCallableBond : public CallableBond {
      public:
        TestCallableBond(const Date& issue, const Date& maturity)
        : CallableBond(0, maturity, NullCalendar(), Actual365Fixed(), 100.0, issue) {
            frequency_ = Once;
            setSingleRedemption(100.0, 100.0, maturity);
        }
    };

}

int main() {
    ReferenceWriter out("instruments/wrong_casts", QL_VERSION, "wrong_casts_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Date year = today + 365;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));

    const auto value = [&](const std::string& name, const std::function<Real()>& f) {
        try {
            out.addCase(name, json::object(), f());
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    };

    const auto plain = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
    const auto floating = ext::make_shared<FloatingTypePayoff>(Option::Call);
    const auto null = ext::make_shared<NullPayoff>();
    const auto european = ext::make_shared<EuropeanExercise>(year);
    const auto american = ext::make_shared<AmericanExercise>(today, year);
    const auto bermudan = ext::make_shared<BermudanExercise>(std::vector<Date>{today + 100, year});

    // swing options
    {
        const auto swing = ext::make_shared<SwingExercise>(std::vector<Date>{today + 100, year});
        const auto test = [&](const std::string& name, const ext::shared_ptr<Payoff>& payoff, Size least, Size most) {
            value("swing option, " + name, [&] {
                VanillaSwingOption option(payoff, swing, least, most);
                option.setPricingEngine(
                    ext::make_shared<TestEngine<VanillaSwingOption::arguments, VanillaSwingOption::results>>());
                return option.NPV();
            });
        };
        test("plain payoff", plain, 0, 2);
        test("forward payoff", ext::make_shared<VanillaForwardPayoff>(Option::Call, 100.0), 0, 2);
        test("floating payoff", floating, 0, 2);
        test("null payoff", null, 0, 2);
        test("no payoff", ext::shared_ptr<Payoff>(), 0, 2);
        test("null payoff, too many rights", null, 0, 3);
        test("plain payoff, too many rights", plain, 0, 3);
    }

    // lookback options
    {
        typedef ContinuousPartialFixedLookbackOption Fixed;
        typedef ContinuousPartialFloatingLookbackOption Floating;
        const std::vector<std::pair<std::string, ext::shared_ptr<Exercise>>> exercises = {
            {"European", european}, {"American", american}, {"Bermudan", bermudan}};
        for (const auto& exercise : exercises) {
            for (const Date& date : {today + 100, year + 1}) {
                const std::string when = exercise.first + (date > year ? ", late" : "");
                value("partial fixed lookback, " + when, [&] {
                    Fixed option(date, plain, exercise.second);
                    option.setPricingEngine(ext::make_shared<TestEngine<Fixed::arguments, Fixed::results>>());
                    return option.NPV();
                });
                for (const bool wrong : {false, true}) {
                    value("partial floating lookback, " + when + (wrong ? ", plain payoff" : ""), [&] {
                        const ext::shared_ptr<TypePayoff> payoff =
                            wrong ? ext::shared_ptr<TypePayoff>(plain) : ext::shared_ptr<TypePayoff>(floating);
                        Floating option(100.0, 1.5, date, payoff, exercise.second);
                        option.setPricingEngine(
                            ext::make_shared<TestEngine<Floating::arguments, Floating::results>>());
                        return option.NPV();
                    });
                }
            }
        }
    }

    // forwards
    {
        const std::vector<std::pair<std::string, ext::shared_ptr<Payoff>>> payoffs = {
            {"forward payoff", ext::make_shared<ForwardTypePayoff>(Position::Long, 95.0)},
            {"plain payoff", plain}, {"no payoff", ext::shared_ptr<Payoff>()}};
        for (const auto& payoff : payoffs) {
            value("forward, " + payoff.first + ", NPV", [&] { return TestForward(payoff.second, curve).NPV(); });
            value("forward, " + payoff.first + ", forward value",
                  [&] { return TestForward(payoff.second, curve).forwardValue(); });
            value("forward, " + payoff.first + ", no curve",
                  [&] { return TestForward(payoff.second, Handle<YieldTermStructure>()).NPV(); });
            value("forward, " + payoff.first + ", implied yield", [&] {
                return TestForward(payoff.second, curve)
                    .impliedYield(100.0, 99.0, today, Continuous, Actual365Fixed()).rate();
            });
        }
    }

    // results
    {
        const auto one = [&](const std::string& name, const ext::shared_ptr<PricingEngine>& engine) {
            const auto test = [&](const std::string& what, Real (OneAssetOption::*result)() const) {
                value("one asset, " + name + ", " + what, [&] {
                    OneAssetOption option(plain, european);
                    option.setPricingEngine(engine);
                    return (option.*result)();
                });
            };
            test("NPV", &OneAssetOption::NPV);
            test("delta", &OneAssetOption::delta);
            test("elasticity", &OneAssetOption::elasticity);
        };
        const auto many = [&](const std::string& name, const ext::shared_ptr<PricingEngine>& engine) {
            const auto test = [&](const std::string& what, Real (MultiAssetOption::*result)() const) {
                value("many assets, " + name + ", " + what, [&] {
                    MultiAssetOption option(plain, european);
                    option.setPricingEngine(engine);
                    return (option.*result)();
                });
            };
            test("NPV", &MultiAssetOption::NPV);
            test("delta", &MultiAssetOption::delta);
        };
        const auto test = [&](const std::string& name, const ext::shared_ptr<PricingEngine>& engine) {
            one(name, engine);
            many(name, engine);
        };
        test("results for one asset", ext::make_shared<GreekEngine<OneAssetOption::results>>());
        test("results for many assets", ext::make_shared<GreekEngine<MultiAssetOption::results>>());
        test("results of an instrument", ext::make_shared<TestEngine<Option::arguments, Instrument::results>>());
        test("other results", ext::make_shared<NoValueEngine>());
    }

    // implied volatility
    {
        const auto test = [&](const std::string& name, const PricingEngine& engine) {
            value("implied volatility, " + name, [&] {
                SimpleQuote quote(0.2);
                return QuantLib::detail::ImpliedVolatilityHelper::calculate(OneAssetOption(plain, european), engine,
                                                                            quote, 1.5, 1.0e-4, 100, 0.1, 0.3);
            });
        };
        test("results of an instrument", TestEngine<Option::arguments, Instrument::results>());
        test("other results", NoValueEngine());
    }

    // the spread of a callable bond only needs the value
    value("callable bond, spread with the results of an instrument", [&] {
        TestCallableBond bond(today, year);
        bond.setPricingEngine(ext::make_shared<SpreadResultsEngine>());
        return bond.OAS(98.0, curve, Actual365Fixed(), Continuous, NoFrequency, today);
    });

    out.write();
    return 0;
}
