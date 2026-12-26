// migration-harness/cpp/probes/patterns/empty_handles_probe.cpp
// Objects that are given an empty handle: whether they notify their observers when the handle is linked, and when what
// it is linked to changes. Some classes register with a handle only when it is not empty in the constructor.

#include <ql/version.hpp>
#include <ql/cashflows/lineartsrpricer.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/experimental/coupons/lognormalcmsspreadpricer.hpp>
#include <ql/indexes/equityindex.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/models/equity/hestonslvfdmmodel.hpp>
#include <ql/models/equity/hestonslvmcmodel.hpp>
#include <ql/models/marketmodels/browniangenerators/mtbrowniangenerator.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/pricingengines/capfloor/gaussian1dcapfloorengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dfloatfloatswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dnonstandardswaptionengine.hpp>
#include <ql/pricingengines/swaption/gaussian1dswaptionengine.hpp>
#include <ql/pricingengines/vanilla/analyticeuropeanengine.hpp>
#include <ql/processes/blackscholesprocess.hpp>
#include <ql/processes/hestonprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/volatility/equityfx/localconstantvol.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/overnightindexfutureratehelper.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    struct Flag : public Observer {
        bool up = false;
        void update() override { up = true; }
        bool lower() {
            const bool was = up;
            up = false;
            return was;
        }
    };

}

