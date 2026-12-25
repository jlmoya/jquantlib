// migration-harness/cpp/probes/cashflows/missing_amounts_probe.cpp
// Dividends and call prices without an amount.

#include <ql/version.hpp>
#include <ql/cashflows/dividend.hpp>
#include <ql/instruments/bond.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("cashflows/missing_amounts", QL_VERSION, "missing_amounts_probe");
    const auto error = [](const std::function<void()>& f) -> std::string {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    };
    const Date date(16, September, 2015);
    out.addCase("dividend", json::object(),
                {{"no nominal", error([&] { FractionalDividend(0.02, date).amount(); })},
                 {"of an underlying", FractionalDividend(0.02, date).amount(150.0)},
                 {"nominal", FractionalDividend(0.02, 100.0, date).amount()}});
    out.addCase("price", json::object(),
                {{"none", error([&] { Bond::Price().amount(); })},
                 {"clean", Bond::Price().type() == Bond::Price::Clean},
                 {"valid", Bond::Price().isValid()},
                 {"given", Bond::Price(101.0, Bond::Price::Dirty).amount()}});
    out.write();
    return 0;
}
