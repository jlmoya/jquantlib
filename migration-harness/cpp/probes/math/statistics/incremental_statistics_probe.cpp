// migration-harness/cpp/probes/math/statistics/incremental_statistics_probe.cpp
// IncrementalStatistics for no samples, for few, for constant data, for weights of zero and for data whose mean is far
// larger than its deviation. C++ delegates to Boost, whose estimators differ in rounding: the variance is iterative,
// skewness and kurtosis come from raw moments. A value that cannot be computed is stored as the text of the error.

#include "../../common.hpp"
#include <ql/errors.hpp>
#include <ql/math/statistics/incrementalstatistics.hpp>
#include <ql/version.hpp>
#include <cmath>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {
    json number(Real x) {
        if (std::isnan(x))
            return "NaN";
        if (std::isinf(x))
            return x > 0 ? "Infinity" : "-Infinity";
        return x;
    }

    json attempt(const std::function<Real()>& f) {
        try {
            return number(f());
        } catch (const Error& e) {
            return json{{"error", e.what()}};
        }
    }

    json results(const IncrementalStatistics& s) {
        return {{"samples", s.samples()},
                {"weightSum", s.weightSum()},
                {"downsideSamples", s.downsideSamples()},
                {"downsideWeightSum", s.downsideWeightSum()},
                {"mean", attempt([&] { return s.mean(); })},
                {"variance", attempt([&] { return s.variance(); })},
                {"standardDeviation", attempt([&] { return s.standardDeviation(); })},
                {"errorEstimate", attempt([&] { return s.errorEstimate(); })},
                {"skewness", attempt([&] { return s.skewness(); })},
                {"kurtosis", attempt([&] { return s.kurtosis(); })},
                {"min", attempt([&] { return s.min(); })},
                {"max", attempt([&] { return s.max(); })},
                {"downsideVariance", attempt([&] { return s.downsideVariance(); })},
                {"downsideDeviation", attempt([&] { return s.downsideDeviation(); })}};
    }
}

int main() {
    jqml_harness::ReferenceWriter out("math/statistics/incremental_statistics", QL_VERSION,
                                      "math/statistics/incremental_statistics_probe.cpp");
    struct Case {
        std::string name;
        std::vector<Real> x, w;
    };
    std::vector<Case> cases = {
        {"none", {}, {}},
        {"one", {1.5}, {1.0}},
        {"one negative", {-1.5}, {0.5}},
        {"one without weight", {1.5}, {0.0}},
        {"two", {1.5, -2.25}, {1.0, 1.0}},
        {"two negative", {-1.5, -2.25}, {0.3, 0.9}},
        {"three", {1.5, -2.25, 0.7}, {1.0, 1.0, 1.0}},
        {"three weighted", {1.5, -2.25, -0.7}, {0.2, 1.4, 0.75}},
        {"four", {1.5, -2.25, 0.7, 11.0}, {1.0, 1.0, 1.0, 1.0}},
        {"positive", {1.5, 2.25, 0.7, 11.0}, {1.0, 1.0, 1.0, 1.0}},
        {"zeros", {0.0, 0.0, 0.0, 0.0, 0.0}, {1.0, 1.0, 1.0, 1.0, 1.0}},
        {"constant", {2.0, 2.0, 2.0, 2.0, 2.0}, {1.0, 1.0, 1.0, 1.0, 1.0}},
        {"starts without weight", {5.0, 1.5, -2.25, 0.7, 11.0}, {0.0, 1.0, 0.5, 2.0, 1.0}},
        {"stops without weight", {1.5, -2.25, 0.7, 11.0, -5.0}, {1.0, 0.5, 2.0, 1.0, 0.0}},
        {"no weight at all", {1.5, -2.25, -0.7, 11.0}, {0.0, 0.0, 0.0, 0.0}},
        {"skewed", {}, {}},
        {"far from zero", {}, {}},
        {"very far from zero", {}, {}},
    };
    for (int i = 0; i < 40; ++i) {
        const Real t = Real((i * 17) % 40) / 8.0;
        cases[15].x.push_back(t * t * t - 5.0);
        cases[15].w.push_back(0.25 + (i % 3));
        cases[16].x.push_back(1000.0 + t);
        cases[16].w.push_back(1.0);
        cases[17].x.push_back(1.0e8 + 0.01 * t);
        cases[17].w.push_back(1.0);
    }
    for (const Case& c : cases) {
        IncrementalStatistics s;
        s.addSequence(c.x.begin(), c.x.end(), c.w.begin());
        out.addCase(c.name, {{"x", c.x}, {"w", c.w}}, results(s));
    }
    IncrementalStatistics s;
    s.add(-3.0);
    s.reset();
    out.addCase("reset", {{"x", json::array()}, {"w", json::array()}}, results(s));
    json negative;
    try {
        s.add(1.0, -0.5);
    } catch (const Error& e) {
        negative = e.what();
    }
    out.addCase("negative weight", json::object(), negative);
    out.write();
    return 0;
}