int main() {
    ReferenceWriter out("patterns/empty_handles", QL_VERSION, "empty_handles_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const Actual365Fixed dc;

    const auto rate = ext::make_shared<SimpleQuote>(0.03);
    const auto quote = ext::make_shared<SimpleQuote>(0.5);
    const auto volatility = ext::make_shared<SimpleQuote>(0.2);
    const ext::shared_ptr<YieldTermStructure> curve =
        ext::make_shared<FlatForward>(today, Handle<Quote>(rate), dc);
    const ext::shared_ptr<LocalVolTermStructure> localVol =
        ext::make_shared<LocalConstantVol>(today, Handle<Quote>(volatility), dc);

    // first the observable of an object with the empty handle, then the link, then a change of the quote behind it
    const auto test = [&](const std::string& name, auto& handle, const auto& target,
                          const ext::shared_ptr<SimpleQuote>& source, const ext::shared_ptr<Observable>& observable) {
        Flag flag;
        flag.registerWith(observable);
        handle.linkTo(target);
        const bool linked = flag.lower();
        source->setValue(source->value() + 0.001);
        const bool changed = flag.lower();
        handle.reset();
        const bool reset = flag.lower();
        out.addCase(name, json::object(), {{"linked", linked}, {"changed", changed}, {"reset", reset}});
    };

    // indexes
    {
        RelinkableHandle<YieldTermStructure> interest, dividend;
        RelinkableHandle<Quote> spot;
        const auto index = ext::make_shared<EquityIndex>("equity", calendar, EURCurrency(), interest, dividend, spot);
        test("equity index, interest", interest, curve, rate, index);
        test("equity index, dividend", dividend, curve, rate, index);
        test("equity index, spot", spot, quote, quote, index);
    }

    // coupon pricers
    {
        const Handle<SwaptionVolatilityStructure> surface(
            ext::make_shared<ConstantSwaptionVolatility>(today, calendar, Following, 0.2, dc));
        const Handle<Quote> reversion(ext::make_shared<SimpleQuote>(0.01));
        RelinkableHandle<YieldTermStructure> discount;
        const auto cms = ext::make_shared<LinearTsrPricer>(surface, reversion, discount);
        test("linear TSR pricer, discount curve", discount, curve, rate, cms);
        RelinkableHandle<Quote> correlation, second;
        RelinkableHandle<YieldTermStructure> spreadDiscount;
        const auto spread = ext::make_shared<LognormalCmsSpreadPricer>(
            ext::make_shared<LinearTsrPricer>(surface, reversion), correlation, spreadDiscount);
        test("spread pricer, correlation", correlation, quote, quote, spread);
        test("spread pricer, discount curve", spreadDiscount, curve, rate, spread);
        spread->setCorrelation(second);
        test("spread pricer, first correlation after the second was set", correlation, quote, quote, spread);
        test("spread pricer, second correlation", second, quote, quote, spread);
        spread->setCorrelation();
        test("spread pricer, second correlation after it was taken away", second, quote, quote, spread);
    }

    // engines and models
    const Handle<YieldTermStructure> flat(ext::make_shared<FlatForward>(today, 0.02, dc));
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    {
        const auto process = ext::make_shared<GeneralizedBlackScholesProcess>(
            spot, flat, flat,
            Handle<BlackVolTermStructure>(ext::make_shared<BlackConstantVol>(today, calendar, 0.2, dc)));
        RelinkableHandle<YieldTermStructure> discount;
        test("analytic European engine, discount curve", discount, curve, rate,
             ext::make_shared<AnalyticEuropeanEngine>(process, discount));
    }
    {
        const Handle<Gaussian1dModel> model(
            ext::make_shared<Gsr>(flat, std::vector<Date>(), std::vector<Real>{0.01}, 0.03, 15.0));
        RelinkableHandle<YieldTermStructure> discount;
        RelinkableHandle<Quote> oas;
        test("Gaussian1d swaption engine, discount curve", discount, curve, rate,
             ext::make_shared<Gaussian1dSwaptionEngine>(model, 64, 7.0, true, false, discount));
        const auto nonstandard =
            ext::make_shared<Gaussian1dNonstandardSwaptionEngine>(model, 64, 7.0, true, false, oas, discount);
        test("Gaussian1d nonstandard swaption engine, discount curve", discount, curve, rate, nonstandard);
        test("Gaussian1d nonstandard swaption engine, spread", oas, quote, quote, nonstandard);
        const auto floatFloat =
            ext::make_shared<Gaussian1dFloatFloatSwaptionEngine>(model, 64, 7.0, true, false, oas, discount);
        test("Gaussian1d float float swaption engine, discount curve", discount, curve, rate, floatFloat);
        test("Gaussian1d float float swaption engine, spread", oas, quote, quote, floatFloat);
        test("Gaussian1d cap engine, discount curve", discount, curve, rate,
             ext::make_shared<Gaussian1dCapFloorEngine>(*model, 64, 7.0, true, false, discount));
        // the curve is there from the beginning
        discount.linkTo(curve);
        test("Gaussian1d swaption engine, first discount curve", discount, *flat, rate,
             ext::make_shared<Gaussian1dSwaptionEngine>(model, 64, 7.0, true, false, discount));
        discount.linkTo(curve);
        test("Gaussian1d cap engine, first discount curve", discount, *flat, rate,
             ext::make_shared<Gaussian1dCapFloorEngine>(*model, 64, 7.0, true, false, discount));
    }
    {
        const auto heston = ext::make_shared<HestonModel>(
            ext::make_shared<HestonProcess>(flat, flat, spot, 0.04, 1.0, 0.04, 0.3, -0.5));
        const auto refused = [&](const std::string& name, const std::function<void()>& f) {
            try {
                f();
                out.addCase(name, json::object(), "no error");
            } catch (const std::exception& e) {
                out.addCase(name, json::object(), e.what());
            }
        };
        const HestonSLVFokkerPlanckFdmParams params = {
            101, 101, 50, 20, 2.0, 0, 2, 0.1, 1e-4, 10000, 1e-5, 1e-5, 0.0000025, 1.0, 0.1, 0.9, 1e-5,
            FdmHestonGreensFct::ZeroCorrelation, FdmSquareRootFwdOp::Log, FdmSchemeDesc::ModifiedCraigSneyd()};
        RelinkableHandle<LocalVolTermStructure> local;
        RelinkableHandle<HestonModel> model;
        const auto fdm = ext::make_shared<HestonSLVFDMModel>(local, model, today + 365, params);
        fdm->alwaysForwardNotifications();
        refused("Heston SLV by finite differences, empty model", [&] { fdm->hestonProcess(); });
        refused("Heston SLV by finite differences, empty volatility", [&] { fdm->localVol(); });
        test("Heston SLV by finite differences, volatility", local, localVol, volatility, fdm);
        {
            Flag flag;
            flag.registerWith(fdm);
            model.linkTo(heston);
            const bool linked = flag.lower();
            heston->setParams(heston->params());
            const bool changed = flag.lower();
            model.reset();
            out.addCase("Heston SLV by finite differences, model", json::object(),
                        {{"linked", linked}, {"changed", changed}, {"reset", flag.lower()}});
        }
        const auto generators = ext::make_shared<MTBrownianGeneratorFactory>(42);
        refused("Heston SLV by Monte Carlo, constructor without model",
                [&] { HestonSLVMCModel(local, model, generators, today + 365); });
        const auto mc = ext::make_shared<HestonSLVMCModel>(local, Handle<HestonModel>(heston), generators, today + 365);
        mc->alwaysForwardNotifications();
        refused("Heston SLV by Monte Carlo, empty volatility", [&] { mc->localVol(); });
        test("Heston SLV by Monte Carlo, volatility", local, localVol, volatility, mc);
    }

    // rate helpers
    {
        RelinkableHandle<Quote> convexity;
        test("overnight future helper, convexity adjustment", convexity, quote, quote,
             ext::make_shared<OvernightIndexFutureRateHelper>(Handle<Quote>(ext::make_shared<SimpleQuote>(99.0)),
                                                              Date(16, December, 2015), Date(16, March, 2016),
                                                              ext::make_shared<Estr>(), convexity));
    }

    out.write();
    return 0;
}
