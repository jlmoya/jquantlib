#include <ql/version.hpp>
#include <ql/math/statistics/convergencestatistics.hpp>
#include <ql/math/statistics/incrementalstatistics.hpp>
#include <ql/math/statistics/statistics.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

struct Steps {
    Size first = 2;
    Size initialSamples() const { return first; }
    Size nextSamples(Size current) const { return current + first; }
};

template <class T>
void sample(ReferenceWriter& out, const std::string& name) {
    T source;
    source.add(10., 3.);
    Steps rule;
    ConvergenceStatistics<T, Steps> stats(source, rule);
    json expected = {{"initial", stats.samples()}, {"source", source.samples()}};
    rule.first = 3;
    stats.add(2.);
    stats.add(8., 2.);
    stats.add(4.);
    stats.add(6.);
    expected["table"] = stats.convergenceTable();
    source.add(6.);
    expected["mean"] = stats.mean();
    stats.reset();
    stats.add(1.);
    stats.add(3.);
    expected["reset"] = stats.convergenceTable();
    expected["sourceMean"] = source.mean();
    expected["sourceCount"] = source.samples();
    out.addCase(name, json::object(), expected);
}

int main() {
    ReferenceWriter out("math/statistics/convergence_copy", QL_VERSION, "convergence_copy_probe");
    sample<Statistics>(out, "Statistics");
    sample<IncrementalStatistics>(out, "IncrementalStatistics");
    out.write();
}
