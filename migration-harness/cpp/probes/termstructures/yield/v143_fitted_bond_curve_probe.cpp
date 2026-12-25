// migration-harness/cpp/probes/termstructures/yield/v143_fitted_bond_curve_probe.cpp
//
// FittedBondDiscountCurve with every fitting method: the weights (by default the inverse modified durations), the
// result of the optimization and the discount factors; cut-off times, given weights, L2 penalties, another
// optimization method, both kinds of reference date; what happens when a quote, the evaluation date or the guess
// changes; and what is refused.

#include <ql/version.hpp>
#include "../../common.hpp"

#include <ql/instruments/bonds/fixedratebond.hpp>
#include <ql/instruments/bonds/zerocouponbond.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/yield/bondhelpers.hpp>
#include <ql/termstructures/yield/fittedbonddiscountcurve.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/nonlinearfittingmethods.hpp>
#include <ql/time/calendars/canada.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>

using namespace jqml_harness;
using namespace QuantLib;

namespace {

const Date today(15, July, 2019);
const DayCounter dc = Actual365Fixed();

struct Market {
    std::vector<ext::shared_ptr<SimpleQuote> > quotes;
    std::vector<ext::shared_ptr<BondHelper> > helpers;

    void add(const Date& start, const Date& end, Rate coupon, Real quote, Bond::Price::Type type) {
        const Schedule schedule(start, end, 6 * Months, Canada(), Following, Following, DateGeneration::Backward, false);
        const auto bond = ext::make_shared<FixedRateBond>(2, 100.0, schedule, std::vector<Rate>(1, coupon),
                                                          ActualActual(ActualActual::ISDA));
        quotes.push_back(ext::make_shared<SimpleQuote>(quote));
        helpers.push_back(ext::make_shared<BondHelper>(Handle<Quote>(quotes.back()), bond, type));
    }

    Market() {
        add(Date(3, February, 2013), Date(3, February, 2020), 0.046, 101.21, Bond::Price::Clean);
        add(Date(12, June, 2015), Date(12, June, 2020), 0.0295, 100.627, Bond::Price::Clean);
        add(Date(24, November, 2017), Date(24, November, 2020), 0.02689, 100.4, Bond::Price::Dirty);
        add(Date(21, February, 2017), Date(21, February, 2022), 0.0338, 101.67, Bond::Price::Clean);
        add(Date(1, June, 2014), Date(1, June, 2024), 0.025, 99.1, Bond::Price::Clean);
        add(Date(1, June, 2017), Date(1, June, 2027), 0.03, 100.3, Bond::Price::Clean);
        quotes.push_back(ext::make_shared<SimpleQuote>(72.5));
        helpers.push_back(ext::make_shared<BondHelper>(
            Handle<Quote>(quotes.back()), ext::make_shared<ZeroCouponBond>(2, Canada(), 100.0, Date(2, July, 2030))));
    }
};

json array(const Array& a) {
    json j = json::array();
    for (Real x : a)
        j.push_back(x);
    return j;
}

json results(const FittedBondDiscountCurve& curve) {
    const FittedBondDiscountCurve::FittingMethod& fit = curve.fitResults();
    json discounts = json::array(), numbers = json::array();
    for (Time t : {0.0, 0.25, 1.0, 2.75, 5.0, 9.5, 12.0})
        discounts.push_back(curve.discount(t, true));
    const Date reference = curve.referenceDate();
    for (const auto n : {Integer(curve.numberOfBonds()), Integer(fit.size()), fit.numberOfIterations(),
                         Integer(fit.errorCode()), Integer(curve.maxDate() - today), Integer(reference - today)})
        numbers.push_back(n);
    const Real cost = fit.minimumCostValue();
    return json{{"weights", array(fit.weights())}, {"solution", array(fit.solution())},
                {"cost", cost == Null<Real>() ? json(nullptr) : json(cost)}, {"discounts", discounts},
                {"numbers", numbers}};
}

template <class F>
json attempt(F f) {
    try {
        return f();
    } catch (const std::exception& e) {
        return json{{"refused", e.what()}};
    }
}

}

