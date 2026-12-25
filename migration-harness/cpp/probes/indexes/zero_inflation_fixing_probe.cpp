// migration-harness/cpp/probes/indexes/zero_inflation_fixing_probe.cpp
// Fixings of a zero inflation index, stored and forecast, and the errors when a stored one or the curve is missing.

#include <ql/version.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/math/interpolations/linearinterpolation.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/inflation/interpolatedzeroinflationcurve.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("indexes/zero_inflation_fixing", QL_VERSION, "zero_inflation_fixing_probe");

    const Date today(13, August, 2007);
    Settings::instance().evaluationDate() = today;

    const auto curve = [&](const Date& base) {
        return Handle<ZeroInflationTermStructure>(ext::make_shared<InterpolatedZeroInflationCurve<Linear>>(
            today, std::vector<Date>{base, Date(1, July, 2010), Date(1, July, 2017)},
            std::vector<Rate>{0.031, 0.027, 0.034}, Monthly, Thirty360(Thirty360::BondBasis)));
    };
    const std::vector<std::pair<std::string, Handle<ZeroInflationTermStructure>>> curves = {
        {"base_july", curve(Date(1, July, 2007))},
        {"base_august", curve(Date(1, August, 2007))},
        {"no_curve", Handle<ZeroInflationTermStructure>()}};
    const std::vector<Date> dates = {Date(15, December, 2006), Date(1, June, 2007),  Date(30, June, 2007),
                                     Date(1, July, 2007),      Date(31, July, 2007), Date(1, August, 2007),
                                     Date(20, August, 2007),   Date(31, December, 2012)};

    const auto look = [&] {
        json all;
        for (const auto& [name, handle] : curves) {
            const UKRPI index(handle);
            json fixings = json::array();
            for (const Date& d : dates) {
                json j{{"date", d.serialNumber()}, {"needs_forecast", index.needsForecast(d)}};
                try {
                    j["fixing"] = index.fixing(d);
                } catch (const std::exception& e) {
                    j["fixing"] = std::string(e.what());
                }
                fixings.push_back(j);
            }
            all[name] = fixings;
        }
        return all;
    };

    UKRPI index;
    try {
        out.addCase("last_date_without_fixings", json::object(), index.lastFixingDate().serialNumber());
    } catch (const std::exception& e) {
        out.addCase("last_date_without_fixings", json::object(), std::string(e.what()));
    }
    index.addFixing(Date(1, January, 2007), 201.6);
    index.addFixing(Date(1, June, 2007), 207.3);
    out.addCase("until_june", json::object(), look());
    index.addFixing(Date(31, July, 2007), 206.1);
    out.addCase("until_july", json::object(), look());
    out.addCase("last_date", json::object(), index.lastFixingDate().serialNumber());

    out.write();
    return 0;
}
