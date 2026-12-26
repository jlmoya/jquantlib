// QuantLib v1.44.1 test-suite/normalclvmodel.cpp:61-88,267-272.
#include "../../common.hpp"
#include <ql/experimental/models/normalclvmodel.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>

using namespace QuantLib;

namespace {
    struct MappedCall : PlainVanillaPayoff {
        MappedCall() : PlainVanillaPayoff(Option::Call, 100.0) {}
        Real operator()(Real x) const override { return PlainVanillaPayoff::operator()(2.0*x); }
    };
}

int main() {
    jqml_harness::ReferenceWriter out("experimental/models/clv_distribution", QL_VERSION, "clv_distribution_probe");
    const Date today(22, June, 2016);
    const Date maturity = today + 6*Months;
    const Actual365Fixed dc;
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Handle<YieldTermStructure> q(ext::make_shared<FlatForward>(today, 0.05, dc));
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.10, dc));
    const Handle<BlackVolTermStructure> vol(ext::make_shared<BlackConstantVol>(today, NullCalendar(), 0.25, dc));
    const auto process = ext::make_shared<GeneralizedBlackScholesProcess>(spot, q, r, vol);
    const NormalCLVModel model(process, {}, {}, 5);
    out.addCase("no kernel", {{"strike", 100.0}, {"probability", 0.75}},
                {model.cdf(maturity, 100.0), model.invCDF(maturity, 0.75)});
    const MappedCall mapped;
    const PlainVanillaPayoff& payoff = mapped;
    out.addCase("mapped call", {{"price", 60.0}}, payoff(60.0));
    out.write();
}
