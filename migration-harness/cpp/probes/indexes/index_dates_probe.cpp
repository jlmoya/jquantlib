// migration-harness/cpp/probes/indexes/index_dates_probe.cpp
// The fixing, value and maturity dates of indexes, also of days that are no fixing dates, with the refusals.

#include <ql/version.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/custom.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/eurlibor.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/gbplibor.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <functional>
#include <map>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("indexes/index_dates", QL_VERSION, "index_dates_probe");
    const std::map<std::string, ext::shared_ptr<InterestRateIndex>> indexes{
        {"BMA", ext::make_shared<BMAIndex>()},
        {"Custom", ext::make_shared<CustomIborIndex>("custom", 3 * Months, 2, EURCurrency(), TARGET(),
                                                     UnitedStates(UnitedStates::GovernmentBond), UnitedKingdom(),
                                                     ModifiedFollowing, true, Actual360())},
        {"Estr", ext::make_shared<Estr>()},
        {"EURLibor3M", ext::make_shared<EURLibor3M>()},
        {"Euribor6M", ext::make_shared<Euribor6M>()},
        {"EuriborSwap5Y", ext::make_shared<EuriborSwapIsdaFixA>(5 * Years)},
        {"GBPLibor1M", ext::make_shared<GBPLibor>(1 * Months)},
        {"USDLibor6M", ext::make_shared<USDLibor>(6 * Months)}};
    const auto date = [](const std::function<Date()>& f) -> json {
        try {
            return f().serialNumber();
        } catch (const std::exception& e) {
            return e.what();
        }
    };
    // around Easter, the May holidays, the 4th of July and the end of the year
    for (const Date& start : {Date(1, April, 2015), Date(1, May, 2015), Date(1, July, 2015), Date(28, August, 2015),
                              Date(23, December, 2015)})
        for (Date d = start; d < start + 10; ++d) {
            json expected;
            for (const auto& [name, index] : indexes)
                expected[name] = {date([&, &index = index] { return index->fixingDate(d); }),
                                  date([&, &index = index] { return index->valueDate(d); }),
                                  date([&, &index = index] { return index->maturityDate(d); }),
                                  index->isValidFixingDate(d)};
            out.addCase(std::to_string(d.serialNumber()), json::object(), expected);
        }
    out.write();
    return 0;
}
