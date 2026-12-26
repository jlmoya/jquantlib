// migration-harness/cpp/probes/time/calendars_full_probe.cpp
//
// Every market of every calendar, 1901-2099: the whole observable surface of
// each Calendar::Impl (name, weekend mask, and all holidays that do not fall on
// a weekend).
//
// WHY THIS EXISTS. calendars_all_probe covers 2020-2030 and mostly the default
// markets, and the Java tests read only some of its cases. Eighteen Java
// calendar classes had wrong holidays while that reference already held the
// right answers. FullRangeCalendarReferenceTest reads every case in this file
// and fails if a case has no Java counterpart, so nothing here can go unread.
//
// Shape of one case:
//   expected.name         Calendar::name()
//   expected.weekend      7 booleans, Sunday first
//   expected.holidays     { "<year>": "MM-DD MM-DD ..." }, weekends left out
//   expected.unsupported  years for which C++ throws (tables that start late)
//
// Case names are "<Class>.<Market>", or "<Class>" for single-market calendars.

#include <ql/time/calendars/all.hpp>
#include <ql/version.hpp>

#include "common.hpp"

#include <cstdio>

using namespace QuantLib;
using namespace jqml_harness;

namespace {

constexpr Year kFrom = 1901;
constexpr Year kTo = 2099;

void add(ReferenceWriter& out, const char* key, const Calendar& cal) {
    json weekend = json::array();
    for (int w = Sunday; w <= Saturday; ++w)
        weekend.push_back(cal.isWeekend(static_cast<Weekday>(w)));

    json holidays = json::object();
    json unsupported = json::array();
    for (Year y = kFrom; y <= kTo; ++y) {
        try {
            std::string line;
            for (const auto& d : cal.holidayList(Date(1, January, y), Date(31, December, y), false)) {
                char buf[8];
                std::snprintf(buf, sizeof(buf), "%02d-%02d", static_cast<int>(d.month()),
                              static_cast<int>(d.dayOfMonth()));
                if (!line.empty())
                    line += ' ';
                line += buf;
            }
            holidays[std::to_string(y)] = line;
        } catch (const std::exception&) {
            unsupported.push_back(y);
        }
    }
    out.addCase(key, json{{"fromYear", kFrom}, {"toYear", kTo}},
                json{{"name", cal.name()},
                     {"weekend", weekend},
                     {"holidays", holidays},
                     {"unsupported", unsupported}});
}

} // namespace

