// migration-harness/cpp/probes/models/shortrate/onefactormodels/gaussian1d_bond_option_probe.cpp
// Zero bond options, state grids and zero bonds between two dates of a Gaussian 1d model.

#include <ql/version.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include "../../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("models/shortrate/onefactormodels/gaussian1d_bond_option", QL_VERSION,
                        "gaussian1d_bond_option_probe");
    const Date today(15, May, 2026);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, Actual360()));
    const Handle<YieldTermStructure> other(ext::make_shared<FlatForward>(today, 0.045, Actual365Fixed()));
    const Gsr model(curve, {today + 1 * Years, today + 2 * Years}, {0.01, 0.012, 0.015}, 0.01);

    const Date expiry = today + 3 * Years, value = expiry + 2, maturity = value + 5 * Years;
    const Date midway = today + 18 * Months;
    int k = 0;
    for (const auto type : {Option::Call, Option::Put})
        for (const Real strike : {0.80, 0.86, 0.92})
            for (const bool later : {false, true})
                for (const bool ownCurve : {false, true})
                    for (const int tail : {0, 1, 2}) {
                        const Date reference = later ? midway : Date();
                        const Real y = later ? 0.7 : 0.0;
                        const auto& yts = ownCurve ? other : Handle<YieldTermStructure>();
                        const Real option = model.zerobondOption(type, expiry, value, maturity, strike, reference, y,
                                                                 yts, 5.0, 24, tail > 0, tail > 1);
                        out.addCase("option " + std::to_string(k++),
                                    json{{"call", type == Option::Call}, {"strike", strike}, {"later", later},
                                         {"own_curve", ownCurve}, {"tail", tail}},
                                    json{{"option", option},
                                         {"bond", model.zerobond(maturity, reference, y, yts)},
                                         {"numeraire", model.numeraire(later ? midway : today, y, yts)}});
                    }
    out.addCase("defaults", json::object(),
                json{{"call", model.zerobondOption(Option::Call, expiry, value, maturity, 0.86)},
                     {"put", model.zerobondOption(Option::Put, expiry, value, maturity, 0.86)},
                     {"bond", model.zerobond(maturity)},
                     {"numeraire", model.numeraire(midway)}});
    json grids = json::array();
    for (const Array& grid : {model.yGrid(7.0, 4), model.yGrid(5.0, 3, 2.5), model.yGrid(5.0, 3, 2.5, 1.25, -0.4)})
        grids.push_back(std::vector<Real>(grid.begin(), grid.end()));
    out.addCase("grids", json::object(), grids);
    out.write();
    return 0;
}
