// migration-harness/cpp/probes/quotes/simple_quote_probe.cpp
// A SimpleQuote with and without a value: what it says of itself, what setValue returns and how often it tells its
// observers of a change.

#include <ql/version.hpp>
#include <ql/quotes/simplequote.hpp>
#include <limits>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class Count : public Observer {
      public:
        void update() override { ++updates; }
        int updates = 0;
    };

    json state(const SimpleQuote& quote, const Count& count) {
        json j{{"valid", quote.isValid()}, {"updates", count.updates}};
        try {
            j["value"] = quote.value();
        } catch (const std::exception& e) {
            j["value"] = std::string(e.what());
        }
        return j;
    }
}

int main() {
    ReferenceWriter out("quotes/simple_quote", QL_VERSION, "simple_quote_probe");

    const auto quote = ext::make_shared<SimpleQuote>();
    Count count;
    count.registerWith(quote);
    out.addCase("empty", json::object(), state(*quote, count));

    quote->setValue(1.5);
    json steps = json::array();
    steps.push_back(state(*quote, count));
    for (const Real value : {2.25, 2.25, -0.5}) {
        const Real change = quote->setValue(value);
        json j = state(*quote, count);
        j["set"] = value;
        j["change"] = change;
        steps.push_back(j);
    }
    out.addCase("set", json::object(), steps);

    quote->reset();
    out.addCase("reset", json::object(), state(*quote, count));
    quote->setValue();
    out.addCase("reset_again", json::object(), state(*quote, count));
    out.addCase("not_a_number", json::object(), SimpleQuote(std::numeric_limits<Real>::quiet_NaN()).isValid());

    out.write();
    return 0;
}
