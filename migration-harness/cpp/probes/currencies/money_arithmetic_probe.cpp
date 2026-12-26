// migration-harness/cpp/probes/currencies/money_arithmetic_probe.cpp
// The arithmetic of test-suite/money.cpp, as C++ calculates it.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/currencies/exchangeratemanager.hpp>
#include <ql/exchangerate.hpp>
#include <ql/money.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json result(const Money& a, const Money& b, const Money& c, const Money& sum) {
        return json{{"code", sum.currency().code()}, {"value", sum.value()}, {"ratio", b / c}, {"product", (a * (b / c)).value()}};
    }
}

int main() {
    ReferenceWriter out("currencies/money_arithmetic", QL_VERSION, "money_arithmetic_probe");
    const Currency EUR = EURCurrency(), GBP = GBPCurrency(), USD = USDCurrency();

    Money::Settings::instance().conversionType() = Money::NoConversion;
    {
        const Money m1 = 50000.0 * EUR, m2 = 100000.0 * EUR, m3 = 500000.0 * EUR;
        out.addCase("NoConversion", json::object(), result(m1, m2, m3, m1*3.0 + 2.5*m2 - m3/5.0 + m1 * (m2 / m3)));
    }

    ExchangeRateManager::instance().add(ExchangeRate(EUR, USD, 1.2042));
    ExchangeRateManager::instance().add(ExchangeRate(EUR, GBP, 0.6612));
    const Money gbp = 50000.0 * GBP, eur = 100000.0 * EUR, usd = 500000.0 * USD;
    Money::Settings::instance().conversionType() = Money::BaseCurrencyConversion;
    Money::Settings::instance().baseCurrency() = EUR;
    out.addCase("BaseCurrencyConversion", json::object(),
                result(gbp, eur, usd, gbp*3.0 + 2.5*eur - usd/5.0 + gbp * (eur/usd)));
    Money::Settings::instance().conversionType() = Money::AutomatedConversion;
    out.addCase("AutomatedConversion", json::object(),
                result(gbp, eur, usd, (gbp*3.0 + 2.5*eur) - usd/5.0 + gbp * (eur/usd)));
    out.write();
}
