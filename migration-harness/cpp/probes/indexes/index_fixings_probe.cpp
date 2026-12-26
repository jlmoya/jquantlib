// migration-harness/cpp/probes/indexes/index_fixings_probe.cpp
// Fixings stored for an index: what is refused, which names share a history, and who is told.

#include <ql/version.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/indexmanager.hpp>
#include <ql/settings.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <functional>
#include "../common.hpp"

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

    struct Composite : Euribor6M {
        bool allowsNativeFixings() override { return false; }
    };

    struct Count : Observer {
        int n = 0;
        void update() override { ++n; }
        int taken() {
            const int k = n;
            n = 0;
            return k;
        }
    };

}

int main() {
    ReferenceWriter out("indexes/index_fixings", QL_VERSION, "index_fixings_probe");
    Settings::instance().evaluationDate() = Date(16, September, 2015);
    const Date monday(14, September, 2015), tuesday(15, September, 2015), saturday(12, September, 2015);

    Euribor6M index;
    const auto stored = [&](const Date& d) { return json(index.pastFixing(d)); };
    json refused;
    index.addFixing(monday, 0.0123456789);
    refused["other value"] = error([&] { index.addFixing(monday, 0.02); });
    refused["same value"] = error([&] { index.addFixing(monday, 0.0123456789); });
    refused["holiday"] = error([&] { index.addFixing(saturday, 0.03); });
    const std::vector<Date> days = {monday, saturday, tuesday};
    const std::vector<Real> rates = {0.05, 0.06, 0.07};
    refused["several"] = error([&] { index.addFixings(days.begin(), days.end(), rates.begin()); });
    refused["the other day"] = stored(tuesday);
    refused["kept"] = stored(monday);
    index.addFixing(monday, 0.02, true);
    refused["overwritten"] = stored(monday);
    refused["past fixing"] = error([&] { index.pastFixing(saturday); });

    Composite composite;
    refused["no fixings of its own"] = error([&] { composite.addFixing(monday, 0.01); });
    refused["nothing to clear"] = error([&] { composite.clearFixings(); });
    out.addCase("refused", json::object(), refused);

    // names are compared without looking at the case, but each spelling has its own observers
    const auto named = [&](const std::string& family) {
        return ext::make_shared<IborIndex>(family, 3 * Months, 2, EURCurrency(), TARGET(), Following, false, Actual360());
    };
    const auto upper = named("OWN"), lower = named("own"), again = named("OWN");
    Count sameName, otherCase;
    sameName.registerWith(again);
    otherCase.registerWith(lower);
    json told;
    upper->addFixing(monday, 0.01);
    told["added"] = {sameName.taken(), otherCase.taken()};
    told["seen by both"] = {again->pastFixing(monday), lower->pastFixing(monday)};
    upper->addFixing(monday, 0.01);
    told["added again"] = {sameName.taken(), otherCase.taken()};
    upper->clearFixings();
    told["cleared"] = {sameName.taken(), otherCase.taken()};
    told["has one"] = {again->hasHistoricalFixing(monday), lower->hasHistoricalFixing(monday)};
    IndexManager::instance().clearHistories();
    told["nothing stored"] = {sameName.taken(), otherCase.taken()};
    upper->addFixing(monday, 0.01);
    index.addFixing(monday, 0.01);
    told["histories"] = IndexManager::instance().histories();
    sameName.taken();
    otherCase.taken();
    IndexManager::instance().clearHistories();
    told["all cleared"] = {sameName.taken(), otherCase.taken()};
    told["none left"] = IndexManager::instance().histories();
    out.addCase("told", json::object(), told);

    out.write();
    return 0;
}
