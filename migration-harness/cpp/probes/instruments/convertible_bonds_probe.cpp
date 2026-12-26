// migration-harness/cpp/probes/instruments/convertible_bonds_probe.cpp
// Convertible bonds: values with calls, puts, triggers, dividends and exercises of all types, and the refusals.

#include <ql/version.hpp>
#include <ql/cashflows/dividend.hpp>
#include <ql/exercise.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/bonds/convertiblebonds.hpp>
#include <ql/methods/lattices/binomialtree.hpp>
#include <ql/pricingengines/bond/binomialconvertibleengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    const Date today(16, September, 2015), issue(18, September, 2013), maturity(18, September, 2020);

    CallabilitySchedule calls(int kind) {
        const auto call = [](Real price, Bond::Price::Type type, Callability::Type side, const Date& date) {
            return ext::make_shared<Callability>(Bond::Price(price, type), side, date);
        };
        CallabilitySchedule result;
        if (kind == 1) { // clean and dirty calls, the first is over, two are inside a coupon
            result = {call(99.0, Bond::Price::Clean, Callability::Call, Date(18, March, 2015)),
                      call(104.0, Bond::Price::Clean, Callability::Call, Date(20, March, 2017)),
                      call(103.0, Bond::Price::Dirty, Callability::Call, Date(18, September, 2018)),
                      call(101.0, Bond::Price::Clean, Callability::Call, Date(10, December, 2019))};
        } else if (kind == 2) { // calls with a trigger and a put
            result = {ext::make_shared<SoftCallability>(Bond::Price(101.5, Bond::Price::Clean),
                                                        Date(18, September, 2017), 1.20),
                      call(105.0, Bond::Price::Clean, Callability::Put, Date(18, September, 2018)),
                      ext::make_shared<SoftCallability>(Bond::Price(100.85, Bond::Price::Dirty),
                                                        Date(18, September, 2019), 1.10)};
        } else if (kind == 3) { // later than the maturity
            result = {call(104.0, Bond::Price::Clean, Callability::Call, Date(21, September, 2020))};
        } else if (kind == 4) { // on the settlement date
            result = {call(90.0, Bond::Price::Clean, Callability::Call, Date(18, September, 2015)),
                      call(112.0, Bond::Price::Clean, Callability::Put, Date(21, September, 2015))};
        }
        return result;
    }

    DividendSchedule dividends(int kind) {
        DividendSchedule result;
        if (kind == 1) { // the first one is paid today, before the settlement date of the bond
            for (int i = 0; i < 5; ++i)
                result.push_back(ext::make_shared<FixedDividend>(0.8, Date(20, November, 2015) + i * Years));
        } else if (kind == 2) {
            result.push_back(ext::make_shared<FractionalDividend>(0.03, 40.0, Date(20, November, 2016)));
            result.push_back(ext::make_shared<FixedDividend>(1.0, Date(20, May, 2018)));
        } else if (kind == 3) {
            result.push_back(ext::make_shared<FixedDividend>(60.0, Date(20, May, 2018)));
        }
        return result;
    }

    ext::shared_ptr<Exercise> exercise(int kind) {
        if (kind == 0)
            return ext::make_shared<EuropeanExercise>(maturity);
        if (kind == 1)
            return ext::make_shared<AmericanExercise>(issue, maturity);
        if (kind == 2)
            return ext::make_shared<BermudanExercise>(std::vector<Date>{
                Date(18, September, 2017), Date(20, March, 2018), Date(18, September, 2019), maturity});
        if (kind == 3) // begins after the calls
            return ext::make_shared<AmericanExercise>(Date(1, July, 2019), maturity);
        return ext::shared_ptr<Exercise>();
    }
}

