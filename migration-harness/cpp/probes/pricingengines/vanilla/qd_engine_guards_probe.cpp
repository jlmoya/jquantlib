// migration-harness/cpp/probes/pricingengines/vanilla/qd_engine_guards_probe.cpp
// The QD+ and QD fixed-point engines at their edges: no time left, no spot, no strike, no volatility, rates of all
// signs, and what they refuse.

#include <ql/version.hpp>
#include <ql/exercise.hpp>
#include <ql/instruments/vanillaoption.hpp>
#include <ql/pricingengines/vanilla/qdfpamericanengine.hpp>
#include <ql/pricingengines/vanilla/qdplusamericanengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <cmath>
#include <functional>
#include <limits>
#include <sstream>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

const Date today(16, September, 2015);

using Process = ext::shared_ptr<GeneralizedBlackScholesProcess>;

const std::vector<std::pair<std::string, QdPlusAmericanEngine::SolverType>> solvers = {
    {"Brent", QdPlusAmericanEngine::Brent},   {"Newton", QdPlusAmericanEngine::Newton},
    {"Ridder", QdPlusAmericanEngine::Ridder}, {"Halley", QdPlusAmericanEngine::Halley},
    {"SuperHalley", QdPlusAmericanEngine::SuperHalley}};

// rate and dividend yield
const std::vector<std::pair<Rate, Rate>> rates = {{0.05, 0.02},   {0.02, 0.05},  {0.03, 0.03},
                                                  {0.0, 0.0},     {-0.02, -0.01}, {-0.01, -0.02},
                                                  {0.0, -0.02},   {0.05, -0.01}, {-0.02, 0.03}};

ext::shared_ptr<PricingEngine> engine(const std::string& name, const Process& p) {
    for (const auto& [solver, type] : solvers)
        if (name == "qdplus/" + solver)
            return ext::make_shared<QdPlusAmericanEngine>(p, 8, type);
    if (name == "qdfp/fast")
        return ext::make_shared<QdFpAmericanEngine>(p, QdFpAmericanEngine::fastScheme());
    if (name == "qdfp/fast/A")
        return ext::make_shared<QdFpAmericanEngine>(p, QdFpAmericanEngine::fastScheme(), QdFpAmericanEngine::FP_A);
    if (name == "qdfp/fast/B")
        return ext::make_shared<QdFpAmericanEngine>(p, QdFpAmericanEngine::fastScheme(), QdFpAmericanEngine::FP_B);
    if (name == "qdfp/accurate")
        return ext::make_shared<QdFpAmericanEngine>(p, QdFpAmericanEngine::accurateScheme());
    QL_REQUIRE(name == "qdfp/high", name);
    return ext::make_shared<QdFpAmericanEngine>(p, QdFpAmericanEngine::highPrecisionScheme());
}

json number(Real x) {
    if (std::isnan(x))
        return "NaN";
    if (std::isinf(x))
        return x > 0 ? "Infinity" : "-Infinity";
    return x;
}

json outcome(const std::function<json()>& f) {
    try {
        return f();
    } catch (const std::exception& e) {
        return {{"error", e.what()}};
    }
}

Process process(Real spot, Rate r, Rate q, Volatility vol, const Date& reference = today) {
    const DayCounter dc = Actual365Fixed();
    return ext::make_shared<BlackScholesMertonProcess>(
        Handle<Quote>(ext::make_shared<SimpleQuote>(spot)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(reference, q, dc)),
        Handle<YieldTermStructure>(ext::make_shared<FlatForward>(reference, r, dc)),
        Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(reference, NullCalendar(), vol, dc)));
}

void add(ReferenceWriter& out, const std::string& name, Option::Type side, Real spot, Real strike, Rate r, Rate q,
         Volatility vol, Integer days, Integer reference = 0) {
    VanillaOption option(ext::make_shared<PlainVanillaPayoff>(side, strike),
                         ext::make_shared<AmericanExercise>(today, today + days));
    option.setPricingEngine(engine(name, process(spot, r, q, vol, today + reference)));
    std::ostringstream id;
    id << name << "/" << side << "/s" << spot << "/k" << strike << "/r" << r << "/q" << q << "/v" << vol << "/d"
       << days << "/ref" << reference;
    out.addCase(id.str(),
                {{"engine", name}, {"side", int(side)}, {"spot", spot}, {"strike", strike}, {"r", r}, {"q", q},
                 {"vol", vol}, {"days", days}, {"reference", reference}},
                outcome([&] { return number(option.NPV()); }));
}

} // namespace

