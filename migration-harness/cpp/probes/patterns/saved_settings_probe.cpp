// migration-harness/cpp/probes/patterns/saved_settings_probe.cpp
// The evaluation date that a SavedSettings (ql/settings.cpp) leaves behind, and how often its observers hear of it.
// Dates that depend on the day of the run are written as "unset" and "today". Anchoring tells whether a date was set.

#include <ql/version.hpp>
#include <ql/patterns/observable.hpp>
#include <ql/settings.hpp>
#include <map>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    class Counter : public Observer {
      public:
        void update() override { ++count; }
        int count = 0;
    };

    void set(const std::string& what) {
        const std::map<std::string, Date> dates = {{"unset", Date()},
                                                   {"today", Date::todaysDate()},
                                                   {"2030-12-02", Date(2, December, 2030)},
                                                   {"2031-06-03", Date(3, June, 2031)}};
        if (what == "anchor")
            Settings::instance().anchorEvaluationDate();
        else if (what == "reset")
            Settings::instance().resetEvaluationDate();
        else if (what != "nothing")
            Settings::instance().evaluationDate() = dates.at(what);
    }

    std::string state() {
        const Date d = Settings::instance().evaluationDate().value();
        if (d == Date())
            return "unset";
        if (d == Date::todaysDate())
            return "today";
        return d == Date(2, December, 2030) ? "2030-12-02" : "2031-06-03";
    }

}

int main() {
    ReferenceWriter out("patterns/saved_settings", QL_VERSION, "saved_settings_probe");
    for (const std::string before : {"unset", "today", "2030-12-02"}) {
        for (const std::string inside : {"nothing", "unset", "today", "2031-06-03", "anchor", "reset"}) {
            Settings::instance().evaluationDate() = Date();
            set(before);
            Counter counter;
            counter.registerWith(Settings::instance().evaluationDate());
            int changes = 0;
            {
                SavedSettings saved;
                set(inside);
                changes = counter.count;
            }
            const int restored = counter.count - changes;
            const std::string after = state();
            Settings::instance().anchorEvaluationDate();
            out.addCase(before + ", " + inside, {{"before", before}, {"inside", inside}},
                        {{"after", after},
                         {"notified inside", changes},
                         {"notified by restore", restored},
                         {"notified by anchor", counter.count - changes - restored}});
        }
    }
    out.write();
    return 0;
}
