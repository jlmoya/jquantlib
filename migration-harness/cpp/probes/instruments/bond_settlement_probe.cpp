// migration-harness/cpp/probes/instruments/bond_settlement_probe.cpp
// Bonds around the dates that matter: evaluation, settlement, redemption and ex-coupon date, under every combination of
// the settings and of the engine's flag for flows on the settlement date.

#include <functional>
#include <map>
#include <ql/version.hpp>
#include <ql/cashflows/cashflows.hpp>
#include <ql/cashflows/couponpricer.hpp>
#include <ql/cashflows/fixedratecoupon.hpp>
#include <ql/cashflows/iborcoupon.hpp>
#include <ql/cashflows/simplecashflow.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/instruments/bond.hpp>
#include <ql/instruments/bonds/fixedratebond.hpp>
#include <ql/pricingengines/bond/bondfunctions.hpp>
#include <ql/pricingengines/bond/discountingbondengine.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/termstructures/yield/zerocurve.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/actualactual.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    json value(const std::function<Real()>& f) {
        try {
            return f();
        } catch (const std::exception&) {
            return "error";
        }
    }

    json serial(const std::function<Date()>& f) {
        try {
            return f().serialNumber();
        } catch (const std::exception&) {
            return "error";
        }
    }

    ext::shared_ptr<YieldTermStructure> curve(const Date& reference) {
        return ext::make_shared<ZeroCurve>(
            std::vector<Date>{reference, reference + 2 * Years, reference + 12 * Years},
            std::vector<Rate>{0.02, 0.035, 0.045}, Actual365Fixed());
    }

    // notional from 1000 to 200 in steps of 200 a year, a rate of its own for every coupon, three days ex-coupon
    ext::shared_ptr<Bond> amortizing(Natural settlementDays) {
        const Schedule schedule(Date(15, January, 2025), Date(15, January, 2030), 6 * Months, TARGET(), Unadjusted,
                                Unadjusted, DateGeneration::Backward, false);
        const Leg leg = FixedRateLeg(schedule)
                            .withNotionals({1000, 1000, 800, 800, 600, 600, 400, 400, 200, 200})
                            .withCouponRates({0.03, 0.031, 0.032, 0.033, 0.034, 0.035, 0.036, 0.037, 0.038, 0.039},
                                             Thirty360(Thirty360::BondBasis))
                            .withPaymentAdjustment(Following)
                            .withExCouponPeriod(3 * Days, TARGET(), Preceding);
        return ext::make_shared<Bond>(settlementDays, TARGET(), Date(10, January, 2025), leg);
    }

    ext::shared_ptr<Bond> bullet(Natural settlementDays) {
        const Schedule schedule(Date(15, January, 2025), Date(15, January, 2030), 1 * Years, TARGET(), Unadjusted,
                                Unadjusted, DateGeneration::Backward, false);
        return ext::make_shared<FixedRateBond>(settlementDays, 100.0, schedule, std::vector<Rate>{0.04},
                                               ActualActual(ActualActual::ISMA), Following, 101.0,
                                               Date(15, January, 2025));
    }

    void curveFunctions(json& e, const Leg& leg, const YieldTermStructure& c) {
        const std::vector<std::pair<std::string, ext::optional<bool>>> flags{
            {"unset", ext::nullopt}, {"true", true}, {"false", false}};
        const Date today = Settings::instance().evaluationDate(), later = today + 40;
        for (const auto& entry : flags) {
            const std::string s = "leg/" + entry.first + "/";
            const ext::optional<bool> flag = entry.second;
            e[s + "npv"] = CashFlows::npv(leg, c, flag);
            e[s + "bps"] = CashFlows::bps(leg, c, flag);
            const auto both = CashFlows::npvbps(leg, c, flag);
            e[s + "npvbps/npv"] = both.first;
            e[s + "npvbps/bps"] = both.second;
            e[s + "atmRate"] = value([&] { return CashFlows::atmRate(leg, c, flag); });
            e[s + "atmRate/0"] =
                value([&] { return CashFlows::atmRate(leg, c, flag, Date(), Date(), 0.0); });
            e[s + "npv/later"] = CashFlows::npv(leg, c, flag, later);
            e[s + "bps/later"] = CashFlows::bps(leg, c, flag, later);
            e[s + "atmRate/later"] = value([&] { return CashFlows::atmRate(leg, c, flag, later, later + 20, 700.0); });
            e[s + "isExpired"] = CashFlows::isExpired(leg, flag) ? 1.0 : 0.0;
            e[s + "nominal"] = CashFlows::nominal(leg, flag);
            e[s + "previousCouponRate"] = value([&] { return CashFlows::previousCouponRate(leg, flag); });
            e[s + "nextCouponRate"] = value([&] { return CashFlows::nextCouponRate(leg, flag); });
            e[s + "previousCashFlowAmount"] = CashFlows::previousCashFlowAmount(leg, flag);
            e[s + "nextCashFlowAmount"] = CashFlows::nextCashFlowAmount(leg, flag);
            e[s + "previousCashFlowDate"] = CashFlows::previousCashFlowDate(leg, flag).serialNumber();
            e[s + "nextCashFlowDate"] = CashFlows::nextCashFlowDate(leg, flag).serialNumber();
            e[s + "accrualStartDate"] = CashFlows::accrualStartDate(leg, flag).serialNumber();
            e[s + "accrualEndDate"] = CashFlows::accrualEndDate(leg, flag).serialNumber();
            e[s + "referencePeriodStart"] = CashFlows::referencePeriodStart(leg, flag).serialNumber();
            e[s + "referencePeriodEnd"] = CashFlows::referencePeriodEnd(leg, flag).serialNumber();
            e[s + "accrualPeriod"] = CashFlows::accrualPeriod(leg, flag);
            e[s + "accrualDays"] = CashFlows::accrualDays(leg, flag);
            e[s + "accruedPeriod"] = CashFlows::accruedPeriod(leg, flag);
            e[s + "accruedDays"] = CashFlows::accruedDays(leg, flag);
            e[s + "accruedAmount"] = CashFlows::accruedAmount(leg, flag);
        }
    }

    void bondFunctions(json& e, const std::string& s, const Bond& b, const ext::shared_ptr<YieldTermStructure>& c,
                       const Date& d) {
        const DayCounter dc = Actual365Fixed();
        const InterestRate y(0.045, dc, Compounded, Semiannual);
        e[s + "notional"] = b.notional(d);
        e[s + "isTradable"] = BondFunctions::isTradable(b, d) ? 1.0 : 0.0;
        e[s + "accruedAmount"] = b.accruedAmount(d);
        e[s + "nextCouponRate"] = value([&] { return b.nextCouponRate(d); });
        e[s + "previousCouponRate"] = value([&] { return b.previousCouponRate(d); });
        e[s + "nextCashFlowDate"] = serial([&] { return b.nextCashFlowDate(d); });
        e[s + "previousCashFlowDate"] = serial([&] { return b.previousCashFlowDate(d); });
        e[s + "nextCashFlowAmount"] = value([&] { return BondFunctions::nextCashFlowAmount(b, d); });
        e[s + "previousCashFlowAmount"] = value([&] { return BondFunctions::previousCashFlowAmount(b, d); });
        e[s + "accrualStartDate"] = serial([&] { return BondFunctions::accrualStartDate(b, d); });
        e[s + "accrualEndDate"] = serial([&] { return BondFunctions::accrualEndDate(b, d); });
        e[s + "referencePeriodStart"] = serial([&] { return BondFunctions::referencePeriodStart(b, d); });
        e[s + "referencePeriodEnd"] = serial([&] { return BondFunctions::referencePeriodEnd(b, d); });
        e[s + "accrualPeriod"] = value([&] { return BondFunctions::accrualPeriod(b, d); });
        e[s + "accrualDays"] = value([&] { return BondFunctions::accrualDays(b, d); });
        e[s + "accruedPeriod"] = value([&] { return BondFunctions::accruedPeriod(b, d); });
        e[s + "accruedDays"] = value([&] { return BondFunctions::accruedDays(b, d); });
        e[s + "curve/cleanPrice"] = value([&] { return BondFunctions::cleanPrice(b, *c, d); });
        e[s + "curve/dirtyPrice"] = value([&] { return BondFunctions::dirtyPrice(b, *c, d); });
        e[s + "curve/bps"] = value([&] { return BondFunctions::bps(b, *c, d); });
        e[s + "curve/atmRate"] = value([&] { return BondFunctions::atmRate(b, *c, d); });
        for (const Real p : {0.0, 98.0}) {
            const std::string n = p == 0.0 ? "0" : "98";
            e[s + "curve/atmRate/clean" + n] =
                value([&] { return BondFunctions::atmRate(b, *c, d, {p, Bond::Price::Clean}); });
            e[s + "curve/atmRate/dirty" + n] =
                value([&] { return BondFunctions::atmRate(b, *c, d, {p, Bond::Price::Dirty}); });
        }
        e[s + "yield/cleanPrice"] = value([&] { return b.cleanPrice(0.045, dc, Compounded, Semiannual, d); });
        e[s + "yield/dirtyPrice"] = value([&] { return b.dirtyPrice(0.045, dc, Compounded, Semiannual, d); });
        e[s + "yield/continuous"] = value([&] { return b.cleanPrice(0.045, dc, Continuous, Annual, d); });
        e[s + "yield/simple"] = value([&] { return b.cleanPrice(0.045, dc, Simple, Annual, d); });
        e[s + "yield/bps"] = value([&] { return BondFunctions::bps(b, y, d); });
        e[s + "yield/duration"] = value([&] { return BondFunctions::duration(b, y, Duration::Modified, d); });
        e[s + "yield/simpleDuration"] = value([&] { return BondFunctions::duration(b, y, Duration::Simple, d); });
        e[s + "yield/convexity"] = value([&] { return BondFunctions::convexity(b, y, d); });
        e[s + "yield/basisPointValue"] = value([&] { return BondFunctions::basisPointValue(b, y, d); });
        e[s + "yield/yieldValueBasisPoint"] = value([&] { return BondFunctions::yieldValueBasisPoint(b, y, d); });
        e[s + "yield/fromClean"] = value([&] {
            return b.yield({99.0, Bond::Price::Clean}, dc, Compounded, Semiannual, d, 1.0e-14, 100, 0.05);
        });
        e[s + "yield/fromDirty"] = value([&] {
            return b.yield({99.0, Bond::Price::Dirty}, dc, Compounded, Semiannual, d, 1.0e-14, 100, 0.03);
        });
        e[s + "spread/cleanPrice"] =
            value([&] { return BondFunctions::cleanPrice(b, c, 0.01, Compounded, Semiannual, d); });
        e[s + "spread/dirtyPrice"] =
            value([&] { return BondFunctions::dirtyPrice(b, c, 0.01, Compounded, Semiannual, d); });
        e[s + "spread/zSpread"] = value([&] {
            return BondFunctions::zSpread(b, {97.0, Bond::Price::Clean}, c, Compounded, Semiannual, d, 1.0e-14);
        });
    }
}

