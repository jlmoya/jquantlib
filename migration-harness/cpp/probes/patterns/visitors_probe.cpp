// migration-harness/cpp/probes/patterns/visitors_probe.cpp
// Which visitors a payoff, an event or a cash flow accepts. For every object: the classes whose visitor it accepts
// when the visitor knows that class only, the one it chooses when the visitor knows them all, and the error for a
// visitor that knows none.

#include <ql/version.hpp>
#include <ql/cashflows/averagebmacoupon.hpp>
#include <ql/cashflows/capflooredcoupon.hpp>
#include <ql/cashflows/capflooredinflationcoupon.hpp>
#include <ql/cashflows/cpicoupon.hpp>
#include <ql/cashflows/digitalcmscoupon.hpp>
#include <ql/cashflows/digitaliborcoupon.hpp>
#include <ql/cashflows/dividend.hpp>
#include <ql/cashflows/equitycashflow.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/multipleresetscoupon.hpp>
#include <ql/cashflows/overnightindexedcoupon.hpp>
#include <ql/cashflows/rangeaccrual.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/cashflows/zeroinflationcashflow.hpp>
#include <ql/currencies/europe.hpp>
#include <ql/event.hpp>
#include <ql/experimental/coupons/digitalcmsspreadcoupon.hpp>
#include <ql/experimental/coupons/strippedcapflooredcoupon.hpp>
#include <ql/experimental/fx/fxresetcashflows.hpp>
#include <ql/indexes/bmaindex.hpp>
#include <ql/indexes/equityindex.hpp>
#include <ql/indexes/ibor/estr.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/instruments/basketoption.hpp>
#include <ql/instruments/bonds/convertiblebonds.hpp>
#include <ql/instruments/forward.hpp>
#include <ql/instruments/stickyratchet.hpp>
#include <ql/instruments/vanillaswingoption.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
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
        void visit(T&) override { this->visited.push_back((*this->names)[this->names->size() - sizeof...(Others) - 1]); }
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

}

