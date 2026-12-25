// migration-harness/cpp/probes/math/nan_floors_probe.cpp
// std::max(floor, x) gives the floor when x is not a number: volatilities at a strike that is not a number.

#include <ql/version.hpp>
#include <ql/experimental/volatility/svismilesection.hpp>
#include <ql/pricingengines/vanilla/hestonexpansionengine.hpp>
#include <limits>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("math/nan_floors", QL_VERSION, "nan_floors_probe");
    const Real nan = std::numeric_limits<Real>::quiet_NaN();
    const SviSmileSection svi(1.0, 100.0, std::vector<Real>{0.04, 0.1, 0.1, -0.3, 0.0});
    out.addCase("svi", json::object(), json(svi.volatility(nan)));
    const Real kappa = 1.5, theta = 0.04, sigma = 0.3, v0 = 0.05, rho = -0.4, term = 1.0;
    out.addCase("lpp2", json::object(), json(LPP2HestonExpansion(kappa, theta, sigma, v0, rho, term).impliedVolatility(nan, 100.0)));
    out.addCase("lpp3", json::object(), json(LPP3HestonExpansion(kappa, theta, sigma, v0, rho, term).impliedVolatility(nan, 100.0)));
    out.addCase("forde", json::object(), json(FordeHestonExpansion(kappa, theta, sigma, v0, rho, term).impliedVolatility(nan, 100.0)));
    out.write();
    return 0;
}