int main() {
    ReferenceWriter out("instruments/convertible_bonds", QL_VERSION, "convertible_bonds_probe");
    Settings::instance().evaluationDate() = today;

    const auto spot = ext::make_shared<SimpleQuote>(40.0);
    const Handle<Quote> underlying(spot);
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.02, Actual360()));
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.05, Actual365Fixed()));
    const Handle<BlackVolTermStructure> vol(
        ext::make_shared<BlackConstantVol>(today, TARGET(), 0.25, Actual365Fixed()));
    const auto process = ext::make_shared<BlackScholesMertonProcess>(underlying, q, r, vol);
    const auto spread = ext::make_shared<SimpleQuote>(0.015);
    const Handle<Quote> creditSpread(spread);
    const auto index = ext::make_shared<Euribor6M>(r);
    index->addFixing(Date(16, March, 2015), 0.01);
    index->addFixing(Date(16, September, 2015), 0.012);

    const Schedule schedule(issue, maturity, 6 * Months, TARGET(), Following, Following, DateGeneration::Backward,
                            false);
    const Schedule once(issue, maturity, Period(Once), TARGET(), Following, Following, DateGeneration::Backward,
                        false);
    const DayCounter thirty = Thirty360(Thirty360::BondBasis);

    // bond: 0 zero, 1 fixed, 2 floating, 3 fixed with step coupons and an ex-coupon period
    const auto make = [&](int bond, int ex, int call, Real ratio, Natural settlementDays,
                          Real redemption) -> ext::shared_ptr<ConvertibleBond> {
        switch (bond) {
          case 0:
            return ext::make_shared<ConvertibleZeroCouponBond>(exercise(ex), ratio, calls(call), issue,
                                                               settlementDays, thirty, once, redemption);
          case 1:
            return ext::make_shared<ConvertibleFixedCouponBond>(exercise(ex), ratio, calls(call), issue,
                                                                settlementDays, std::vector<Rate>(1, 0.04), thirty,
                                                                schedule, redemption);
          case 2:
            return ext::make_shared<ConvertibleFloatingRateBond>(
                exercise(ex), ratio, calls(call), issue, settlementDays, index, 2, std::vector<Spread>(1, 0.004),
                Actual360(), schedule, redemption);
          default:
            return ext::make_shared<ConvertibleFixedCouponBond>(
                exercise(ex), ratio, calls(call), issue, settlementDays, std::vector<Rate>{0.03, 0.035, 0.05}, thirty,
                schedule, redemption, 10 * Days, TARGET(), Preceding, false);
        }
    };

    struct Case {
        int bond, exercise, call, dividend;
        Real ratio;
        Natural settlementDays;
        Real redemption;
        Size steps;
        Real spot;
    };
    std::vector<Case> cases;
    for (int bond = 0; bond < 4; ++bond)
        for (int ex = 0; ex < 4; ++ex)
            for (int call = 0; call < 3; ++call)
                for (int dividend = 0; dividend < 3; ++dividend)
                    cases.push_back({bond, ex, call, dividend, 2.2, 3, 100.0, 61, 40.0});
    cases.push_back({1, 1, 4, 1, 2.2, 2, 105.0, 30, 47.0});  // a call on the settlement date
    cases.push_back({1, 1, 2, 1, 2.2, 0, 0.0, 30, 47.0});    // nothing is redeemed
    cases.push_back({1, 1, 3, 0, 2.2, 3, 100.0, 30, 40.0});  // a call after the maturity
    cases.push_back({1, 4, 0, 0, 2.2, 3, 100.0, 30, 40.0});  // no exercise
    cases.push_back({1, 1, 0, 0, 0.0, 3, 100.0, 30, 40.0});  // no conversion
    cases.push_back({1, 1, 0, 0, -1.25, 3, 100.0, 30, 40.0});
    cases.push_back({1, 1, 0, 0, Null<Real>(), 3, 100.0, 30, 40.0});
    cases.push_back({1, 1, 0, 0, 2.2, 3, -2.5, 30, 40.0});
    cases.push_back({1, 1, 0, 0, 2.2, 3, 100.0, 0, 40.0});   // no steps
    cases.push_back({1, 1, 0, 3, 2.2, 3, 100.0, 30, 40.0});  // dividends above the underlying
    cases.push_back({1, 1, 0, 0, 2.2, 3, 100.0, 30, 0.0});
    for (Size i = 0; i < cases.size(); ++i) {
        const Case& c = cases[i];
        const std::string name = "bond/" + std::to_string(i);
        const json inputs = {{"bond", c.bond},
                             {"exercise", c.exercise},
                             {"call", c.call},
                             {"dividend", c.dividend},
                             {"ratio", c.ratio == Null<Real>() ? json() : json(c.ratio)},
                             {"settlementDays", c.settlementDays},
                             {"redemption", c.redemption},
                             {"steps", c.steps},
                             {"spot", c.spot}};
        spot->setValue(c.spot);
        try {
            const auto bond = make(c.bond, c.exercise, c.call, c.ratio, c.settlementDays, c.redemption);
            bond->setPricingEngine(ext::make_shared<BinomialConvertibleEngine<CoxRossRubinstein> >(
                process, c.steps, creditSpread, dividends(c.dividend)));
            out.addCase(name, inputs,
                        {{"NPV", bond->NPV()},
                         {"settlement value", bond->settlementValue()},
                         {"accrued", bond->accruedAmount()},
                         {"cash flows", bond->cashflows().size()}});
        } catch (const std::exception& e) {
            out.addCase(name, inputs, e.what());
        }
    }
    spot->setValue(40.0);

    // the engine follows the spread, every tree
    const auto bond = make(1, 1, 2, 2.2, 3, 100.0);
    const auto value = [&](const std::string& name, const ext::shared_ptr<PricingEngine>& engine) {
        json result = json::array();
        bond->setPricingEngine(engine);
        for (const Real s : {0.015, 0.04}) {
            spread->setValue(s);
            result.push_back(bond->NPV());
        }
        spread->setValue(0.015);
        out.addCase("tree/" + name, json::object(), result);
    };
    const DividendSchedule paid = dividends(1);
    value("JarrowRudd", ext::make_shared<BinomialConvertibleEngine<JarrowRudd> >(process, 41, creditSpread, paid));
    value("CoxRossRubinstein",
          ext::make_shared<BinomialConvertibleEngine<CoxRossRubinstein> >(process, 41, creditSpread, paid));
    value("AdditiveEQPBinomialTree",
          ext::make_shared<BinomialConvertibleEngine<AdditiveEQPBinomialTree> >(process, 41, creditSpread, paid));
    value("Trigeorgis", ext::make_shared<BinomialConvertibleEngine<Trigeorgis> >(process, 41, creditSpread, paid));
    value("Tian", ext::make_shared<BinomialConvertibleEngine<Tian> >(process, 41, creditSpread, paid));
    value("LeisenReimer",
          ext::make_shared<BinomialConvertibleEngine<LeisenReimer> >(process, 41, creditSpread, paid));
    value("Joshi4", ext::make_shared<BinomialConvertibleEngine<Joshi4> >(process, 41, creditSpread, paid));

    // a volatility that is too low for the drift
    const Handle<BlackVolTermStructure> low(
        ext::make_shared<BlackConstantVol>(today, TARGET(), 0.001, Actual365Fixed()));
    bond->setPricingEngine(ext::make_shared<BinomialConvertibleEngine<CoxRossRubinstein> >(
        ext::make_shared<BlackScholesMertonProcess>(underlying, q, r, low), 5, creditSpread));
    try {
        out.addCase("tree/refused", json::object(), bond->NPV());
    } catch (const std::exception& e) {
        out.addCase("tree/refused", json::object(), e.what());
    }
    out.write();
    return 0;
}