int main() {
    ReferenceWriter out("patterns/visitors", QL_VERSION, "visitors_probe");

    Visits<Payoff, TypePayoff, StrikedTypePayoff, FloatingTypePayoff, NullPayoff, PlainVanillaPayoff,
           PercentageStrikePayoff, AssetOrNothingPayoff, CashOrNothingPayoff, GapPayoff, SuperFundPayoff,
           SuperSharePayoff, VanillaForwardPayoff, ForwardTypePayoff, DoubleStickyRatchetPayoff, RatchetPayoff,
           StickyPayoff, RatchetMaxPayoff, RatchetMinPayoff, StickyMaxPayoff, StickyMinPayoff, BasketPayoff,
           MinBasketPayoff, MaxBasketPayoff, AverageBasketPayoff, SpreadBasketPayoff>
        payoffs(out, {"Payoff", "TypePayoff", "StrikedTypePayoff", "FloatingTypePayoff", "NullPayoff",
                      "PlainVanillaPayoff", "PercentageStrikePayoff", "AssetOrNothingPayoff", "CashOrNothingPayoff",
                      "GapPayoff", "SuperFundPayoff", "SuperSharePayoff", "VanillaForwardPayoff", "ForwardTypePayoff",
                      "DoubleStickyRatchetPayoff", "RatchetPayoff", "StickyPayoff", "RatchetMaxPayoff",
                      "RatchetMinPayoff", "StickyMaxPayoff", "StickyMinPayoff", "BasketPayoff", "MinBasketPayoff",
                      "MaxBasketPayoff", "AverageBasketPayoff", "SpreadBasketPayoff"});
    const auto payoff = [&](const std::string& name, Payoff&& p) { payoffs.add(name, p); };
    const auto call = ext::make_shared<PlainVanillaPayoff>(Option::Call, 100.0);
    payoff("NullPayoff", NullPayoff());
    payoff("FloatingTypePayoff", FloatingTypePayoff(Option::Call));
    payoff("PlainVanillaPayoff", PlainVanillaPayoff(Option::Call, 100.0));
    payoff("PercentageStrikePayoff", PercentageStrikePayoff(Option::Call, 1.1));
    payoff("AssetOrNothingPayoff", AssetOrNothingPayoff(Option::Call, 100.0));
    payoff("CashOrNothingPayoff", CashOrNothingPayoff(Option::Call, 100.0, 10.0));
    payoff("GapPayoff", GapPayoff(Option::Call, 100.0, 110.0));
    payoff("SuperFundPayoff", SuperFundPayoff(100.0, 110.0));
    payoff("SuperSharePayoff", SuperSharePayoff(100.0, 110.0, 10.0));
    payoff("VanillaForwardPayoff", VanillaForwardPayoff(Option::Call, 100.0));
    payoff("ForwardTypePayoff", ForwardTypePayoff(Position::Long, 100.0));
    payoff("DoubleStickyRatchetPayoff", DoubleStickyRatchetPayoff(1, 1, 1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5));
    payoff("RatchetPayoff", RatchetPayoff(1, 1, 0, 0, 0.02, 0.5));
    payoff("StickyPayoff", StickyPayoff(1, 1, 0, 0, 0.02, 0.5));
    payoff("RatchetMaxPayoff", RatchetMaxPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5));
    payoff("RatchetMinPayoff", RatchetMinPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5));
    payoff("StickyMaxPayoff", StickyMaxPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5));
    payoff("StickyMinPayoff", StickyMinPayoff(1, 1, 1, 0, 0, 0, 0.02, 0.03, 0.5));
    payoff("MinBasketPayoff", MinBasketPayoff(call));
    payoff("MaxBasketPayoff", MaxBasketPayoff(call));
    payoff("AverageBasketPayoff", AverageBasketPayoff(call, 2));
    payoff("SpreadBasketPayoff", SpreadBasketPayoff(call));

    const Date today(16, September, 2015), start(16, November, 2015), end(16, May, 2016);
    Settings::instance().evaluationDate() = today;
    const DayCounter dc = Actual360();
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.03, dc));
    const auto ibor = ext::make_shared<Euribor6M>(curve);
    const auto cms = ext::make_shared<EuriborSwapIsdaFixA>(10 * Years, curve);
    const auto spread =
        ext::make_shared<SwapSpreadIndex>("spread", cms, ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve));
    const auto rpi = ext::make_shared<UKRPI>();
    const auto yoy = ext::make_shared<YoYInflationIndex>(rpi);
    const auto equity = ext::make_shared<EquityIndex>("equity", TARGET(), EURCurrency());
    const Schedule resets(start, end, 3 * Months, TARGET(), Following, Following, DateGeneration::Forward, false);

    Visits<Event, Callability, SoftCallability, CashFlow, SimpleCashFlow, Redemption, AmortizingPayment, Dividend,
           FixedDividend, FractionalDividend, IndexedCashFlow, EquityCashFlow, ZeroInflationCashFlow, CPICashFlow,
           Coupon, FixedRateCoupon, FloatingRateCoupon, IborCoupon, CmsCoupon, CmsSpreadCoupon, OvernightIndexedCoupon,
           AverageBMACoupon, MultipleResetsCoupon, RangeAccrualFloatersCoupon, CappedFlooredCoupon,
           CappedFlooredIborCoupon, CappedFlooredCmsCoupon, CappedFlooredCmsSpreadCoupon,
           CappedFlooredOvernightIndexedCoupon, StrippedCappedFlooredCoupon, DigitalCoupon, DigitalIborCoupon,
           DigitalCmsCoupon, DigitalCmsSpreadCoupon, InflationCoupon, CPICoupon, YoYInflationCoupon,
           CappedFlooredYoYInflationCoupon, FxResetCoupon, FxResetNotionalExchange>
        events(out, {"Event", "Callability", "SoftCallability", "CashFlow", "SimpleCashFlow", "Redemption",
                     "AmortizingPayment", "Dividend", "FixedDividend", "FractionalDividend", "IndexedCashFlow",
                     "EquityCashFlow", "ZeroInflationCashFlow", "CPICashFlow", "Coupon", "FixedRateCoupon",
                     "FloatingRateCoupon", "IborCoupon", "CmsCoupon", "CmsSpreadCoupon", "OvernightIndexedCoupon",
                     "AverageBMACoupon", "MultipleResetsCoupon", "RangeAccrualFloatersCoupon", "CappedFlooredCoupon",
                     "CappedFlooredIborCoupon", "CappedFlooredCmsCoupon", "CappedFlooredCmsSpreadCoupon",
                     "CappedFlooredOvernightIndexedCoupon", "StrippedCappedFlooredCoupon", "DigitalCoupon",
                     "DigitalIborCoupon", "DigitalCmsCoupon", "DigitalCmsSpreadCoupon", "InflationCoupon", "CPICoupon",
                     "YoYInflationCoupon", "CappedFlooredYoYInflationCoupon", "FxResetCoupon",
                     "FxResetNotionalExchange"});
    const auto event = [&](const std::string& name, Event&& e) { events.add(name, e); };

    const Bond::Price price(101.0, Bond::Price::Clean);
    event("SimpleEvent", detail::simple_event(end));
    event("Callability", Callability(price, Callability::Call, end));
    event("SoftCallability", SoftCallability(price, end, 1.2));
    event("SimpleCashFlow", SimpleCashFlow(1.0, end));
    event("Redemption", Redemption(1.0, end));
    event("AmortizingPayment", AmortizingPayment(1.0, end));
    event("FixedDividend", FixedDividend(1.0, end));
    event("FractionalDividend", FractionalDividend(0.01, 100.0, end));
    event("IndexedCashFlow", IndexedCashFlow(100.0, equity, start, end, end));
    event("EquityCashFlow", EquityCashFlow(100.0, equity, start, end, end));
    event("ZeroInflationCashFlow", ZeroInflationCashFlow(100.0, rpi, CPI::Flat, start, end, 3 * Months, end));
    event("CPICashFlow", CPICashFlow(100.0, rpi, start, 250.0, end, 3 * Months, CPI::Flat, end));

    const auto iborCoupon = ext::make_shared<IborCoupon>(end, 100.0, start, end, 2, ibor);
    const auto cmsCoupon = ext::make_shared<CmsCoupon>(end, 100.0, start, end, 2, cms);
    const auto spreadCoupon = ext::make_shared<CmsSpreadCoupon>(end, 100.0, start, end, 2, spread);
    const auto overnight =
        ext::make_shared<OvernightIndexedCoupon>(end, 100.0, start, end, ext::make_shared<Estr>(curve));
    const auto yoyCoupon = ext::make_shared<YoYInflationCoupon>(end, 100.0, start, end, 0, yoy, 3 * Months, CPI::Flat, dc);
    event("FixedRateCoupon", FixedRateCoupon(end, 100.0, 0.02, dc, start, end));
    event("FloatingRateCoupon", FloatingRateCoupon(end, 100.0, start, end, 2, ibor));
    event("IborCoupon", IborCoupon(*iborCoupon));
    event("CmsCoupon", CmsCoupon(*cmsCoupon));
    event("CmsSpreadCoupon", CmsSpreadCoupon(*spreadCoupon));
    event("OvernightIndexedCoupon", OvernightIndexedCoupon(*overnight));
    event("AverageBMACoupon", AverageBMACoupon(end, 100.0, start, end, ext::make_shared<BMAIndex>(curve)));
    event("MultipleResetsCoupon", MultipleResetsCoupon(end, 100.0, resets, 2, ext::make_shared<Euribor3M>(curve)));
    event("RangeAccrualFloatersCoupon",
          RangeAccrualFloatersCoupon(end, 100.0, ibor, start, end, 2, dc, 1.0, 0.0, start, end, resets, 0.01, 0.05));
    event("CappedFlooredCoupon", CappedFlooredCoupon(iborCoupon, 0.04, 0.01));
    event("CappedFlooredIborCoupon", CappedFlooredIborCoupon(end, 100.0, start, end, 2, ibor, 1.0, 0.0, 0.04, 0.01));
    event("CappedFlooredCmsCoupon", CappedFlooredCmsCoupon(end, 100.0, start, end, 2, cms, 1.0, 0.0, 0.04, 0.01));
    event("CappedFlooredCmsSpreadCoupon",
          CappedFlooredCmsSpreadCoupon(end, 100.0, start, end, 2, spread, 1.0, 0.0, 0.04, 0.01));
    event("CappedFlooredOvernightIndexedCoupon", CappedFlooredOvernightIndexedCoupon(overnight, 0.04, 0.01));
    event("StrippedCappedFlooredCoupon",
          StrippedCappedFlooredCoupon(ext::make_shared<CappedFlooredCoupon>(iborCoupon, 0.04, 0.01)));
    event("StrippedCappedFlooredCoupon on Ibor", StrippedCappedFlooredCoupon(ext::make_shared<CappedFlooredIborCoupon>(
                                                     end, 100.0, start, end, 2, ibor, 1.0, 0.0, 0.04, 0.01)));
    event("DigitalCoupon", DigitalCoupon(iborCoupon, 0.04));
    event("DigitalIborCoupon", DigitalIborCoupon(iborCoupon, 0.04));
    event("DigitalCmsCoupon", DigitalCmsCoupon(cmsCoupon, 0.04));
    event("DigitalCmsSpreadCoupon", DigitalCmsSpreadCoupon(spreadCoupon, 0.04));
    event("CPICoupon", CPICoupon(250.0, end, 100.0, start, end, rpi, 3 * Months, CPI::Flat, dc, 0.02));
    event("YoYInflationCoupon", YoYInflationCoupon(*yoyCoupon));
    event("CappedFlooredYoYInflationCoupon", CappedFlooredYoYInflationCoupon(yoyCoupon, 0.04, 0.01));
    event("FxResetCoupon", FxResetCoupon(iborCoupon, 100.0, FxReset(start, start)));
    event("FxResetNotionalExchange", FxResetNotionalExchange(end, 100.0, FxReset(start, start), std::nullopt));
    out.write();
    return 0;
}