int main() {
    ReferenceWriter out("termstructures/yield/v143_fitted_bond_curve", QL_VERSION, "v143_fitted_bond_curve_probe");
    const ext::shared_ptr<OptimizationMethod> simplex;
    const auto levenberg = ext::make_shared<LevenbergMarquardt>();
    const Array none;
    const Real max = QL_MAX_REAL;
    const std::vector<Time> knots = {-20.0, -10.0, -5.0, 0.0, 2.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0};
    const std::vector<Time> nodes = {1.0, 3.0, 6.0, 12.0};
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> base(ext::make_shared<FlatForward>(today - 30, 0.02, dc));

    struct Case {
        std::string name;
        ext::shared_ptr<FittedBondDiscountCurve::FittingMethod> method;
        Array parameters; // for the evaluation without a fit
        Array guess;      // where all zeros, the default, give no discount factors
    };
    const Array splines = {0.9, -0.3, 0.2, 0.1, 0.05, -0.02, 0.03, -0.01, 0.04};
    const Array fixedKappa = {0.4, -0.3, 0.2, 0.1, 0.05};
    const Array siegel = {0.03, -0.01, 0.005, 0.4};
    const Array svensson = {0.03, -0.01, 0.005, 0.01, 0.4, 0.9};
    const Array bSplines = {1.3, 0.9, 0.8, 0.7, 0.6, 0.5};
    const Array cubic = {0.98, 0.94, 0.85, 0.7};
    const Array polynomial = {-0.02, 0.0003, 0.00001};
    // without a constraint at zero the scale of the discount factors is free: the penalties fix it
    const Array freeSplines = {0.9, -0.3, 0.2, 0.1, 0.05, -0.02, 0.03, -0.01, 0.04, 0.05};
    const Array freeBSplines = {1.2, 1.0, 0.9, 0.8, 0.7, 0.6, 0.5};
    const Array freePolynomial = {1.02, -0.02, 0.0003, 0.00001};
    const std::vector<Case> cases = {
        {"exponential_splines", ext::make_shared<ExponentialSplinesFitting>(true), splines, none},
        {"exponential_splines_free",
         ext::make_shared<ExponentialSplinesFitting>(false, none, simplex, Array(10, 0.01)), freeSplines,
         freeSplines},
        {"exponential_splines_kappa", ext::make_shared<ExponentialSplinesFitting>(true, 6, 0.05), fixedKappa, none},
        {"exponential_splines_cutoffs",
         ext::make_shared<ExponentialSplinesFitting>(true, none, none, 0.5, 6.0, 6, 0.05), fixedKappa, none},
        {"nelson_siegel", ext::make_shared<NelsonSiegelFitting>(), siegel, none},
        {"nelson_siegel_cutoffs", ext::make_shared<NelsonSiegelFitting>(none, simplex, none, 0.5, 6.0), siegel, none},
        {"nelson_siegel_weights",
         ext::make_shared<NelsonSiegelFitting>(Array{0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7}), siegel, none},
        {"nelson_siegel_levenberg", ext::make_shared<NelsonSiegelFitting>(none, levenberg), siegel, none},
        {"svensson", ext::make_shared<SvenssonFitting>(), svensson, none},
        {"svensson_cutoffs", ext::make_shared<SvenssonFitting>(none, simplex, none, 0.5, 6.0), svensson, none},
        {"b_splines", ext::make_shared<CubicBSplinesFitting>(knots, true), bSplines, none},
        {"b_splines_free", ext::make_shared<CubicBSplinesFitting>(knots, false, none, simplex, Array(7, 0.01)),
         freeBSplines, freeBSplines},
        {"b_splines_cutoffs", ext::make_shared<CubicBSplinesFitting>(knots, true, none, none, 0.5, 6.0), bSplines,
         bSplines},
        {"natural_cubic", ext::make_shared<NaturalCubicFitting>(nodes), cubic, none},
        {"natural_cubic_cutoffs", ext::make_shared<NaturalCubicFitting>(nodes, none, none, 0.5, 6.0), cubic, cubic},
        {"polynomial", ext::make_shared<SimplePolynomialFitting>(3, true), polynomial, none},
        {"polynomial_free", ext::make_shared<SimplePolynomialFitting>(3, false, none, simplex, Array(4, 0.01)),
         freePolynomial, freePolynomial},
        {"polynomial_cutoffs", ext::make_shared<SimplePolynomialFitting>(3, true, none, none, 0.5, 6.0), polynomial,
         polynomial},
        {"spread", ext::make_shared<SpreadFittingMethod>(ext::make_shared<NelsonSiegelFitting>(), base), siegel,
         none},
        {"spread_cutoffs",
         ext::make_shared<SpreadFittingMethod>(ext::make_shared<NelsonSiegelFitting>(), base, 0.5, 6.0), siegel,
         none}};

    for (const auto& c : cases) {
        for (Size evaluations : {0, 101, 10000}) {
            // these end in a long valley: rounding decides how far they get
            if (evaluations == 10000 && (c.name == "exponential_splines" || c.name == "exponential_splines_free" ||
                                         c.name == "nelson_siegel_weights"))
                continue;
            Market market;
            FittedBondDiscountCurve curve(today, market.helpers, dc, *c.method, 1.0e-10, evaluations,
                                          evaluations == 0 ? c.parameters : c.guess);
            out.addCase(c.name + "/" + std::to_string(evaluations), json::object(),
                        attempt([&] { return results(curve); }));
        }
    }

    const NelsonSiegelFitting nelsonSiegel;
    const Array guess = {0.02, 0.01, -0.01, 0.3};
    {
        Market market;
        FittedBondDiscountCurve curve(today, market.helpers, dc, nelsonSiegel, 1.0e-8, 80, guess, 0.05, 20);
        out.addCase("settings", json::object(), attempt([&] { return results(curve); }));
    }
    {
        Market market;
        const NelsonSiegelFitting penalty(none, simplex, Array{0.5, 1.0, 1.5, 2.0});
        FittedBondDiscountCurve curve(today, market.helpers, dc, penalty, 1.0e-10, 101, guess);
        out.addCase("l2", json::object(), attempt([&] { return results(curve); }));
    }
    {
        // every change starts another fit from the last solution
        Market market;
        FittedBondDiscountCurve curve(1, Canada(), market.helpers, dc, nelsonSiegel, 1.0e-10, 101);
        out.addCase("settlement_days", json::object(), attempt([&] { return results(curve); }));
        market.quotes[4]->setValue(98.2);
        out.addCase("settlement_days/quote_changed", json::object(), attempt([&] { return results(curve); }));
        Settings::instance().evaluationDate() = today + 14;
        out.addCase("settlement_days/date_changed", json::object(), attempt([&] { return results(curve); }));
        curve.resetGuess(guess);
        out.addCase("settlement_days/guess_reset", json::object(), attempt([&] { return results(curve); }));
        out.addCase("settlement_days/wrong_guess", json::object(), attempt([&] {
                        curve.resetGuess(Array{0.01, 0.02});
                        return results(curve);
                    }));
        curve.resetGuess(none);
        out.addCase("settlement_days/no_guess", json::object(), attempt([&] { return results(curve); }));
        market.quotes[2]->reset();
        out.addCase("settlement_days/no_quote", json::object(), attempt([&] { return results(curve); }));
        Settings::instance().evaluationDate() = today;
    }
    {
        // parameters without a fit
        FittedBondDiscountCurve curve(today, nelsonSiegel, guess, today + 3650, dc);
        out.addCase("parameters", json::object(), attempt([&] { return results(curve); }));
        FittedBondDiscountCurve moving(1, Canada(), nelsonSiegel, guess, today + 3650, dc);
        out.addCase("parameters/settlement_days", json::object(), attempt([&] { return results(moving); }));
        FittedBondDiscountCurve wrong(today, nelsonSiegel, Array{0.01}, today + 3650, dc);
        out.addCase("parameters/wrong_size", json::object(), attempt([&] { return results(wrong); }));
        FittedBondDiscountCurve noDate(today, nelsonSiegel, guess, Date(), dc);
        out.addCase("parameters/no_date", json::object(), attempt([&] { return results(noDate); }));
        Market market;
        FittedBondDiscountCurve bonds(today, market.helpers, dc, nelsonSiegel, 1.0e-10, 0, guess);
        out.addCase("parameters/bonds", json::object(), attempt([&] { return results(bonds); }));
    }
    {
        Market market;
        FittedBondDiscountCurve noBonds(today, {}, dc, nelsonSiegel);
        out.addCase("refused/no_bonds", json::object(), attempt([&] { return results(noBonds); }));
        const NelsonSiegelFitting twoWeights(Array{0.5, 0.5});
        FittedBondDiscountCurve weights(today, market.helpers, dc, twoWeights);
        out.addCase("refused/weights", json::object(), attempt([&] { return results(weights); }));
        const NelsonSiegelFitting twoPenalties(none, simplex, Array{0.5, 0.5});
        FittedBondDiscountCurve penalties(today, market.helpers, dc, twoPenalties, 1.0e-10, 101, guess);
        out.addCase("refused/penalties", json::object(), attempt([&] { return results(penalties); }));
        const NelsonSiegelFitting penalty(none, simplex, Array{0.5, 0.5, 0.5, 0.5});
        FittedBondDiscountCurve noGuess(today, market.helpers, dc, penalty);
        out.addCase("refused/penalties_without_guess", json::object(), attempt([&] { return results(noGuess); }));
        FittedBondDiscountCurve wrongGuess(today, market.helpers, dc, nelsonSiegel, 1.0e-10, 101, Array{0.01});
        out.addCase("refused/guess", json::object(), attempt([&] { return results(wrongGuess); }));
        FittedBondDiscountCurve late(today + 30, market.helpers, dc, nelsonSiegel);
        out.addCase("refused/settlement_before_reference", json::object(), attempt([&] { return results(late); }));
        market.add(Date(16, July, 2018), Date(16, July, 2019), 0.02, 100.0, Bond::Price::Clean);
        FittedBondDiscountCurve matured(today, market.helpers, dc, nelsonSiegel);
        out.addCase("refused/not_tradable", json::object(), attempt([&] { return results(matured); }));
    }
    out.write();
    return 0;
}
