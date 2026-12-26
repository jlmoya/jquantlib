// migration-harness/cpp/probes/termstructures/interest_rate_probe.cpp
// InterestRate with every compounding convention, and the yield measures of CashFlows with the two mixed ones.

#include <ql/version.hpp>
#include <functional>
#include <sstream>
#include <ql/cashflows/cashflows.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/interestrate.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json get(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    std::string message(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    std::string text(const InterestRate& r) {
        std::ostringstream s;
        s << r;
        return s.str();
    }
}

int main() {
    ReferenceWriter out("termstructures/interest_rate", QL_VERSION, "interest_rate_probe");
    const std::vector<Compounding> compoundings = {Simple, Compounded, Continuous, SimpleThenCompounded,
                                                   CompoundedThenSimple};
    const std::vector<Frequency> frequencies = {NoFrequency, Once, Annual, Semiannual, Quarterly, Monthly};

    json factors = json::array();
    for (const Compounding comp : compoundings)
        for (const Frequency freq : frequencies)
            for (const Time t : {-0.1, 0.0, 0.1, 0.25, 0.5, 0.75, 1.0, 3.3}) {
                std::ostringstream c;
                c << comp;
                factors.push_back(
                    {{"compounding", c.str()},
                     {"frequency", Integer(freq)},
                     {"time", t},
                     {"compoundFactor",
                      get([&] { return InterestRate(0.04, Actual360(), comp, freq).compoundFactor(t); })},
                     {"discountFactor",
                      get([&] { return InterestRate(-0.01, Actual360(), comp, freq).discountFactor(t); })},
                     {"firstDerivative",
                      get([&] {
                          return InterestRate(0.04, Actual360(), comp, freq).discountFactorFirstDerivative(t);
                      })},
                     {"secondDerivative",
                      get([&] {
                          return InterestRate(0.04, Actual360(), comp, freq).discountFactorSecondDerivative(t);
                      })},
                     {"firstDerivativeOfNegativeRate",
                      get([&] {
                          return InterestRate(-0.01, Actual360(), comp, freq).discountFactorFirstDerivative(t);
                      })},
                     {"secondDerivativeOfNegativeRate",
                      get([&] {
                          return InterestRate(-0.01, Actual360(), comp, freq).discountFactorSecondDerivative(t);
                      })},
                     {"impliedRate",
                      get([&] { return InterestRate::impliedRate(1.03, Actual360(), comp, freq, t).rate(); })},
                     {"impliedFromOne",
                      get([&] { return InterestRate::impliedRate(1.0, Actual360(), comp, freq, t).rate(); })}});
            }
    out.addCase("factors", json::object(), factors);

    const Date d1(15, January, 2026), d2(20, May, 2026), r1(1, January, 2026), r2(1, July, 2026);
    const InterestRate act(0.05, ActualActual(ActualActual::ISMA), Compounded, Semiannual);
    out.addCase(
        "dates", json::object(),
        {{"compoundFactor", get([&] { return act.compoundFactor(d1, d2, r1, r2); })},
         {"compoundFactorOfNoTime", get([&] { return act.compoundFactor(d1, d1, r1, r2); })},
         {"compoundFactorBackwards", get([&] { return act.compoundFactor(d2, d1, r1, r2); })},
         {"discountFactor", get([&] { return act.discountFactor(d1, d2, r1, r2); })},
         {"discountFactorBackwards", get([&] { return act.discountFactor(d2, d1, r1, r2); })},
         {"impliedRate",
          get([&] {
              return InterestRate::impliedRate(1.02, act.dayCounter(), Compounded, Quarterly, d1, d2, r1, r2).rate();
          })},
         {"impliedRateBackwards",
          get([&] { return InterestRate::impliedRate(1.02, Actual360(), Simple, Annual, d2, d1).rate(); })},
         {"equivalentRate",
          get([&] {
              return act.equivalentRate(ActualActual(ActualActual::ISMA), Continuous, Annual, d1, d2, r1, r2).rate();
          })},
         {"equivalentRateOfNoTime",
          get([&] { return act.equivalentRate(Actual360(), Simple, Annual, d1, d1, r1, r2).rate(); })},
         {"equivalentRateBackwards",
          get([&] { return act.equivalentRate(Actual360(), Simple, Annual, d2, d1, r1, r2).rate(); })},
         {"nullRateHasNoFactor", get([&] { return InterestRate().compoundFactor(1.0); })},
         {"nullRateIsZero", InterestRate().rate() == 0.0}});

    json texts = json::array();
    texts.push_back(text(InterestRate()));
    texts.push_back(text(InterestRate(0.0, Actual360(), Simple, Annual)));
    for (const Compounding comp : compoundings)
        texts.push_back(text(InterestRate(0.0312345678, Actual365Fixed(), comp, Quarterly)));
    out.addCase("texts", json::object(), texts);

    // flows inside the first period, at its end and beyond it, for the two mixed conventions
    const Date today(15, May, 2026);
    Settings::instance().evaluationDate() = today;
    Leg leg;
    for (const auto& flow : std::vector<std::pair<Date, Real>>{{Date(1, July, 2026), 3.0},
                                                               {Date(15, November, 2026), 4.0},
                                                               {Date(20, May, 2027), 5.0},
                                                               {Date(15, May, 2029), 104.0}})
        leg.push_back(ext::make_shared<SimpleCashFlow>(flow.second, flow.first));
    json measures = json::array();
    for (const Compounding comp : compoundings)
        for (const Frequency freq : {Annual, Semiannual}) {
            std::ostringstream c;
            c << comp;
            const InterestRate y(0.035, Actual365Fixed(), comp, freq);
            measures.push_back(
                {{"compounding", c.str()},
                 {"frequency", Integer(freq)},
                 {"npv", CashFlows::npv(leg, y, false, today, today)},
                 {"simpleDuration", CashFlows::duration(leg, y, Duration::Simple, false, today, today)},
                 {"modifiedDuration", CashFlows::duration(leg, y, Duration::Modified, false, today, today)},
                 {"macaulayDuration",
                  get([&] { return CashFlows::duration(leg, y, Duration::Macaulay, false, today, today); })},
                 {"convexity", CashFlows::convexity(leg, y, false, today, today)},
                 {"basisPointValue", CashFlows::basisPointValue(leg, y, false, today, today)},
                 {"yieldValueBasisPoint", CashFlows::yieldValueBasisPoint(leg, y, false, today, today)},
                 {"yield", get([&] {
                      return CashFlows::yield(leg, 101.0, Actual365Fixed(), comp, freq, false, today, today, 1.0e-12,
                                              100, 0.05);
                  })}});
        }
    out.addCase("measures", json::object(), measures);
    json names = json::array();
    for (const Frequency f : {NoFrequency, Once, Annual, Semiannual, EveryFourthMonth, Quarterly, Bimonthly, Monthly,
                              EveryFourthWeek, Biweekly, Weekly, Daily, OtherFrequency}) {
        std::ostringstream name;
        name << f;
        names.push_back({{"value", Integer(f)}, {"name", name.str()}});
    }
    out.addCase("frequencies", json::object(), names);

    const InterestRate simple(0.05, Actual360(), Simple, Annual);
    const FlatForward curve(today, 0.03, Actual365Fixed());
    out.addCase(
        "refused", json::object(),
        {{"frequency", message([&] { InterestRate(0.05, Actual360(), Compounded, Once); })},
         {"factor of a negative time", message([&] { simple.compoundFactor(-0.12345678901); })},
         {"factor of a null rate", message([&] { InterestRate().compoundFactor(1.0); })},
         {"factor of a null rate for dates", message([&] { InterestRate().compoundFactor(d1, d2); })},
         {"factor backwards", message([&] { simple.compoundFactor(d2, d1); })},
         {"discount backwards", message([&] { simple.discountFactor(d2, d1); })},
         {"implied by no factor", message([&] { InterestRate::impliedRate(0.0, Actual360(), Simple, Annual, 1.0); })},
         {"implied by one", message([&] { InterestRate::impliedRate(1.0, Actual360(), Simple, Annual, -0.5); })},
         {"implied in no time", message([&] { InterestRate::impliedRate(1.1, Actual360(), Simple, Annual, 0.0); })},
         {"implied backwards", message([&] { InterestRate::impliedRate(1.1, Actual360(), Simple, Annual, d2, d1); })},
         {"equivalent backwards", message([&] { simple.equivalentRate(Actual360(), Simple, Annual, d2, d1); })},
         {"forward backwards", message([&] { curve.forwardRate(d2, d1, Actual360(), Simple); })},
         {"forward backwards in time", message([&] { curve.forwardRate(0.7, 0.1234567, Simple); })}});
    out.write();
    return 0;
}
