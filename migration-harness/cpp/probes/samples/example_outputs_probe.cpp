// migration-harness/cpp/probes/samples/example_outputs_probe.cpp
// What the examples of QuantLib print, line by line. The sources are those of the submodule, unchanged; each one gets a
// namespace of its own. The headers which they include are read before, so that nothing of them falls into the namespace.

#include <ql/quantlib.hpp>
#include <ql/version.hpp>
#include <algorithm>
#include <iomanip>
#include <iostream>
#include <map>
#include <sstream>
#include <vector>
#include "../common.hpp"

#define main example
namespace replication {
#include <Examples/Replication/Replication.cpp>
}
namespace bermudan_swaption {
#include <Examples/BermudanSwaption/BermudanSwaption.cpp>
}
namespace equity_option {
#include <Examples/EquityOption/EquityOption.cpp>
}
namespace bonds {
#include <Examples/Bonds/Bonds.cpp>
}
namespace fra {
#include <Examples/FRA/FRA.cpp>
}
namespace repo {
#include <Examples/Repo/Repo.cpp>
}
// This one starts from the date of today. Here that is always 16 September 2015.
namespace convertible_bonds {
struct Date : QuantLib::Date {
    using QuantLib::Date::Date;
    Date(const QuantLib::Date& d) : QuantLib::Date(d) {}
    static Date todaysDate() { return Date(16, QuantLib::September, 2015); }
};
#include <Examples/ConvertibleBonds/ConvertibleBonds.cpp>
}
namespace asian_option {
#include <Examples/AsianOption/AsianOption.cpp>
}
namespace callable_bonds {
#include <Examples/CallableBonds/CallableBonds.cpp>
}
namespace cvairs {
#include <Examples/CVAIRS/CVAIRS.cpp>
}
namespace basket_losses {
#include <Examples/BasketLosses/BasketLosses.cpp>
}
namespace latent_model {
#include <Examples/LatentModel/LatentModel.cpp>
}
namespace multidim_integral {
#include <Examples/MultidimIntegral/MultidimIntegral.cpp>
}
// The tree of 300 steps takes nearly all of the time of this example. Here no engine gets more than 50.
namespace bermudan_swaption_50_steps {
class TreeSwaptionEngine : public QuantLib::TreeSwaptionEngine {
  public:
    template <class Model>
    TreeSwaptionEngine(const Model& model, int steps) : QuantLib::TreeSwaptionEngine(model, std::min(steps, 50)) {}
    template <class Model>
    TreeSwaptionEngine(const Model& model, const QuantLib::TimeGrid& grid) : QuantLib::TreeSwaptionEngine(model, grid) {}
};
#include <Examples/BermudanSwaption/BermudanSwaption.cpp>
}
#undef main

using namespace jqml_harness;

namespace {

    /** Runs an example as if it were the only one of the process and stores its output. */
    void record(ReferenceWriter& out, const std::string& name, int (*example)(int, char**)) {
        const QuantLib::SavedSettings settings;
        QuantLib::IndexManager::instance().clearHistories();
        std::ostringstream text;
        const std::ios standard(nullptr);
        std::cout.copyfmt(standard);
        std::streambuf* const console = std::cout.rdbuf(text.rdbuf());
        const int status = example(0, nullptr);
        std::cout.rdbuf(console);
        std::cout.copyfmt(standard);
        if (status != 0)
            throw std::runtime_error(name + " failed");

        std::vector<std::string> lines;
        std::istringstream in(text.str());
        for (std::string line; std::getline(in, line);)
            lines.push_back(line);
        out.addCase(name, {}, lines);
    }
}

int main() {
    ReferenceWriter out("samples/example_outputs", QL_VERSION, "example_outputs_probe");
    record(out, "Replication", replication::example);
    record(out, "BermudanSwaption", bermudan_swaption::example);
    record(out, "BermudanSwaption, 50 steps", bermudan_swaption_50_steps::example);
    record(out, "EquityOption", equity_option::example);
    record(out, "Bonds", bonds::example);
    record(out, "FRA", fra::example);
    record(out, "Repo", repo::example);
    record(out, "ConvertibleBonds", convertible_bonds::example);
    record(out, "AsianOption", asian_option::example);
    record(out, "CallableBonds", callable_bonds::example);
    record(out, "CVAIRS", cvairs::example);
    record(out, "BasketLosses", basket_losses::example);
    record(out, "LatentModel", latent_model::example);
    record(out, "MultidimIntegral", [](int, char**) { return multidim_integral::example(); });
    out.write();
    return 0;
}
