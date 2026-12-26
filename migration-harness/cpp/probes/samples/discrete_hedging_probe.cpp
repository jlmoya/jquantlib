// migration-harness/cpp/probes/samples/discrete_hedging_probe.cpp
// The profit and loss of discrete hedging with a fixed seed. The path pricer is the one of
// Examples/DiscreteHedging/DiscreteHedging.cpp.

#include <ql/version.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/methods/montecarlo/montecarlomodel.hpp>
#include <ql/pricingengines/blackcalculator.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    class ReplicationPathPricer : public PathPricer<Path> {
      public:
        ReplicationPathPricer(Option::Type type,
                              Real strike,
                              Rate r,
                              Time maturity,
                              Volatility sigma)
        : type_(type), strike_(strike),
          r_(r), maturity_(maturity), sigma_(sigma) {
            QL_REQUIRE(strike_ > 0.0, "strike must be positive");
            QL_REQUIRE(r_ >= 0.0,
                       "risk free rate (r) must be positive or zero");
            QL_REQUIRE(maturity_ > 0.0, "maturity must be positive");
            QL_REQUIRE(sigma_ >= 0.0,
                       "volatility (sigma) must be positive or zero");
        }
        Real operator()(const Path& path) const override;
      private:
        Option::Type type_;
        Real strike_;
        Rate r_;
        Time maturity_;
        Volatility sigma_;
    };

    Real ReplicationPathPricer::operator()(const Path& path) const {
        Size n = path.length()-1;
        QL_REQUIRE(n>0, "the path cannot be empty");
        Time dt = maturity_/n;
        Rate stockDividendYield = 0.0;
        Time t = 0;
        Real stock = path.front();
        Real money_account = 0.0;
        DiscountFactor rDiscount = std::exp(-r_*maturity_);
        DiscountFactor qDiscount = std::exp(-stockDividendYield*maturity_);
        Real forward = stock*qDiscount/rDiscount;
        Real stdDev = std::sqrt(sigma_*sigma_*maturity_);
        auto payoff = ext::make_shared<PlainVanillaPayoff>(type_,strike_);
        BlackCalculator black(payoff,forward,stdDev,rDiscount);
        money_account += black.value();
        Real delta = black.delta(stock);
        Real stockAmount = delta;
        money_account -= stockAmount*stock;
        for (Size step = 0; step < n-1; step++){
            t += dt;
            money_account *= std::exp( r_*dt );
            stock = path[step+1];
            rDiscount = std::exp(-r_*(maturity_-t));
            qDiscount = std::exp(-stockDividendYield*(maturity_-t));
            forward = stock*qDiscount/rDiscount;
            stdDev = std::sqrt(sigma_*sigma_*(maturity_-t));
            BlackCalculator black(payoff,forward,stdDev,rDiscount);
            delta = black.delta(stock);
            money_account -= (delta - stockAmount)*stock;
            stockAmount = delta;
        }
        money_account *= std::exp( r_*dt );
        stock = path[n];
        Real optionPayoff = PlainVanillaPayoff(type_, strike_)(stock);
        money_account -= optionPayoff;
        money_account += stockAmount*stock;
        return money_account;
    }

    json simulate(const Size timeSteps, const Size samples) {
        const Real s0 = 100.0, sigma = 0.20, r = 0.05;
        const Time maturity = 1.0 / 12.0;
        const Date today(16, September, 2015);
        const DayCounter dayCount = Actual365Fixed();
        const auto diffusion = ext::make_shared<BlackScholesMertonProcess>(
            Handle<Quote>(ext::make_shared<SimpleQuote>(s0)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.0, dayCount)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, r, dayCount)),
            Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, TARGET(), sigma, dayCount)));
        typedef SingleVariate<PseudoRandom>::path_generator_type generator_type;
        MonteCarloModel<SingleVariate, PseudoRandom> model(
            ext::make_shared<generator_type>(diffusion, maturity, timeSteps,
                                             PseudoRandom::make_sequence_generator(timeSteps, 42), false),
            ext::make_shared<ReplicationPathPricer>(Option::Call, 100.0, r, maturity, sigma), Statistics(), false);
        model.addSamples(samples);
        const Statistics& s = model.sampleAccumulator();
        return {{"mean", s.mean()},
                {"standard deviation", s.standardDeviation()},
                {"skewness", s.skewness()},
                {"kurtosis", s.kurtosis()}};
    }

}

int main() {
    ReferenceWriter out("samples/discrete_hedging", QL_VERSION, "discrete_hedging_probe");
    out.addCase("21 trades", json::object(), simulate(21, 5000));
    out.addCase("84 trades", json::object(), simulate(84, 5000));
    out.write();
    return 0;
}
