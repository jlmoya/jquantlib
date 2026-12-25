// migration-harness/cpp/probes/models/marketmodels/volatility_interpolation_probe.cpp
// VolatilityInterpolationSpecifierabcd: variances of the short rates, also after scaling and with a last caplet vol.

#include <ql/version.hpp>
#include <ql/models/marketmodels/models/piecewiseconstantabcdvariance.hpp>
#include <ql/models/marketmodels/models/volatilityinterpolationspecifierabcd.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("models/marketmodels/volatility_interpolation", QL_VERSION, "volatility_interpolation_probe");

    struct Grid { Size period, offset, bigRates; };
    for (const Grid& grid : {Grid{2, 1, 3}, Grid{3, 0, 2}, Grid{1, 2, 4}, Grid{2, 0, 1}}) {
        std::vector<Time> smallTimes, bigTimes;
        for (Size i = 0; i <= grid.offset + grid.period * grid.bigRates; ++i)
            smallTimes.push_back(0.5 * (i + 1.0));
        for (Size j = 0; j <= grid.bigRates; ++j)
            bigTimes.push_back(smallTimes[grid.offset + j * grid.period]);
        std::vector<PiecewiseConstantAbcdVariance> originals;
        for (Size i = 0; i < grid.bigRates; ++i)
            originals.emplace_back(0.05 - 0.01 * i, 0.10 + 0.02 * i, 0.5 + 0.1 * i, 0.12 + 0.01 * i, i, bigTimes);

        const auto variances = [](const std::vector<ext::shared_ptr<PiecewiseConstantVariance>>& all) {
            json result = json::array();
            for (const auto& v : all)
                result.push_back(v->variances());
            return result;
        };
        VolatilityInterpolationSpecifierabcd specifier(grid.period, grid.offset, originals, smallTimes);
        json expected{{"big_rates", specifier.getNoBigRates()},
                      {"small_rates", specifier.getNoSmallRates()},
                      {"original", variances(specifier.originalVariances())},
                      {"interpolated", variances(specifier.interpolatedVariances())}};
        std::vector<Real> scales;
        for (Size i = 0; i < grid.bigRates; ++i)
            scales.push_back(1.1 + 0.2 * i);
        specifier.setScalingFactors(scales);
        expected["scaled"] = variances(specifier.interpolatedVariances());
        specifier.setLastCapletVol(0.17);
        expected["scaled_last_vol"] = variances(specifier.interpolatedVariances());
        const VolatilityInterpolationSpecifierabcd given(grid.period, grid.offset, originals, smallTimes, 0.17);
        expected["last_vol"] = variances(given.interpolatedVariances());
        out.addCase("period " + std::to_string(grid.period) + ", offset " + std::to_string(grid.offset),
                    json{{"period", grid.period}, {"offset", grid.offset}, {"big_rates", grid.bigRates}}, expected);
    }
    out.write();
    return 0;
}
