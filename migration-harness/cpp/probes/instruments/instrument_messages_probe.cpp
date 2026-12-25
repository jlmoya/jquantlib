// migration-harness/cpp/probes/instruments/instrument_messages_probe.cpp
// What instruments refuse and how their types print, and the year-on-year inflation swap with an engine of its own.

#include <ql/version.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/indexes/inflationindex.hpp>
#include <ql/instruments/capfloor.hpp>
#include <ql/instruments/forward.hpp>
#include <ql/instruments/inflationcapfloor.hpp>
#include <ql/instruments/makecapfloor.hpp>
#include <ql/instruments/stock.hpp>
#include <ql/instruments/swaption.hpp>
#include <ql/instruments/yearonyearinflationswap.hpp>
#include <ql/cashflows/yoyinflationcoupon.hpp>
#include <ql/pricingengines/capfloor/bacheliercapfloorengine.hpp>
#include <ql/pricingengines/capfloor/blackcapfloorengine.hpp>
#include <ql/pricingengines/swap/discountingswapengine.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include <sstream>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    json refusal(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    template <class T>
    std::string printed(const T& t) {
        std::ostringstream s;
        s << t;
        return s.str();
    }

    class TestForward : public Forward {
      public:
        TestForward(const Date& value, const Date& maturity, const Handle<YieldTermStructure>& curve)
        : Forward(Actual365Fixed(), TARGET(), Following, 2, ext::make_shared<ForwardTypePayoff>(Position::Short, 95.0),
                  value, maturity, curve) {}
        Real spotValue() const override { return 100.0; }
        Real spotIncome(const Handle<YieldTermStructure>&) const override { return 1.5; }

      protected:
        void performCalculations() const override {
            underlyingSpotValue_ = spotValue();
            underlyingIncome_ = spotIncome(incomeDiscountCurve_);
            Forward::performCalculations();
        }
    };

    class YoYEngine : public YearOnYearInflationSwap::engine {
      public:
        YoYEngine(Real fairRate, Real fairSpread, bool bps) : fairRate_(fairRate), fairSpread_(fairSpread), bps_(bps) {}
        void calculate() const override {
            seen = arguments_;
            results_.value = 3.0;
            results_.legNPV = {-10.0, 13.0};
            if (bps_)
                results_.legBPS = {-2.0, 2.5};
            results_.startDiscounts = {1.0, 1.0};
            results_.endDiscounts = {0.9, 0.9};
            results_.fairRate = fairRate_;
            results_.fairSpread = fairSpread_;
        }
        mutable YearOnYearInflationSwap::arguments seen;

      private:
        Real fairRate_, fairSpread_;
        bool bps_;
    };

    json days(const std::vector<Date>& dates) {
        json result = json::array();
        for (const Date& d : dates)
            result.push_back(d.serialNumber());
        return result;
    }

    // one shorter than the start dates
    template <class A>
    void cut(A& a, const std::string& what) {
        if (what == "accrual times") a.accrualTimes.resize(2);
        if (what == "cap rates") a.capRates.resize(1);
        if (what == "floor rates") a.floorRates.resize(0);
        if (what == "gearings") a.gearings.resize(2);
        if (what == "spreads") a.spreads.resize(4);
        if (what == "nominals") a.nominals.resize(2);
    }

    template <class A>
    void fill(A& a) {
        a.startDates.resize(3);
        a.fixingDates.resize(3);
        a.accrualTimes.resize(3);
        a.capRates.resize(3);
        a.floorRates.resize(3);
        a.gearings.resize(3);
        a.spreads.resize(3);
        a.nominals.resize(3);
    }

}

