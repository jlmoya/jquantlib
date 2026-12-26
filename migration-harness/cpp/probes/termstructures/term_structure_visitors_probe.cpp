// migration-harness/cpp/probes/termstructures/term_structure_visitors_probe.cpp
// Which visitors a bootstrap helper, a volatility term structure, a path payoff, a commodity cash flow or a default
// event accepts. For every object: the classes whose visitor it accepts when the visitor knows that class only, the one
// it chooses when the visitor knows them all, and the error for a visitor that knows none.

#include <ql/version.hpp>
#include <ql/currencies/america.hpp>
#include <ql/experimental/commodities/commoditycashflow.hpp>
#include <ql/experimental/credit/defaultevent.hpp>
#include <ql/experimental/mcbasket/pathpayoff.hpp>
#include <ql/experimental/termstructures/basisswapratehelpers.hpp>
#include <ql/experimental/termstructures/crosscurrencyratehelpers.hpp>
#include <ql/experimental/termstructures/overnightindexedfundingratehelper.hpp>
#include <ql/experimental/volatility/extendedblackvariancecurve.hpp>
#include <ql/experimental/volatility/extendedblackvariancesurface.hpp>
#include <ql/experimental/volatility/sabrvoltermstructure.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/ibor/eonia.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/ibor/usdlibor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/processes/hestonprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/credit/defaultprobabilityhelpers.hpp>
#include <ql/termstructures/inflation/inflationhelpers.hpp>
#include <ql/termstructures/volatility/equityfx/blackconstantvol.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancecurve.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancesurface.hpp>
#include <ql/termstructures/volatility/equityfx/blackvolsurfacedelta.hpp>
#include <ql/termstructures/volatility/equityfx/fixedlocalvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/hestonblackvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/impliedvoltermstructure.hpp>
#include <ql/termstructures/volatility/equityfx/localconstantvol.hpp>
#include <ql/termstructures/volatility/equityfx/localvolcurve.hpp>
#include <ql/termstructures/volatility/equityfx/localvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/noexceptlocalvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/piecewiseblackvariancesurface.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/yield/bondhelpers.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/multipleresetsswaphelper.hpp>
#include <ql/termstructures/yield/oisratehelper.hpp>
#include <ql/termstructures/yield/overnightindexfutureratehelper.hpp>
#include <ql/termstructures/yield/ratehelpers.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedstates.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    struct NoVisitor : public AcyclicVisitor {};

    template <class T>
    struct OnlyVisitor : public AcyclicVisitor, public Visitor<T> {
        int visits = 0;
        void visit(T&) override { ++visits; }
    };

    template <class... T>
    struct AnyVisitor;
    template <class T>
    struct AnyVisitor<T> : public virtual AcyclicVisitor, public Visitor<T> {
        const std::vector<std::string>* names = nullptr;
        json visited = json::array();
        void visit(T&) override { visited.push_back(names->back()); }
    };
    template <class T, class... Others>
    struct AnyVisitor<T, Others...> : public AnyVisitor<Others...>, public Visitor<T> {
        using AnyVisitor<Others...>::visit;
        void visit(T&) override {
            this->visited.push_back((*this->names)[this->names->size() - sizeof...(Others) - 1]);
        }
    };

    template <class... T>
    class Visits {
      public:
        Visits(ReferenceWriter& out, std::vector<std::string> names) : out_(out), names_(std::move(names)) {}

        template <class Visited>
        void add(const std::string& name, Visited& visited) {
            json accepted = json::array();
            std::size_t i = 0;
            (only<T>(visited, names_[i++], accepted), ...);
            AnyVisitor<T...> any;
            any.names = &names_;
            visited.accept(any);
            std::string error = "no error";
            try {
                NoVisitor none;
                visited.accept(none);
            } catch (const std::exception& e) {
                error = e.what();
            }
            out_.addCase(name, json::object(), {{"accepted", accepted}, {"chosen", any.visited}, {"none", error}});
        }

      private:
        template <class V, class Visited>
        static void only(Visited& visited, const std::string& name, json& accepted) {
            OnlyVisitor<V> visitor;
            try {
                visited.accept(visitor);
            } catch (const std::exception&) {
            }
            for (int i = 0; i < visitor.visits; ++i)
                accepted.push_back(name);
        }

        ReferenceWriter& out_;
        std::vector<std::string> names_;
    };

    struct Basket : public PathPayoff {
        std::string name() const override { return "basket"; }
        std::string description() const override { return "basket"; }
        void value(const Matrix&, const std::vector<Handle<YieldTermStructure>>&, Array&, Array&,
                   std::vector<Array>&) const override {}
        Size basisSystemDimension() const override { return 0; }
    };

    struct SettledEvent : public DefaultEvent {
        using DefaultEvent::DefaultEvent;
        DefaultSettlement& mutableSettlement() { return defSettlement_; }
    };

}