int main() {
    ReferenceWriter out("time/calendars/full", QL_VERSION, "calendars_full_probe");

    add(out, "Argentina.Merval", Argentina(Argentina::Merval));
    add(out, "Australia.Settlement", Australia(Australia::Settlement));
    add(out, "Australia.ASX", Australia(Australia::ASX));
    add(out, "Austria.Settlement", Austria(Austria::Settlement));
    add(out, "Austria.Exchange", Austria(Austria::Exchange));
    add(out, "Botswana", Botswana());
    add(out, "Brazil.Settlement", Brazil(Brazil::Settlement));
    add(out, "Brazil.Exchange", Brazil(Brazil::Exchange));
    add(out, "Canada.Settlement", Canada(Canada::Settlement));
    add(out, "Canada.TSX", Canada(Canada::TSX));
    add(out, "Chile.SSE", Chile(Chile::SSE));
    add(out, "China.SSE", China(China::SSE));
    add(out, "China.IB", China(China::IB));
    add(out, "Croatia.ZSE", Croatia(Croatia::ZSE));
    add(out, "CzechRepublic.PSE", CzechRepublic(CzechRepublic::PSE));
    add(out, "Denmark", Denmark());
    add(out, "Finland", Finland());
    add(out, "France.Settlement", France(France::Settlement));
    add(out, "France.Exchange", France(France::Exchange));
    add(out, "Germany.Settlement", Germany(Germany::Settlement));
    add(out, "Germany.FrankfurtStockExchange", Germany(Germany::FrankfurtStockExchange));
    add(out, "Germany.Xetra", Germany(Germany::Xetra));
    add(out, "Germany.Eurex", Germany(Germany::Eurex));
    add(out, "Germany.Euwax", Germany(Germany::Euwax));
    add(out, "HongKong.HKEx", HongKong(HongKong::HKEx));
    add(out, "Hungary", Hungary());
    add(out, "Iceland.ICEX", Iceland(Iceland::ICEX));
    add(out, "India.NSE", India(India::NSE));
    add(out, "Indonesia.BEJ", Indonesia(Indonesia::BEJ));
    add(out, "Indonesia.JSX", Indonesia(Indonesia::JSX));
    add(out, "Indonesia.IDX", Indonesia(Indonesia::IDX));
    add(out, "Israel.TASE", Israel(Israel::TASE));
    add(out, "Israel.SHIR", Israel(Israel::SHIR));
    add(out, "Israel.Telbor", Israel(Israel::Telbor));
    add(out, "Italy.Settlement", Italy(Italy::Settlement));
    add(out, "Italy.Exchange", Italy(Italy::Exchange));
    add(out, "Japan", Japan());
    add(out, "Malaysia.KLSE", Malaysia(Malaysia::KLSE));
    add(out, "Malta.MSE", Malta(Malta::MSE));
    add(out, "Mexico.BMV", Mexico(Mexico::BMV));
    add(out, "Montenegro.MNSE", Montenegro(Montenegro::MNSE));
    add(out, "NewZealand.Wellington", NewZealand(NewZealand::Wellington));
    add(out, "NewZealand.Auckland", NewZealand(NewZealand::Auckland));
    add(out, "NorthMacedonia.MSE", NorthMacedonia(NorthMacedonia::MSE));
    add(out, "Norway", Norway());
    add(out, "NullCalendar", NullCalendar());
    add(out, "Philippines.PSE", Philippines(Philippines::PSE));
    add(out, "Poland.Settlement", Poland(Poland::Settlement));
    add(out, "Poland.WSE", Poland(Poland::WSE));
    add(out, "Romania.Public", Romania(Romania::Public));
    add(out, "Romania.BVB", Romania(Romania::BVB));
    add(out, "Russia.Settlement", Russia(Russia::Settlement));
    add(out, "Russia.MOEX", Russia(Russia::MOEX));
    add(out, "SaudiArabia.Tadawul", SaudiArabia(SaudiArabia::Tadawul));
    add(out, "Serbia.BSE", Serbia(Serbia::BSE));
    add(out, "Singapore.SGX", Singapore(Singapore::SGX));
    add(out, "Slovakia.BSSE", Slovakia(Slovakia::BSSE));
    add(out, "Slovenia.LSE", Slovenia(Slovenia::LSE));
    add(out, "SouthAfrica", SouthAfrica());
    add(out, "SouthKorea.Settlement", SouthKorea(SouthKorea::Settlement));
    add(out, "SouthKorea.KRX", SouthKorea(SouthKorea::KRX));
    add(out, "Sweden", Sweden());
    add(out, "Switzerland", Switzerland());
    add(out, "Taiwan.TSEC", Taiwan(Taiwan::TSEC));
    add(out, "TARGET", TARGET());
    add(out, "Thailand", Thailand());
    add(out, "Turkey", Turkey());
    add(out, "Ukraine.USE", Ukraine(Ukraine::USE));
    add(out, "UnitedKingdom.Settlement", UnitedKingdom(UnitedKingdom::Settlement));
    add(out, "UnitedKingdom.Exchange", UnitedKingdom(UnitedKingdom::Exchange));
    add(out, "UnitedKingdom.Metals", UnitedKingdom(UnitedKingdom::Metals));
    add(out, "UnitedStates.Settlement", UnitedStates(UnitedStates::Settlement));
    add(out, "UnitedStates.NYSE", UnitedStates(UnitedStates::NYSE));
    add(out, "UnitedStates.GovernmentBond", UnitedStates(UnitedStates::GovernmentBond));
    add(out, "UnitedStates.NERC", UnitedStates(UnitedStates::NERC));
    add(out, "UnitedStates.LiborImpact", UnitedStates(UnitedStates::LiborImpact));
    add(out, "UnitedStates.FederalReserve", UnitedStates(UnitedStates::FederalReserve));
    add(out, "UnitedStates.SOFR", UnitedStates(UnitedStates::SOFR));
    add(out, "Uzbekistan.UZSE", Uzbekistan(Uzbekistan::UZSE));
    add(out, "WeekendsOnly", WeekendsOnly());

    out.write();
    return 0;
}
