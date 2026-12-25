// migration-harness/cpp/probes/termstructures/yield/rate_helper_dates_probe.cpp
// The dates of the rate helpers for each evaluation date from December 2026 to April 2027, holidays included. They are
// serial numbers, one evaluation date per string. Then the pillars that the helpers refuse.

#include <ql/version.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/sofr.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/defaultprobabilityhelpers.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/multipleresetsswaphelper.hpp>
#include <ql/termstructures/yield/oisratehelper.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include <map>
#include <sstream>
#include <string>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }
}

int main() {
    ReferenceWriter out("termstructures/yield/rate_helper_dates", QL_VERSION, "rate_helper_dates_probe");

    const Handle<Quote> quote(ext::make_shared<SimpleQuote>(0.02));
    const Handle<YieldTermStructure> curve(
        ext::make_shared<FlatForward>(Date(1, December, 2026), 0.02, Actual365Fixed()));
    auto e6 = ext::make_shared<Euribor6M>(curve);
    auto l3 = ext::make_shared<USDLibor>(3 * Months, curve);
    auto e3 = ext::make_shared<Euribor3M>(curve);
    const Calendar target = TARGET(), settlement = UnitedStates(UnitedStates::Settlement);

    std::map<std::string, std::function<ext::shared_ptr<RateHelper>()>> helpers = {
        {"deposit, euribor", [&] { return ext::make_shared<DepositRateHelper>(quote, e6); }},
        {"deposit, libor", [&] { return ext::make_shared<DepositRateHelper>(quote, l3); }},
        {"fra, euribor", [&] { return ext::make_shared<FraRateHelper>(quote, 3 * Months, e6); }},
        {"fra, libor, two dates",
         [&] {
             return ext::make_shared<FraRateHelper>(quote, 1 * Months, l3, Pillar::MaturityDate, Date(), false);
         }},
        {"fra, imm", [&] { return ext::make_shared<FraRateHelper>(quote, 1, 2, e3); }},
        {"ois, estr", [&] {
             return ext::make_shared<OISRateHelper>(2, 1 * Years, quote, ext::make_shared<Estr>(curve));
         }},
        {"ois, sofr, payment lag", [&] {
             return ext::make_shared<OISRateHelper>(2, 1 * Years, quote, ext::make_shared<Sofr>(curve),
                                                    Handle<YieldTermStructure>(), false, 2);
         }},
        {"multiple resets", [&] {
             return ext::make_shared<MultipleResetsSwapRateHelper>(2, 2 * Years, quote, e3, 2);
         }},
        {"bma", [&] {
             return ext::make_shared<BMASwapRateHelper>(quote, 2 * Years, 1, settlement, 3 * Months, Following,
                                                        Actual365Fixed(), ext::make_shared<BMAIndex>(curve), l3);
         }},
        {"fx swap", [&] {
             return ext::make_shared<FxSwapRateHelper>(quote, quote, 1 * Months, 2, target, ModifiedFollowing, true,
                                                       true, curve);
         }},
        {"fx swap, trading calendar", [&] {
             return ext::make_shared<FxSwapRateHelper>(quote, quote, 1 * Months, 2, target, ModifiedFollowing, true,
                                                       true, curve, settlement);
         }}};

    const Date first(1, December, 2026), last(30, April, 2027);
    for (const auto& [name, helper] : helpers) {
        json rows = json::array();
        for (Date d = first; d <= last; ++d) {
            Settings::instance().evaluationDate() = d;
            std::ostringstream row;
            const std::string refused = error([&, &helper = helper] {
                auto h = helper();
                row << d.serialNumber() << ' ' << h->earliestDate().serialNumber() << ' '
                    << h->maturityDate().serialNumber() << ' ' << h->latestRelevantDate().serialNumber() << ' '
                    << h->pillarDate().serialNumber() << ' ' << h->latestDate().serialNumber();
            });
            rows.push_back(refused == "no error" ? row.str() : refused);
        }
        out.addCase(name, {{"columns", "evaluationDate earliestDate maturityDate latestRelevantDate pillarDate latestDate"}},
                    rows);
    }

    for (auto rule : {DateGeneration::CDS2015, DateGeneration::CDS, DateGeneration::TwentiethIMM,
                      DateGeneration::Backward}) {
        json rows = json::array();
        for (Date d = first; d <= last; ++d) {
            Settings::instance().evaluationDate() = d;
            SpreadCdsHelper h(quote, 1 * Years, 1, target, Quarterly, Following, rule, Actual360(), 0.4, curve);
            std::ostringstream row;
            row << d.serialNumber() << ' ' << h.earliestDate().serialNumber() << ' '
                << h.latestDate().serialNumber();
            rows.push_back(row.str());
        }
        std::ostringstream name;
        name << "cds, rule " << int(rule);
        out.addCase(name.str(), {{"columns", "evaluationDate earliestDate latestDate"}}, rows);
    }

    Settings::instance().evaluationDate() = Date(16, September, 2015);
    const Date early(17, September, 2015), late(21, September, 2030);
    json refused;
    for (const auto& [when, date] : std::map<std::string, Date>{{"early", early}, {"late", late}}) {
        refused["fra, " + when] = error([&, date = date] {
            FraRateHelper(quote, 3 * Months, e6, Pillar::CustomDate, date);
        });
        refused["swap, " + when] = error([&, date = date] {
            SwapRateHelper(quote, 5 * Years, target, Annual, Unadjusted, Actual360(), e6, Handle<Quote>(), 0 * Days,
                           Handle<YieldTermStructure>(), Null<Natural>(), Pillar::CustomDate, date);
        });
        refused["ois, " + when] = error([&, date = date] {
            OISRateHelper(2, 5 * Years, quote, ext::make_shared<Estr>(), Handle<YieldTermStructure>(), false, 0,
                          Following, Annual, Calendar(), 0 * Days, Handle<Quote>(), Pillar::CustomDate, date);
        });
    }
    out.addCase("refused", json::object(), refused);
    out.write();
    return 0;
}
