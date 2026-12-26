#include <ql/version.hpp>
#include <ql/pricingengines/basket/mcamericanbasketengine.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("pricingengines/lsm_steps", QL_VERSION, "lsm_steps_probe");
    for (bool annual : {false, true}) {
        const std::string name = annual ? "per year" : "steps";
        const Size missing = Null<Size>();
        try {
            MCAmericanBasketEngine<PseudoRandom> engine({}, annual ? missing : 0, annual ? 0 : missing,
                                                       false, true, 4096, Null<Real>(), missing, 42, 1024);
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }
    out.write();
}
