#include <ql/version.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/indexes/iborindex.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

class CustomIndex : public OvernightIndex {
  public:
    CustomIndex() : OvernightIndex("CustomHistory", 0, EURCurrency(), TARGET(), Actual360()) {}
    Rate pastFixing(const Date&) const override { return 0.09; }
};

int main() {
    ReferenceWriter out("cashflows/overnight_history", QL_VERSION, "overnight_history_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    auto index = ext::make_shared<CustomIndex>();
    index->addFixing(today - 1, 0.02);
    index->addFixing(today, 0.04);
    for (auto method : {RateAveraging::Compound, RateAveraging::Simple}) {
        const std::string label = method == RateAveraging::Compound ? "Compound" : "Simple";
        for (int offset : {-2, -1, 0}) {
            const Date start = today + offset;
            const OvernightIndexedCoupon coupon(start + 1, 1.0, start, start + 1, index, 1.0,
                                                0.0, {}, {}, Actual360(), false, method);
            const json input = {{"method", label}, {"offset", offset}};
            const auto name = label + std::to_string(offset);
            try {
                out.addCase(name, input, coupon.rate());
            } catch (const std::exception& e) {
                out.addCase(name, input, e.what());
            }
        }
    }
    out.write();
}
