// migration-harness/cpp/probes/processes/black_scholes_process_probe.cpp
//
// One step of the Black-Scholes processes on sloped curves: exact when the volatility does not depend on the strike,
// the Euler scheme otherwise or when it is forced.

#include <ql/version.hpp>
#include "../common.hpp"

#include <ql/math/matrix.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/ornsteinuhlenbeckprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancecurve.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancesurface.hpp>
#include <ql/termstructures/volatility/equityfx/localconstantvol.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>

using namespace jqml_harness;
using namespace QuantLib;

int main() {
    ReferenceWriter out("processes/black_scholes_process", QL_VERSION, "black_scholes_process_probe");

    const Date today(15, May, 2025);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual365Fixed();
    const std::vector<Date> dates = {today, today + 6 * Months, today + 1 * Years, today + 3 * Years};
    const std::vector<Date> volDates(dates.begin() + 1, dates.end());
    Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    Handle<YieldTermStructure> q(ext::make_shared<ZeroCurve>(dates, std::vector<Rate>{0.01, 0.03, 0.02, 0.05}, dc));
    Handle<YieldTermStructure> r(ext::make_shared<ZeroCurve>(dates, std::vector<Rate>{0.02, 0.05, 0.04, 0.06}, dc));

    Handle<BlackVolTermStructure> flat(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.2, dc));
    Handle<BlackVolTermStructure> curve(
        ext::make_shared<BlackVarianceCurve>(today, volDates, std::vector<Volatility>{0.2, 0.3, 0.25}, dc));
    const std::vector<Real> strikes = {80.0, 100.0, 120.0};
    Matrix vols(3, 3);
    for (Size i = 0; i < 3; ++i)
        for (Size j = 0; j < 3; ++j)
            vols[i][j] = 0.25 - 0.02 * i + 0.01 * j;
    Handle<BlackVolTermStructure> surface(
        ext::make_shared<BlackVarianceSurface>(today, NullCalendar(), volDates, strikes, vols, dc));
    Handle<LocalVolTermStructure> local(ext::make_shared<LocalConstantVol>(today, 0.35, dc));

    auto euler = ext::make_shared<EulerDiscretization>();
    typedef ext::shared_ptr<StochasticProcess1D> Process;
    const std::vector<std::pair<std::string, Process> > processes = {
        {"flat", ext::make_shared<BlackScholesMertonProcess>(spot, q, r, flat)},
        {"curve", ext::make_shared<BlackScholesMertonProcess>(spot, q, r, curve)},
        {"surface", ext::make_shared<BlackScholesMertonProcess>(spot, q, r, surface)},
        {"localVol", ext::make_shared<GeneralizedBlackScholesProcess>(spot, q, r, flat, local)},
        {"curveForced", ext::make_shared<BlackScholesMertonProcess>(spot, q, r, curve, euler, true)},
        {"noDividendForced", ext::make_shared<BlackScholesProcess>(spot, r, curve, euler, true)},
        {"noDividend", ext::make_shared<BlackScholesProcess>(spot, r, curve)},
        {"blackForced", ext::make_shared<BlackProcess>(spot, r, curve, euler, true)},
        {"black", ext::make_shared<BlackProcess>(spot, r, curve)},
        {"fxForced", ext::make_shared<GarmanKohlagenProcess>(spot, q, r, curve, euler, true)},
        {"fx", ext::make_shared<GarmanKohlagenProcess>(spot, q, r, curve)},
        {"ornsteinUhlenbeck", ext::make_shared<OrnsteinUhlenbeckProcess>(0.5, 0.3, 100.0, 90.0)}};

    const Real dw = 0.7;
    for (const auto& p : processes) {
        json steps = json::array();
        const StochasticProcess& process = *p.second;
        for (const auto& step : std::vector<std::pair<Time, Time> >{{0.0, 0.25}, {0.3, 0.5}, {0.9, 1.0}}) {
            const Time t = step.first, dt = step.second;
            const Real x = 105.0;
            json expectation;
            try {
                expectation = p.second->expectation(t, x, dt);
            } catch (Error&) {
                expectation = nullptr;
            }
            steps.push_back({{"t", t}, {"dt", dt}, {"drift", p.second->drift(t, x)},
                             {"diffusion", p.second->diffusion(t, x)}, {"expectation", expectation},
                             {"stdDeviation", p.second->stdDeviation(t, x, dt)},
                             {"variance", p.second->variance(t, x, dt)}, {"evolve", p.second->evolve(t, x, dt, dw)},
                             {"covariance", process.covariance(t, Array(1, x), dt)[0][0]}});
        }
        out.addCase(p.first, json{{"x", 105.0}, {"dw", dw}}, steps);
    }
    out.write();
    return 0;
}