int main() {
    ReferenceWriter out("pricingengines/vanilla/qd_engine_guards", QL_VERSION, "qd_engine_guards_probe");
    Settings::instance().evaluationDate() = today;
    // an option that ends today is still priced
    Settings::instance().includeReferenceDateEvents() = true;

    for (Option::Type side : {Option::Call, Option::Put}) {
        for (const std::string name : {"qdplus/Halley", "qdfp/fast"})
            for (Real spot : {0.0, 1e-20, 60.0, 100.0, 140.0})
                for (Real strike : {0.0, 100.0})
                    for (Volatility vol : {0.0, 1e-9, 0.2})
                        for (Integer days : {0, 365})
                            for (const auto& [r, q] : rates)
                                if (strike > 0.0 || r == 0.05)
                                    add(out, name, side, spot, strike, r, q, vol, days);
        for (const std::string name : {"qdplus/Brent", "qdplus/Newton", "qdplus/Ridder", "qdplus/SuperHalley",
                                       "qdfp/fast/A", "qdfp/fast/B", "qdfp/accurate", "qdfp/high"})
            for (Real spot : {0.0, 1e-20, 60.0, 100.0, 140.0})
                for (Integer days : {0, 365})
                    for (const auto& [r, q] : rates)
                        add(out, name, side, spot, 100.0, r, q, 0.2, days);
        for (const std::string name : {"qdplus/Halley", "qdfp/fast"}) {
            add(out, name, side, -1.0, 100.0, 0.05, 0.02, 0.2, 365);
            add(out, name, side, 100.0, -1.0, 0.05, 0.02, 0.2, 365);
            add(out, name, side, 100.0, 100.0, 0.05, 0.02, -0.2, 365);
            add(out, name, side, 100.0, 100.0, 0.05, 0.02, 0.2, 5, 10);
        }
    }

    for (const std::string name : {"qdplus/Halley", "qdfp/fast"})
        out.addCase("no process/" + name, {{"engine", name}}, outcome([&] {
            VanillaOption option(ext::make_shared<PlainVanillaPayoff>(Option::Put, 100.0),
                                 ext::make_shared<AmericanExercise>(today, today + 365));
            option.setPricingEngine(engine(name, Process()));
            return number(option.NPV());
        }));

    const Real nan = std::numeric_limits<Real>::quiet_NaN();
    std::vector<std::pair<Rate, Rate>> all = rates;
    for (const auto& p : std::vector<std::pair<Rate, Rate>>{{nan, nan}, {0.05, nan}, {nan, 0.05}, {-0.02, nan}})
        all.push_back(p);
    for (const auto& [r, q] : all) {
        std::ostringstream id;
        id << "/r" << r << "/q" << q;
        out.addCase("xmax" + id.str(), {{"r", number(r)}, {"q", number(q)}},
                    outcome([&, r = r, q = q] { return number(QdPlusAmericanEngine::xMax(100.0, r, q)); }));
        for (const auto& [solver, type] : solvers)
            for (Real spot : {0.0, 50.0, 100.0})
                for (Time tau : {0.0, 1e-20, 1e-6, 0.25})
                    for (Integer maxIter : {-1, 1, 3}) {
                        if (maxIter > 0 && (std::isnan(r) || std::isnan(q)))
                            continue;
                        std::ostringstream b;
                        b << "boundary/" << solver << "/s" << spot << id.str() << "/t" << tau << "/i" << maxIter;
                        out.addCase(b.str(),
                                    {{"solver", solver}, {"spot", spot}, {"r", number(r)}, {"q", number(q)},
                                     {"tau", tau}, {"max_iter", maxIter}},
                                    outcome([&, r = r, q = q, type = type] {
                                        const QdPlusAmericanEngine e(Process(), 8, type, 1e-6,
                                                                     maxIter < 0 ? Null<Size>() : Size(maxIter));
                                        const auto x = e.putExerciseBoundaryAtTau(spot, 100.0, r, q, 0.2, 1.0, tau);
                                        return json::array({x.first, number(x.second)});
                                    }));
                    }
    }
    out.write();
    return 0;
}