int main() {
    ReferenceWriter out("termstructures/term_structure_visitors", QL_VERSION, "term_structure_visitors_probe");

    const Date today(16, September, 2015), start(18, September, 2015), december(16, December, 2015),
        march(16, March, 2016), end(18, September, 2020);
    Settings::instance().evaluationDate() = today;
    const Calendar target = TARGET();
    const DayCounter dc = Actual365Fixed(), thirty360 = Thirty360(Thirty360::BondBasis);
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, dc));
    const Handle<Quote> quote(ext::make_shared<SimpleQuote>(0.02)), second(ext::make_shared<SimpleQuote>(0.001)),
        price(ext::make_shared<SimpleQuote>(101.0)), spot(ext::make_shared<SimpleQuote>(100.0));
    const auto euribor6 = ext::make_shared<Euribor6M>(curve);
    const auto euribor3 = ext::make_shared<Euribor3M>(curve);
    const auto libor = ext::make_shared<USDLibor>(3 * Months, curve);
    const auto estr = ext::make_shared<Estr>(curve);
    const auto rpi = ext::make_shared<UKRPI>();
    const Schedule schedule(start, end, 6 * Months, target, Unadjusted, Unadjusted, DateGeneration::Backward, false);
    const std::vector<Rate> coupons{0.04};
    const Period lag = 3 * Months;

    Visits<RateHelper, DepositRateHelper, FraRateHelper, FuturesRateHelper, SwapRateHelper, OISRateHelper,
           MultipleResetsSwapRateHelper, OvernightIndexFutureRateHelper, BMASwapRateHelper, FxSwapRateHelper,
           BondHelper, FixedRateBondHelper, CPIBondHelper, IborIborBasisSwapRateHelper,
           OvernightIborBasisSwapRateHelper, ConstNotionalCrossCurrencySwapRateHelper,
           ConstNotionalCrossCurrencyBasisSwapRateHelper, MtMCrossCurrencyBasisSwapRateHelper,
           OvernightOvernightBasisSwapRateHelper, OvernightIndexedFundingRateHelper>
        rateHelpers(out, {"RateHelper", "DepositRateHelper", "FraRateHelper", "FuturesRateHelper", "SwapRateHelper",
                          "OISRateHelper", "MultipleResetsSwapRateHelper", "OvernightIndexFutureRateHelper",
                          "BMASwapRateHelper", "FxSwapRateHelper", "BondHelper", "FixedRateBondHelper",
                          "CPIBondHelper", "IborIborBasisSwapRateHelper", "OvernightIborBasisSwapRateHelper",
                          "ConstNotionalCrossCurrencySwapRateHelper", "ConstNotionalCrossCurrencyBasisSwapRateHelper",
                          "MtMCrossCurrencyBasisSwapRateHelper", "OvernightOvernightBasisSwapRateHelper",
                          "OvernightIndexedFundingRateHelper"});
    const auto rate = [&](const std::string& name, RateHelper&& h) { rateHelpers.add(name, h); };
    rate("DepositRateHelper", DepositRateHelper(quote, euribor6));
    rate("FraRateHelper", FraRateHelper(quote, 3 * Months, euribor6));
    rate("FuturesRateHelper", FuturesRateHelper(quote, december, euribor3, second));
    rate("SwapRateHelper", SwapRateHelper(quote, 5 * Years, target, Annual, Unadjusted, thirty360, euribor6));
    rate("OISRateHelper", OISRateHelper(2, 5 * Years, quote, estr));
    rate("MultipleResetsSwapRateHelper", MultipleResetsSwapRateHelper(2, 5 * Years, quote, euribor3, 2));
    rate("OvernightIndexFutureRateHelper", OvernightIndexFutureRateHelper(quote, december, march, estr, second));
    rate("BMASwapRateHelper",
         BMASwapRateHelper(quote, 5 * Years, 1, UnitedStates(UnitedStates::Settlement), 3 * Months, Following, dc,
                           ext::make_shared<BMAIndex>(curve), libor));
    rate("FxSwapRateHelper", FxSwapRateHelper(quote, second, 1 * Years, 2, target, Following, false, true, curve));
    rate("BondHelper", BondHelper(price, ext::make_shared<FixedRateBond>(3, 100.0, schedule, coupons, thirty360)));
    rate("FixedRateBondHelper", FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360));
    rate("CPIBondHelper", CPIBondHelper(price, 3, 100.0, 250.0, lag, rpi, CPI::Flat, schedule, coupons, thirty360));
    rate("IborIborBasisSwapRateHelper", IborIborBasisSwapRateHelper(quote, 5 * Years, 2, target, Following, false,
                                                                    euribor3, euribor6, curve, true));
    rate("OvernightIborBasisSwapRateHelper",
         OvernightIborBasisSwapRateHelper(quote, 5 * Years, 2, target, Following, false, estr, euribor3, curve));
    rate("OvernightOvernightBasisSwapRateHelper",
         OvernightOvernightBasisSwapRateHelper(quote, 5 * Years, 2, target, Following, false,
                                               ext::make_shared<Eonia>(curve), estr, curve));
    rate("OvernightIndexedFundingRateHelper",
         OvernightIndexedFundingRateHelper(quote, 5 * Years, 2, target, Following, false, estr, 3 * Months, dc));
    rate("ConstNotionalCrossCurrencySwapRateHelper",
         ConstNotionalCrossCurrencySwapRateHelper(quote, 5 * Years, 2, target, Following, false, Annual, thirty360,
                                                  libor, curve, true));
    rate("ConstNotionalCrossCurrencyBasisSwapRateHelper",
         ConstNotionalCrossCurrencyBasisSwapRateHelper(quote, 5 * Years, 2, target, Following, false, euribor3, libor,
                                                       curve, true, true));
    rate("MtMCrossCurrencyBasisSwapRateHelper",
         MtMCrossCurrencyBasisSwapRateHelper(quote, 5 * Years, 2, target, Following, false, euribor3, libor, curve,
                                             true, true, true));

    Visits<DefaultProbabilityHelper> defaultHelpers(out, {"DefaultProbabilityHelper"});
    SpreadCdsHelper cds(0.01, 5 * Years, 1, target, Quarterly, Following, DateGeneration::CDS, dc, 0.4, curve);
    defaultHelpers.add("SpreadCdsHelper", cds);

    Visits<BootstrapHelper<ZeroInflationTermStructure>> inflationHelpers(out, {"BootstrapHelper"});
    ZeroCouponInflationSwapHelper zeroSwap(quote, lag, end, target, Following, dc, rpi, CPI::Flat);
    inflationHelpers.add("ZeroCouponInflationSwapHelper", zeroSwap);

    Visits<BlackVolTermStructure, BlackVolatilityTermStructure, BlackVarianceTermStructure, BlackConstantVol,
           ImpliedVolTermStructure, BlackVarianceCurve, BlackVarianceSurface, PiecewiseBlackVarianceSurface,
           BlackVolatilitySurfaceDelta, ExtendedBlackVarianceCurve, ExtendedBlackVarianceSurface>
        blackVols(out, {"BlackVolTermStructure", "BlackVolatilityTermStructure", "BlackVarianceTermStructure",
                        "BlackConstantVol", "ImpliedVolTermStructure", "BlackVarianceCurve", "BlackVarianceSurface",
                        "PiecewiseBlackVarianceSurface", "BlackVolatilitySurfaceDelta", "ExtendedBlackVarianceCurve",
                        "ExtendedBlackVarianceSurface"});
    const auto black = [&](const std::string& name, BlackVolTermStructure&& v) { blackVols.add(name, v); };
    const std::vector<Date> dates{march, end};
    const std::vector<Real> strikes{90.0, 110.0};
    const Matrix vols(2, 2, 0.2), deltaVols(2, 3, 0.2);
    const Handle<Quote> vol(ext::make_shared<SimpleQuote>(0.2));
    const auto constantVol = ext::make_shared<BlackConstantVol>(today, target, 0.2, dc);
    const Handle<BlackVolTermStructure> blackVol(constantVol);
    const auto varianceCurve =
        ext::make_shared<BlackVarianceCurve>(today, dates, std::vector<Volatility>{0.2, 0.2}, dc);
    const auto heston = ext::make_shared<HestonModel>(
        ext::make_shared<HestonProcess>(curve, curve, spot, 0.04, 1.0, 0.04, 0.5, -0.5));
    black("BlackConstantVol", BlackConstantVol(*constantVol));
    black("ImpliedVolTermStructure", ImpliedVolTermStructure(blackVol, march));
    black("BlackVarianceCurve", BlackVarianceCurve(*varianceCurve));
    black("BlackVarianceSurface", BlackVarianceSurface(today, target, dates, strikes, vols, dc));
    black("PiecewiseBlackVarianceSurface",
          PiecewiseBlackVarianceSurface(today, end, ext::make_shared<FlatSmileSection>(end, 0.2, dc, today), dc));
    black("BlackVolatilitySurfaceDelta",
          BlackVolatilitySurfaceDelta(today, dates, {-0.25}, {0.25}, true, deltaVols, dc, target, spot, curve, curve));
    black("ExtendedBlackVarianceCurve", ExtendedBlackVarianceCurve(today, dates, {vol, vol}, dc));
    // no ExtendedBlackVarianceSurface: its constructor reads behind the end of its volatilities
    black("SABRVolTermStructure", SABRVolTermStructure(0.2, 1.0, 0.3, -0.2, 100.0, 0.03, today, dc));
    black("HestonBlackVolSurface", HestonBlackVolSurface(Handle<HestonModel>(heston)));

    Visits<LocalVolTermStructure, LocalConstantVol, LocalVolCurve, LocalVolSurface>
        localVols(out, {"LocalVolTermStructure", "LocalConstantVol", "LocalVolCurve", "LocalVolSurface"});
    const auto local = [&](const std::string& name, LocalVolTermStructure&& v) { localVols.add(name, v); };
    local("LocalConstantVol", LocalConstantVol(today, 0.2, dc));
    local("LocalVolCurve", LocalVolCurve(Handle<BlackVarianceCurve>(varianceCurve)));
    local("LocalVolSurface", LocalVolSurface(blackVol, curve, curve, 100.0));
    local("NoExceptLocalVolSurface", NoExceptLocalVolSurface(blackVol, curve, curve, 100.0, 0.1));
    local("FixedLocalVolSurface", FixedLocalVolSurface(today, dates, strikes, ext::make_shared<Matrix>(vols), dc));

    Visits<PathPayoff> pathPayoffs(out, {"PathPayoff"});
    Basket basket;
    pathPayoffs.add("PathPayoff", basket);

    Visits<Event, CashFlow, CommodityCashFlow, DefaultEvent, DefaultEvent::DefaultSettlement>
        events(out, {"Event", "CashFlow", "CommodityCashFlow", "DefaultEvent", "DefaultSettlement"});
    const Money money(100.0, USDCurrency());
    CommodityCashFlow commodity(march, money, money, money, money, 1.0, 1.0, true);
    events.add("CommodityCashFlow", commodity);
    SettledEvent settled(march, DefaultType(), USDCurrency(), SnrFor, end, 0.4);
    events.add("DefaultEvent", settled);
    events.add("DefaultSettlement", settled.mutableSettlement());
    out.write();
    return 0;
}
