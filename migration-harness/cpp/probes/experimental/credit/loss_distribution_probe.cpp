// migration-harness/cpp/probes/experimental/credit/loss_distribution_probe.cpp
// Distribution, the discretized density of the loss models: its buckets, everything that it calculates, and its messages.

#include <ql/version.hpp>
#include <ql/experimental/credit/distribution.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    template <class F> json value(const F& f) {
        try { return f(); } catch (const std::exception& e) { return e.what(); }
    }

    json buckets(Distribution d) {
        json j;
        j["size"] = d.size();
        j["x"] = d.x();
        j["dx"] = d.dx();
        return j;
    }

    json contents(Distribution& d, Size n) {
        json j = buckets(d);
        json density = json::array(), cumulative = json::array(), excess = json::array();
        for (Size i = 0; i < n; ++i) {
            density.push_back(d.density(i));
            cumulative.push_back(d.cumulative(i));
            excess.push_back(d.excess(i));
        }
        j["density"] = density;
        j["cumulative"] = cumulative;
        j["excess"] = excess;
        return j;
    }

    json everything(Distribution d) {
        json j = contents(d, d.size());
        json cumulativeExcess = json::array(), average = json::array();
        for (Size i = 0; i < d.size(); ++i) {
            cumulativeExcess.push_back(d.cumulativeExcess(i));
            average.push_back(d.average(i));
        }
        j["cumulative excess"] = cumulativeExcess;
        j["average"] = average;
        j["expected value"] = d.expectedValue();
        const auto square = [](Real x) { return x * x; };
        j["expected square"] = d.expectedValue(square);
        for (Real q : {0.0, 0.3, 0.5, 0.95, 1.0}) {
            j["confidence level"].push_back(value([&]() -> json { return d.confidenceLevel(q); }));
            j["shortfall"].push_back(value([&]() -> json { return d.expectedShortfall(q); }));
        }
        for (Real x : {0.7, 1.1, 1.5, 2.0, 2.5}) {
            j["cumulative density"].push_back(value([&]() -> json { return d.cumulativeDensity(x); }));
            j["tranche value"].push_back(value([&]() -> json { return d.trancheExpectedValue(0.4, x); }));
            j["excess between"].push_back(value([&]() -> json { return d.cumulativeExcessProbability(0.4, x); }));
        }
        return j;
    }
}

int main() {
    ReferenceWriter out("experimental/credit/loss_distribution", QL_VERSION, "loss_distribution_probe");
    {
        // the limits are sums of the widths, and the last bucket ends exactly at the end of the domain
        const std::vector<std::tuple<int, Real, Real>> domains{
            {10, 0.0, 1.0}, {5, 0.0, 1.0}, {8, 0.0, 1.0}, {7, 0.1, 2.3}, {20, 0.0, 60.0}, {13, -1.0, 0.7}, {1, 0.0, 3.0}, {100, 0.0, 1.0}};
        json j;
        for (const auto& [n, a, b] : domains) {
            Distribution d(n, a, b);
            json e = buckets(d);
            e["n"] = n;
            e["from"] = a;
            e["to"] = b;
            // the limits that a caller calculates with a product
            for (int i = 0; i <= n; ++i)
                e["located"].push_back(d.locate(a + i * (b - a) / n));
            j.push_back(e);
        }
        out.addCase("buckets", json::object(), j);
    }
    {
        Distribution densities(10, 0.0, 2.0);
        const Real values[] = {0.9, 0.7, 0.5, 0.6, 0.0, 0.8, 0.3, 0.2, 0.6, 0.4};
        for (int i = 0; i < 10; ++i) densities.addDensity(i, values[i]);
        densities.addAverage(4, 3.0);
        densities.addAverage(5, 0.25);
        out.addCase("densities", json::object(), everything(densities));

        Distribution samples(10, 0.0, 2.0);
        for (int i = 0; i < 40; ++i) samples.add(-0.1 + i * i * 0.0015);
        samples.add(0.6);
        samples.add(1.2);
        samples.add(2.0);
        samples.add(3.0);
        out.addCase("samples", json::object(), everything(samples));

        json j;
        for (const auto& [a, b] : std::vector<std::pair<Real, Real>>{{0.0, 1.0}, {0.3, 1.1}, {0.4, 1.4}, {0.6, 2.0}, {1.7, 1.9}}) {
            Distribution d = densities;
            d.tranche(a, b);
            json e = contents(d, d.size());
            e["from"] = a;
            e["to"] = b;
            e["expected value"] = d.expectedValue();
            j.push_back(e);
        }
        out.addCase("tranches", json::object(), j);
    }
    {
        // widths of 1/8 are exact in floating point
        Distribution a(8, 0.0, 1.0), b(4, 0.0, 0.5);
        for (int i = 0; i < 8; ++i) a.addDensity(i, 0.3 + 0.1 * i);
        for (int i = 0; i < 4; ++i) b.addDensity(i, 2.0 - 0.3 * i);
        Distribution c = ManipulateDistribution::convolve(a, b);
        out.addCase("convolution", json::object(), contents(c, c.size()));
    }
    {
        json j;
        const Distribution five(5, 0.0, 1.0), eight(8, 0.0, 1.0);
        Distribution d(8, 0.5, 1.5);
        const auto convolution = [](const Distribution& a, const Distribution& b) {
            return value([&]() -> json { return ManipulateDistribution::convolve(a, b).size(); });
        };
        j["convolution, sizes differ"] = convolution(eight, Distribution(4, 0.0, 1.0));
        j["convolution, first varies"] = convolution(five, five);
        j["convolution, second varies"] = convolution(Distribution(1, 0.0, 0.2), five);
        j["convolution, offset"] = convolution(d, eight);
        j["below"] = value([&]() -> json { return d.locate(0.4); });
        j["above"] = value([&]() -> json { return d.dx(1.75); });
        j["density of a bucket"] = value([&]() -> json { d.addDensity(8, 1.0); return 0; });
        j["average of a bucket"] = value([&]() -> json { d.addAverage(-1, 1.0); return 0; });
        j["cumulative density of 0"] = value([&]() -> json { return d.cumulativeDensity(0.0); });
        j["cumulative density above"] = value([&]() -> json { return d.cumulativeDensity(1.75); });
        j["excess, end"] = value([&]() -> json { return d.cumulativeExcessProbability(0.6, 1.75); });
        j["excess, start"] = value([&]() -> json { return d.cumulativeExcessProbability(0.4, 1.0); });
        j["percentile"] = value([&]() -> json { return d.expectedShortfall(1.5); });
        j["tranche, order"] = value([&]() -> json { d.tranche(1.0, 1.0); return 0; });
        j["tranche, too large"] = value([&]() -> json { d.tranche(0.6, 1.75); return 0; });
        out.addCase("messages", json::object(), j);
    }
    out.write();
    return 0;
}
