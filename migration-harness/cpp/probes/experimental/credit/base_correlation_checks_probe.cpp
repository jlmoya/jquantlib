// migration-harness/cpp/probes/experimental/credit/base_correlation_checks_probe.cpp
// Input of a base correlation surface: the constructor checks tenors and dimensions but not the losses, for which there
// is checkLosses().

#include "../../common.hpp"
#include <ql/experimental/credit/basecorrelationstructure.hpp>
#include <ql/math/interpolations/bilinearinterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace QuantLib;
using jqml_harness::json;

int main() {
    jqml_harness::ReferenceWriter out("experimental/credit/base_correlation_checks", QL_VERSION,
                                      "base_correlation_checks_probe");
    Settings::instance().evaluationDate() = Date(16, September, 2015);

    const auto add = [&](const std::string& name, const std::vector<Period>& tenors, const std::vector<Real>& losses,
                         Size rows, Size columns) {
        std::vector<std::vector<Handle<Quote> > > quotes(rows);
        for (Size i = 0; i < rows; ++i)
            for (Size j = 0; j < columns; ++j)
                quotes[i].emplace_back(ext::make_shared<SimpleQuote>(0.3 + 0.1 * i + 0.02 * j));
        json r;
        try {
            BaseCorrelationTermStructure<BilinearInterpolation> surface(0, TARGET(), Following, tenors, losses, quotes,
                                                                        Actual365Fixed());
            json correlations = json::array();
            for (Real loss : {0.02, 0.1, 0.5})
                correlations.push_back(surface.correlation(2.0, loss));
            r["correlations"] = correlations;
            try {
                surface.checkLosses();
                r["checkLosses"] = "no error";
            } catch (const std::exception& e) {
                r["checkLosses"] = e.what();
            }
        } catch (const std::exception& e) {
            r["constructor"] = e.what();
        }
        json t = json::array();
        for (const auto& p : tenors)
            t.push_back({p.length(), Integer(p.units())});
        out.addCase(name, {{"tenors", t}, {"losses", losses}, {"rows", rows}, {"columns", columns}}, r);
    };
    const std::vector<Period> tenors{1 * Years, 5 * Years};
    add("losses in order", tenors, {0.03, 0.07}, 2, 2);
    add("first loss zero", tenors, {0.0, 0.07}, 2, 2);
    add("first loss above 1", tenors, {1.25, 1.5}, 2, 2);
    add("second loss above 1", tenors, {0.03, 1.5}, 2, 2);
    add("tenor zero", {0 * Days, 5 * Years}, {0.03, 0.07}, 2, 2);
    add("tenors in the wrong order", {1 * Years, 11 * Months}, {0.03, 0.07}, 2, 2);
    add("equal tenors", {1 * Years, 12 * Months}, {0.03, 0.07}, 2, 2);
    add("third tenor too short", {1 * Years, 2 * Years, 18 * Months}, {0.03, 0.07}, 2, 3);
    add("too many losses", tenors, {0.03, 0.07, 0.1}, 2, 2);
    add("too many columns", tenors, {0.03, 0.07}, 2, 3);
    out.write();
    return 0;
}