int main() {
    ReferenceWriter out("instruments/bond_settlement", QL_VERSION, "bond_settlement_probe");
    Settings& settings = Settings::instance();

    const std::map<std::string, std::function<ext::shared_ptr<Bond>(Natural)>> bonds{{"amortizing", amortizing},
                                                                                    {"bullet", bullet}};
    // between coupons; ex-coupon; two business days before and on a redemption; on and after the last payment
    const std::vector<Date> dates{Date(17, March, 2026),   Date(13, July, 2026),    Date(13, January, 2027),
                                  Date(15, January, 2027), Date(15, January, 2030), Date(16, January, 2030)};
    for (const auto& [name, make] : bonds)
        for (const Date& today : dates)
            for (const Natural days : {0, 2}) {
                settings.evaluationDate() = today;
                const auto b = make(days);
                const auto c = curve(today - 3);
                json e = json::object();
                bondFunctions(e, "", *b, c, Date());
                if (days == 2) {
                    bondFunctions(e, "later/", *b, c, today + 100);
                } else {
                    for (const bool reference : {false, true}) {
                        settings.includeReferenceDateEvents() = reference;
                        curveFunctions(e[reference ? "referenceDateEvents" : "default"], b->cashflows(), *c);
                    }
                    settings.includeReferenceDateEvents() = false;
                }
                for (const bool reference : {false, true})
                    for (const int todays : {-1, 0, 1})
                        for (const int flag : {-1, 0, 1}) {
                            settings.includeReferenceDateEvents() = reference;
                            settings.includeTodaysCashFlows() =
                                todays < 0 ? ext::optional<bool>() : ext::optional<bool>(todays == 1);
                            b->setPricingEngine(ext::make_shared<DiscountingBondEngine>(
                                Handle<YieldTermStructure>(c),
                                flag < 0 ? ext::optional<bool>() : ext::optional<bool>(flag == 1)));
                            const std::string s = std::string("engine/") + (reference ? "true" : "false") + "/" +
                                                  std::to_string(todays) + "/" + std::to_string(flag) + "/";
                            e[s + "isExpired"] = b->isExpired() ? 1.0 : 0.0;
                            e[s + "npv"] = b->NPV();
                            e[s + "settlementValue"] = b->settlementValue();
                            e[s + "dirtyPrice"] = b->dirtyPrice();
                            e[s + "cleanPrice"] = b->cleanPrice();
                            e[s + "yield"] = value([&] {
                                return b->yield(Actual365Fixed(), Compounded, Semiannual, 1.0e-14);
                            });
                        }
                settings.includeReferenceDateEvents() = false;
                settings.includeTodaysCashFlows() = ext::nullopt;
                out.addCase(name + "/" + std::to_string(today.serialNumber()) + "/" + std::to_string(days),
                            json{{"bond", name}, {"today", today.serialNumber()}, {"settlement_days", days}}, e);
            }

    // a bond follows the forecasts of its coupons, and refuses an issue date on or after the first payment
    settings.evaluationDate() = Date(17, March, 2026);
    const auto forward = ext::make_shared<SimpleQuote>(0.03);
    const auto index = ext::make_shared<Euribor6M>(Handle<YieldTermStructure>(ext::make_shared<FlatForward>(
        0, TARGET(), Handle<Quote>(forward), Actual365Fixed())));
    const Schedule schedule(Date(15, June, 2026), Date(15, June, 2029), 6 * Months, TARGET(), ModifiedFollowing,
                            ModifiedFollowing, DateGeneration::Backward, false);
    Leg leg = IborLeg(schedule, index).withNotionals(100.0);
    setCouponPricer(leg, ext::make_shared<BlackIborCouponPricer>());
    Bond floater(2, TARGET(), Date(), leg);
    floater.setPricingEngine(
        ext::make_shared<DiscountingBondEngine>(Handle<YieldTermStructure>(curve(Date(17, March, 2026)))));
    const Real before = floater.NPV();
    forward->setValue(0.04);
    out.addCase("floater", json::object(), json{{"before", before}, {"after", floater.NPV()}});

    json issue = json::object();
    for (const Integer shift : {-1, 0, 1})
        for (const bool old : {false, true})
            issue[std::string(old ? "old/" : "new/") + std::to_string(shift)] = value([&] {
                const Date d = leg.front()->date() + shift;
                if (old) {
                    Leg flows = leg;
                    flows.push_back(ext::make_shared<Redemption>(100.0, leg.back()->date()));
                    return Bond(2, TARGET(), 100.0, Date(), d, flows).notional(Date(1, July, 2026));
                }
                return Bond(2, TARGET(), d, leg).notional(Date(1, July, 2026));
            });
    out.addCase("issueDate", json::object(), issue);
    out.write();
}
