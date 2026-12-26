// A fixed schedule and a constant price give the helper no reason to notify the curve.
#include <ql/termstructures/yield/bondhelpers.hpp>
#include <ql/termstructures/yield/piecewiseyieldcurve.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/simpledaycounter.hpp>
#include <ql/version.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("termstructures/yield/moving_bond_curve", QL_VERSION, "moving_bond_curve_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const SimpleDayCounter dc;
    const Date maturity = calendar.advance(today, 2, Years);
    const Schedule dates(today, maturity, Period(Annual), calendar, ModifiedFollowing, ModifiedFollowing,
                         DateGeneration::Backward, false);
    const auto helper = ext::make_shared<FixedRateBondHelper>(Handle<Quote>(ext::make_shared<SimpleQuote>(100.0)),
        0, 100.0, dates, std::vector<Rate>{0.02}, dc, ModifiedFollowing, 100.0);
    const std::vector<ext::shared_ptr<RateHelper>> instruments{helper};
    PiecewiseYieldCurve<Discount, LogLinear> curve(0, calendar, instruments, dc);
    const Real initial = curve.discount(maturity);
    Settings::instance().evaluationDate() = calendar.advance(today, 23, Months, ModifiedFollowing);
    out.addCase("roll", {}, {{"initial", initial}, {"later", curve.discount(maturity)}});
    out.write();
}