int main() {
    ReferenceWriter out("instruments/instrument_messages", QL_VERSION, "instrument_messages_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;
    const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
    const auto index = ext::make_shared<Euribor6M>(curve);
    const Schedule schedule(Date(20, October, 2015), Date(20, October, 2017), 6 * Months, TARGET(), Following,
                            Following, DateGeneration::Forward, false);
    const Leg leg = IborLeg(schedule, index).withNotionals(100.0);
    const std::vector<Rate> none, one(1, 0.03);

    json types;
    types["cap floor"] = {printed(CapFloor::Cap), printed(CapFloor::Floor), printed(CapFloor::Collar)};
    types["yoy cap floor"] = {printed(YoYInflationCapFloor::Cap), printed(YoYInflationCapFloor::Floor),
                              printed(YoYInflationCapFloor::Collar)};
    types["settlement"] = {printed(Settlement::Physical), printed(Settlement::Cash)};
    types["method"] = {printed(Settlement::PhysicalOTC), printed(Settlement::PhysicalCleared),
                       printed(Settlement::CollateralizedCashPrice), printed(Settlement::ParYieldCurve)};
    types["forward payoff"] = ForwardTypePayoff(Position::Long, 95.125).description();
    out.addCase("types", json::object(), types);

    json caps;
    caps["cap, no rates"] = refusal([&] { CapFloor(CapFloor::Cap, leg, none, one); });
    caps["floor, no rates"] = refusal([&] { CapFloor(CapFloor::Floor, leg, one, none); });
    caps["collar, no cap rates"] = refusal([&] { Collar(leg, none, one); });
    caps["collar, no floor rates"] = refusal([&] { Collar(leg, one, none); });
    caps["no strikes"] = refusal([&] { CapFloor(CapFloor::Cap, leg, none); });
    caps["collar, one list"] = refusal([&] { CapFloor(CapFloor::Collar, leg, one); });
    caps["optionlet"] = refusal([&] { Cap(leg, one).optionlet(4); });
    caps["no engine"] = refusal([&] { Floor(leg, one).NPV(); });
    caps["atm without engine"] =
        refusal([&] { ext::shared_ptr<CapFloor> c = MakeCapFloor(CapFloor::Cap, 2 * Years, index); });
    for (const std::string what : {"end dates", "accrual times", "cap rates", "floor rates", "gearings", "spreads",
                                   "nominals", "forwards"}) {
        CapFloor::arguments a;
        a.type = CapFloor::Collar;
        fill(a);
        a.endDates.resize(what == "end dates" ? 2 : 3);
        a.forwards.resize(what == "forwards" ? 2 : 3);
        cut(a, what);
        caps["arguments, " + what] = refusal([&] { a.validate(); });
    }
    out.addCase("cap floor", json::object(), caps);

    const auto engine = ext::make_shared<BlackCapFloorEngine>(curve, 0.2);
    const auto bachelier = ext::make_shared<BachelierCapFloorEngine>(curve, 0.01);
    json values;
    const std::vector<Rate> capRates = {0.021, 0.023}, floorRates = {0.018, 0.019};
    const std::vector<ext::shared_ptr<CapFloor> > instruments = {
        ext::make_shared<Cap>(leg, capRates), ext::make_shared<Floor>(leg, floorRates),
        ext::make_shared<Collar>(leg, capRates, floorRates),
        MakeCapFloor(CapFloor::Cap, 2 * Years, index).withPricingEngine(engine),
        MakeCapFloor(CapFloor::Floor, 2 * Years, index, Null<Rate>(), 3 * Months).withPricingEngine(bachelier)};
    for (const auto& i : instruments) {
        if (i->capRates().size() + i->floorRates().size() == 0)
            QL_FAIL("no rates");
        if (&i != &instruments[4])
            i->setPricingEngine(engine);
        values.push_back({{"type", printed(i->type())},
                          {"NPV", i->NPV()},
                          {"cap rates", i->capRates()},
                          {"floor rates", i->floorRates()},
                          {"atm rate", i->atmRate(**curve)},
                          {"optionlet", i->type() == CapFloor::Collar ? Real(i->optionlet(1)->capRates()[0]) : 0.0}});
    }
    const Volatility implied =
        instruments[1]->impliedVolatility(instruments[1]->NPV() * 1.2, curve, 0.2, 1.0e-10);
    const Volatility impliedNormal = instruments[1]->impliedVolatility(instruments[1]->NPV() * 1.2, curve, 0.005,
                                                                       1.0e-10, 100, 1.0e-7, 4.0, Normal);
    out.addCase("cap floor values", json::object(),
                {{"instruments", values}, {"implied", implied}, {"implied normal", impliedNormal}});

    json inflation;
    const auto rpi = ext::make_shared<UKRPI>();
    for (int i = 0; i < 40; ++i)
        rpi->addFixing(Date(1, January, 2013) + i * Months, 100.0 + 0.2 * i + 0.01 * i * i);
    const auto yoy = ext::make_shared<YoYInflationIndex>(rpi);
    const Schedule annual(Date(20, January, 2014), Date(20, January, 2017), 1 * Years, UnitedKingdom(), Unadjusted,
                          Unadjusted, DateGeneration::Forward, false);
    const Leg yoyLeg = yoyInflationLeg(annual, UnitedKingdom(), yoy, 3 * Months, CPI::Flat)
                           .withNotionals(1000.0)
                           .withPaymentDayCounter(Actual365Fixed());
    inflation["cap, no rates"] = refusal([&] { YoYInflationCapFloor(YoYInflationCapFloor::Cap, yoyLeg, none, one); });
    inflation["floor, no rates"] =
        refusal([&] { YoYInflationCapFloor(YoYInflationCapFloor::Floor, yoyLeg, one, none); });
    inflation["no strikes"] = refusal([&] { YoYInflationCapFloor(YoYInflationCapFloor::Cap, yoyLeg, none); });
    inflation["collar, one list"] = refusal([&] { YoYInflationCapFloor(YoYInflationCapFloor::Collar, yoyLeg, one); });
    inflation["optionlet"] = refusal([&] { YoYInflationCap(yoyLeg, one).optionlet(3); });
    for (const std::string what :
         {"pay dates", "accrual times", "cap rates", "floor rates", "gearings", "spreads", "nominals"}) {
        YoYInflationCapFloor::arguments a;
        a.type = YoYInflationCapFloor::Collar;
        fill(a);
        a.payDates.resize(what == "pay dates" ? 2 : 3);
        cut(a, what);
        inflation["arguments, " + what] = refusal([&] { a.validate(); });
    }
    out.addCase("yoy cap floor", json::object(), inflation);

    const auto makeSwap = [&](Swap::Type type) {
        return ext::make_shared<YearOnYearInflationSwap>(type, 1000.0, annual, 0.03, Actual365Fixed(), annual, yoy,
                                                         3 * Months, CPI::Flat, 0.001, Actual365Fixed(),
                                                         UnitedKingdom());
    };
    for (int k = 0; k < 4; ++k) {
        const auto e = ext::make_shared<YoYEngine>(k % 2 == 0 ? 0.0123 : Null<Rate>(),
                                                   k == 1 ? 0.0045 : Null<Rate>(), k != 3);
        const auto swap = makeSwap(k % 2 == 0 ? Swap::Payer : Swap::Receiver);
        swap->setPricingEngine(e);
        const auto value = [&](const std::function<Real()>& f) {
            try {
                return json(f());
            } catch (const std::exception& x) {
                return json(x.what());
            }
        };
        json expected = {{"NPV", swap->NPV()},
                         {"fair rate", value([&] { return swap->fairRate(); })},
                         {"fair spread", value([&] { return swap->fairSpread(); })},
                         {"fixed leg", swap->fixedLegNPV()},
                         {"yoy leg", swap->yoyLegNPV()},
                         {"start", swap->startDate().serialNumber()},
                         {"maturity", swap->maturityDate().serialNumber()}};
        const YearOnYearInflationSwap::arguments& a = e->seen;
        json seen = {{"nominal", a.nominal},           {"fixed coupons", a.fixedCoupons},
                     {"yoy times", a.yoyAccrualTimes}, {"yoy spreads", a.yoySpreads}};
        json coupons = json::array();
        for (Real c : a.yoyCoupons)
            coupons.push_back(c == Null<Real>() ? json("null") : json(c));
        seen["yoy coupons"] = coupons;
        seen["fixed dates"] = json::array({days(a.fixedResetDates), days(a.fixedPayDates)});
        seen["yoy dates"] = json::array({days(a.yoyResetDates), days(a.yoyPayDates), days(a.yoyFixingDates)});
        seen["payer"] = a.type == Swap::Payer;
        expected["arguments"] = seen;
        out.addCase("yoy swap/" + std::to_string(k), {{"case", k}}, expected);
    }

    json swaps;
    for (const std::string what : {"nominal", "fixed reset", "fixed coupons", "yoy reset", "yoy fixing", "yoy times",
                                   "yoy spreads", "yoy coupons", "payer"}) {
        const auto e = ext::make_shared<YoYEngine>(0.01, 0.01, true);
        const auto swap = makeSwap(Swap::Payer);
        swap->setPricingEngine(e);
        swap->NPV();
        YearOnYearInflationSwap::arguments a = e->seen;
        if (what == "nominal") a.nominal = Null<Real>();
        if (what == "fixed reset") a.fixedResetDates.pop_back();
        if (what == "fixed coupons") a.fixedCoupons.pop_back();
        if (what == "yoy reset") a.yoyResetDates.pop_back();
        if (what == "yoy fixing") a.yoyFixingDates.pop_back();
        if (what == "yoy times") a.yoyAccrualTimes.pop_back();
        if (what == "yoy spreads") a.yoySpreads.pop_back();
        if (what == "yoy coupons") a.yoyCoupons.pop_back();
        if (what == "payer") a.payer.pop_back();
        swaps[what] = refusal([&] { a.validate(); });
    }
    out.addCase("yoy swap arguments", json::object(), swaps);

    json forwards;
    {
        TestForward noCurveGiven(today + 2, today + 200, Handle<YieldTermStructure>());
        forwards["no curve"] = refusal([&] { noCurveGiven.NPV(); });
        TestForward f(today + 2, today + 200, curve);
        forwards["NPV"] = f.NPV();
        forwards["forward value"] = f.forwardValue();
        forwards["implied yield"] =
            f.impliedYield(100.0, f.forwardValue(), today + 2, Simple, Actual365Fixed()).rate();
        forwards["settlement"] = f.settlementDate().serialNumber();
        TestForward expired(today - 20, today - 10, curve);
        forwards["expired"] = expired.NPV();
        forwards["negative strike"] = refusal([&] { ForwardTypePayoff(Position::Long, -1.0); });
        Stock stock((Handle<Quote>()));
        forwards["stock"] = refusal([&] { stock.NPV(); });
    }
    out.addCase("forward", json::object(), forwards);
    out.write();
    return 0;
}
