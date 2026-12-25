// migration-harness/cpp/probes/math/randomnumbers/sobol_direction_integers_probe.cpp
// Every direction integer of every table of SobolRsg, as a hash per bit over all dimensions: without the Gray code,
// skipTo(2^b - 1) returns direction integer b itself. The dimensions go beyond the end of each table, where the
// integers are random. Then the high-dimensional integrals of test-suite/lowdiscrepancysequences.cpp.

#include "../../common.hpp"
#include <ql/math/randomnumbers/burley2020sobolrsg.hpp>
#include <ql/math/randomnumbers/sobolrsg.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

namespace {
    json hashes(const SobolRsg& rsg) {
        json result = json::array();
        for (int bit = 0; bit < 32; ++bit) {
            std::uint64_t hash = 14695981039346656037ULL;  // FNV-1a over 32-bit words
            for (std::uint32_t v : rsg.skipTo((1U << bit) - 1U))
                hash = (hash ^ v) * 1099511628211ULL;
            std::ostringstream text;
            text << std::hex << hash;
            result.push_back(text.str());
        }
        return result;
    }

    template <class Rsg>
    Real integral(Rsg rsg, Size dimension) {
        const Size n = 30031;
        Real sum = 0.0;
        for (Size i = 0; i < n; ++i) {
            const auto& x = rsg.nextSequence().value;
            Real p = 1.0;
            for (Size k = 0; k < dimension; ++k)
                p *= 1.0 + 0.01 * (x[k] - 0.5);
            sum += p / static_cast<double>(n);
        }
        return sum;
    }
}

int main() {
    jqml_harness::ReferenceWriter out("math/randomnumbers/sobol_direction_integers", QL_VERSION,
                                      "math/randomnumbers/sobol_direction_integers_probe.cpp");
    const std::vector<std::tuple<std::string, SobolRsg::DirectionIntegers, Size>> tables = {
        {"Unit", SobolRsg::Unit, 100},
        {"Jaeckel", SobolRsg::Jaeckel, 100},
        {"SobolLevitan", SobolRsg::SobolLevitan, 100},
        {"SobolLevitanLemieux", SobolRsg::SobolLevitanLemieux, 400},
        {"JoeKuoD5", SobolRsg::JoeKuoD5, 2100},
        {"JoeKuoD6", SobolRsg::JoeKuoD6, 21200},
        {"JoeKuoD7", SobolRsg::JoeKuoD7, 2000},
        {"Kuo", SobolRsg::Kuo, 5000},
        {"Kuo2", SobolRsg::Kuo2, 4000},
        {"Kuo3", SobolRsg::Kuo3, 4700}};
    for (const auto& [name, integers, dimension] : tables)
        out.addCase(name, {{"dimension", dimension}, {"seed", 123456}},
                    hashes(SobolRsg(dimension, 123456, integers, false)));
    for (Size dimension : {1000, 2000, 5000})
        out.addCase("integral_" + std::to_string(dimension), {{"dimension", dimension}},
                    {{"gray", integral(SobolRsg(dimension, 42, SobolRsg::Kuo, true), dimension)},
                     {"sequential", integral(SobolRsg(dimension, 42, SobolRsg::Kuo, false), dimension)},
                     {"burley", integral(Burley2020SobolRsg(dimension, 42, SobolRsg::Kuo, 43), dimension)}});
    out.write();
    return 0;
}
