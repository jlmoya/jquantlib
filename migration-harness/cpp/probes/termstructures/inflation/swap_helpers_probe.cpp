// migration-harness/cpp/probes/termstructures/inflation/swap_helpers_probe.cpp
// ZeroCouponInflationSwapHelper: dates, pillars, swap and implied quote on a given curve, before and after a move of
// the evaluation date, and the calls it refuses. Then the piecewise curves built from it and from
// YearOnYearInflationSwapHelper: how they start from their last solution after a change of a quote (visible in the
// curves with a low accuracy), skip expired helpers, take a base date from a function, and which helpers and dates they
// refuse.

#include <functional>
#include <ql/version.hpp>
#include <ql/cashflows/indexedcashflow.hpp>
#include <ql/indexes/inflation/ukrpi.hpp>
#include <ql/instruments/yearonyearinflationswap.hpp>
#include <ql/instruments/zerocouponinflationswap.hpp>
#include <ql/math/interpolations/cubicinterpolation.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/inflation/inflationhelpers.hpp>
#include <ql/termstructures/inflation/piecewiseyoyinflationcurve.hpp>
#include <ql/termstructures/inflation/piecewisezeroinflationcurve.hpp>
#include <ql/termstructures/inflation/seasonality.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/unitedkingdom.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    const Date today(13, August, 2007);
    const Date base(1, July, 2007);
    const Date y5(13, August, 2012);
    const DayCounter dc = Thirty360(Thirty360::BondBasis);

    using ZeroHelper = ZeroCouponInflationSwapHelper;
    using YoYHelper = YearOnYearInflationSwapHelper;

    json serials(const std::vector<Date>& dates) {
        json a = json::array();
        for (const auto& d : dates)
            a.push_back(d.serialNumber());
        return a;
    }

    // only a derived class can still make an interpolated index
    class InterpolatedYoY : public YoYInflationIndex {
      public:
        explicit InterpolatedYoY(const ext::shared_ptr<ZeroInflationIndex>& underlying) : YoYInflationIndex(underlying) {
            QL_DEPRECATED_DISABLE_WARNING
            interpolated_ = true;
            QL_DEPRECATED_ENABLE_WARNING
        }
    };

    json failure(const std::function<void()>& f) {
        try {
            f();
        } catch (std::exception& e) {
            return std::string(e.what());
        }
        return nullptr;
    }

    template <class H>
    void dates(json& e, const H& h) {
        e["earliest_date"] = h.earliestDate().serialNumber();
        e["latest_date"] = h.latestDate().serialNumber();
        e["latest_relevant_date"] = h.latestRelevantDate().serialNumber();
        e["maturity_date"] = h.maturityDate().serialNumber();
        e["pillar_date"] = h.pillarDate().serialNumber();
        e["implied_quote"] = h.impliedQuote();
    }

    json values(const ZeroHelper& h) {
        json e;
        dates(e, h);
        const auto swap = h.swap();
        const auto flow = ext::dynamic_pointer_cast<IndexedCashFlow>(swap->inflationLeg()[0]);
        e["start_date"] = swap->startDate().serialNumber();
        e["swap_maturity"] = swap->maturityDate().serialNumber();
        e["fixed_payment"] = swap->fixedLeg()[0]->date().serialNumber();
        e["inflation_payment"] = flow->date().serialNumber();
        e["base_date"] = flow->baseDate().serialNumber();
        e["fixing_date"] = flow->fixingDate().serialNumber();
        e["fixed_npv"] = swap->fixedLegNPV();
        e["inflation_npv"] = swap->inflationLegNPV();
        return e;
    }

    // dates, data and values of a curve in use
    template <class C>
    json state(const C& c, const std::vector<Date>& read, const std::function<Rate(const Date&)>& rate) {
        json e;
        e["base_date"] = c.baseDate().serialNumber();
        e["dates"] = serials(c.dates());
        e["times"] = c.times();
        e["data"] = c.data();
        e["max_date"] = c.maxDate().serialNumber();
        json rates = json::array();
        for (const auto& d : read)
            rates.push_back(rate(d));
        e["rates"] = rates;
        return e;
    }
}

int main() {
    ReferenceWriter out("termstructures/inflation/swap_helpers", QL_VERSION, "swap_helpers_probe");
    Settings::instance().evaluationDate() = today;
    const Calendar uk = UnitedKingdom();

    const std::vector<Real> levels = {189.9, 189.9, 189.6, 190.5, 191.6, 192.0, 192.2, 192.2, 192.6, 193.1, 193.3,
                                      193.6, 194.1, 193.4, 194.2, 195.0, 196.5, 197.7, 198.5, 198.5, 199.2, 200.1,
                                      200.4, 201.1, 202.7, 201.6, 203.1, 204.4, 205.4, 206.2, 207.3};
    auto rpi = ext::make_shared<UKRPI>();
    for (Size i = 0; i < levels.size(); ++i)
        rpi->addFixing(Date(1, January, 2005) + Period(Integer(i), Months), levels[i]);
    const auto handle = [](Rate q) { return Handle<Quote>(ext::make_shared<SimpleQuote>(q)); };
    const Handle<YieldTermStructure> nominal(ext::make_shared<FlatForward>(today, 0.05, Actual365Fixed()));

    const std::vector<Date> curveDates = {base, Date(1, July, 2008), Date(1, July, 2010), Date(1, July, 2017),
                                          Date(1, January, 2040)};
    const std::vector<Rate> curveRates = {0.045, 0.032, 0.024, 0.029, 0.034};
    auto curve = ext::make_shared<InterpolatedZeroInflationCurve<Linear>>(today, curveDates, curveRates, Monthly, dc);
    auto yoyCurve =
        ext::make_shared<InterpolatedYoYInflationCurve<Linear>>(today, curveDates, curveRates, Monthly, dc);
    out.addCase("fixings", json::object(), levels);
    out.addCase("curve_dates", json::object(), serials(curveDates));
    out.addCase("curve_rates", json::object(), curveRates);

    // the arguments of one zero-coupon helper
    struct Setup {
        Date maturity;
        CPI::InterpolationType interpolation = CPI::Flat;
        Date start = Date();
        Pillar::Choice pillar = Pillar::LastRelevantDate;
        Date customPillar = Date();
        Period lag = 3 * Months;
    };
    const auto make = [&](const Setup& s, Rate q = 0.03) {
        if (s.start == Date())
            return ext::make_shared<ZeroHelper>(handle(q), s.lag, s.maturity, uk, ModifiedFollowing, dc, rpi,
                                                s.interpolation, s.pillar, s.customPillar);
        return ext::make_shared<ZeroHelper>(handle(q), s.lag, s.start, s.maturity, uk, ModifiedFollowing, dc, rpi,
                                            s.interpolation, s.pillar, s.customPillar);
    };
    const Date late(25, August, 2012);
    QL_DEPRECATED_DISABLE_WARNING
    const CPI::InterpolationType asIndex = CPI::AsIndex;
    QL_DEPRECATED_ENABLE_WARNING
    std::vector<std::pair<std::string, Setup>> setups = {
        {"flat", {y5}},
        {"flat_saturday", {Date(13, August, 2016)}},
        {"as_index", {y5, asIndex}},
        {"linear", {y5, CPI::Linear}},
        {"linear_late", {late, CPI::Linear}},
        {"linear_late_start_early", {late, CPI::Linear, today}},
        {"linear_early_start_late", {y5, CPI::Linear, Date(25, August, 2007)}},
        {"flat_start_past", {Date(1, September, 2009), CPI::Flat, Date(1, September, 2006)}},
        {"flat_start_future", {Date(13, November, 2012), CPI::Flat, Date(13, November, 2007)}},
        {"linear_maturity_pillar", {y5, CPI::Linear, Date(), Pillar::MaturityDate}},
        {"linear_custom_pillar", {y5, CPI::Linear, Date(), Pillar::CustomDate, Date(20, May, 2012)}},
        {"flat_custom_pillar", {y5, CPI::Flat, Date(), Pillar::CustomDate, Date(20, May, 2002)}},
        {"linear_shortest_lag", {y5, CPI::Linear, Date(), Pillar::LastRelevantDate, Date(), 2 * Months}},
        {"flat_shortest_lag", {y5, CPI::Flat, Date(), Pillar::LastRelevantDate, Date(), 1 * Months}}};
    json helpers = json::object();
    for (const auto& s : setups) {
        const auto h = make(s.second);
        h->setTermStructure(curve.get());
        helpers[s.first] = values(*h);
    }
    QL_DEPRECATED_DISABLE_WARNING
    {
        ZeroHelper h(handle(0.03), 3 * Months, y5, uk, ModifiedFollowing, dc, rpi, CPI::Flat, nominal);
        h.setTermStructure(curve.get());
        helpers["flat_nominal"] = values(h);
    }
    // the helper works on a copy of the index, and a copy is never interpolated
    json interpolated;
    {
        auto index = ext::make_shared<InterpolatedYoY>(rpi);
        YoYHelper h(handle(0.03), 2 * Months, late, uk, ModifiedFollowing, dc, index, CPI::AsIndex, nominal);
        h.setTermStructure(yoyCurve.get());
        dates(interpolated, h);
    }
    QL_DEPRECATED_ENABLE_WARNING
    out.addCase("helpers", json::object(), helpers);
    out.addCase("yoy_interpolated_index", json::object(), interpolated);

    {
        json moved;
        const auto relative = make({y5});
        const auto fixed = make({y5, CPI::Flat, today});
        relative->setTermStructure(curve.get());
        fixed->setTermStructure(curve.get());
        const Date later(17, September, 2007);
        Settings::instance().evaluationDate() = later;
        moved["today"] = later.serialNumber();
        moved["relative"] = values(*relative);
        moved["fixed"] = values(*fixed);
        Settings::instance().evaluationDate() = today;
        out.addCase("moved", json::object(), moved);
    }

    {
        json e;
        e["custom_pillar_too_early"] = failure(
            [&] { make({y5, CPI::Linear, Date(), Pillar::CustomDate, Date(30, April, 2012)}); });
        e["custom_pillar_too_late"] = failure(
            [&] { make({y5, CPI::Linear, Date(), Pillar::CustomDate, Date(2, June, 2012)}); });
        e["linear_lag_too_short"] = failure(
            [&] { make({y5, CPI::Linear, Date(), Pillar::LastRelevantDate, Date(), 1 * Months}); });
        e["flat_lag_too_short"] = failure(
            [&] { make({y5, CPI::Flat, Date(), Pillar::LastRelevantDate, Date(), 2 * Weeks}); });
        e["no_curve"] = failure([&] { make({y5})->impliedQuote(); });
        e["null_curve"] = failure([&] { make({y5})->setTermStructure(nullptr); });
        out.addCase("errors", json::object(), e);
    }

    const std::vector<std::pair<Date, Rate>> data = {
        {Date(13, August, 2008), 0.0293}, {Date(13, August, 2009), 0.0295}, {Date(13, August, 2010), 0.02965},
        {Date(15, August, 2011), 0.0298}, {Date(13, August, 2012), 0.03},   {Date(13, August, 2014), 0.0306},
        {Date(13, August, 2017), 0.03175}, {Date(13, August, 2022), 0.03243}, {Date(13, August, 2037), 0.03396}};
    json quoteDates = json::array(), quoteRates = json::array();
    for (const auto& d : data) {
        quoteDates.push_back(d.first.serialNumber());
        quoteRates.push_back(d.second);
    }
    out.addCase("quote_dates", json::object(), quoteDates);
    out.addCase("quote_rates", json::object(), quoteRates);
    const std::vector<Date> read = {Date(1, July, 2007), Date(20, March, 2008), Date(5, December, 2010),
                                    Date(1, June, 2018), Date(30, April, 2037)};
    out.addCase("read_dates", json::object(), serials(read));

    // what is done with every curve: use it, move one quote, move it beyond the bounds that the last solution sets, and
    // back. Quotes are moved while the curve is not used.
    const std::vector<std::pair<std::string, std::vector<std::pair<Size, Rate>>>> steps = {
        {"first", {}}, {"small_move", {{4, 0.0325}}}, {"large_move", {{0, 0.12}, {6, 0.045}}},
        {"back", {{0, 0.0293}, {4, 0.03}, {6, 0.03175}}}};
    const auto play = [&](const std::vector<ext::shared_ptr<SimpleQuote>>& quotes,
                          const std::function<json()>& look) {
        json e;
        for (const auto& step : steps) {
            for (const auto& change : step.second)
                quotes[change.first]->setValue(change.second);
            try {
                e[step.first] = look();
            } catch (std::exception& error) {
                e[step.first]["error"] = std::string(error.what());
            }
        }
        return e;
    };
    const auto zeroHelpers = [&](std::vector<ext::shared_ptr<SimpleQuote>>& quotes, CPI::InterpolationType i,
                                 Pillar::Choice pillar = Pillar::LastRelevantDate) {
        std::vector<ext::shared_ptr<ZeroInflationTraits::helper>> h;
        for (const auto& d : data) {
            quotes.push_back(ext::make_shared<SimpleQuote>(d.second));
            h.push_back(ext::make_shared<ZeroHelper>(Handle<Quote>(quotes.back()), 3 * Months, d.first, uk,
                                                     ModifiedFollowing, dc, rpi, i, pillar));
        }
        return h;
    };
    const auto yoyHelpers = [&](std::vector<ext::shared_ptr<SimpleQuote>>& quotes, CPI::InterpolationType i) {
        auto index = ext::make_shared<YoYInflationIndex>(rpi);
        std::vector<ext::shared_ptr<YoYInflationTraits::helper>> h;
        for (const auto& d : data) {
            quotes.push_back(ext::make_shared<SimpleQuote>(d.second));
            h.push_back(ext::make_shared<YoYHelper>(Handle<Quote>(quotes.back()), 2 * Months, d.first, uk,
                                                    ModifiedFollowing, dc, index, i, nominal));
        }
        return h;
    };
    const std::vector<Real> factors = {1.003, 1.001, 0.999, 1.002, 1.0, 0.998, 0.997, 1.001, 1.0, 1.002, 0.999, 0.998};
    out.addCase("seasonality_factors", json::object(), factors);
    auto seasonality =
        ext::make_shared<MultiplicativePriceSeasonality>(Date(1, January, 2007), Monthly, factors);

    json zero = json::object(), yoy = json::object();
    const auto zeroCase = [&](const std::string& name, CPI::InterpolationType i, Pillar::Choice pillar, Real accuracy,
                              const ext::shared_ptr<Seasonality>& s, auto interpolator) {
        std::vector<ext::shared_ptr<SimpleQuote>> quotes;
        const auto h = zeroHelpers(quotes, i, pillar);
        PiecewiseZeroInflationCurve<decltype(interpolator)> c(today, base, Monthly, dc, h, s, accuracy, interpolator);
        zero[name] = play(quotes, [&] {
            json e = state(c, read, [&](const Date& d) { return c.zeroRate(d); });
            for (const auto& x : h)
                e["implied_quotes"].push_back(x->impliedQuote());
            return e;
        });
    };
    const auto yoyCase = [&](const std::string& name, CPI::InterpolationType i, Real accuracy,
                             const ext::shared_ptr<Seasonality>& s, auto interpolator) {
        std::vector<ext::shared_ptr<SimpleQuote>> quotes;
        const auto h = yoyHelpers(quotes, i);
        PiecewiseYoYInflationCurve<decltype(interpolator)> c(today, base, 0.0293, Monthly, dc, h, s, accuracy,
                                                             interpolator);
        yoy[name] = play(quotes, [&] {
            json e = state(c, read, [&](const Date& d) { return c.yoyRate(d); });
            for (const auto& x : h)
                e["implied_quotes"].push_back(x->impliedQuote());
            return e;
        });
    };
    const Pillar::Choice last = Pillar::LastRelevantDate, maturity = Pillar::MaturityDate;
    zeroCase("flat", CPI::Flat, last, 1e-14, {}, Linear());
    zeroCase("linear", CPI::Linear, last, 1e-14, {}, Linear());
    zeroCase("linear_maturity", CPI::Linear, maturity, 1e-14, {}, Linear());
    zeroCase("flat_coarse", CPI::Flat, last, 1e-3, {}, Linear());
    zeroCase("linear_coarse", CPI::Linear, last, 1e-3, {}, Linear());
    zeroCase("cubic", CPI::Flat, last, 1e-14, {}, Cubic());
    zeroCase("cubic_coarse", CPI::Linear, last, 1e-3, {}, Cubic());
    zeroCase("seasonal", CPI::Flat, last, 1e-14, seasonality, Linear());
    yoyCase("flat", CPI::Flat, 1e-12, {}, Linear());
    yoyCase("linear", CPI::Linear, 1e-12, {}, Linear());
    yoyCase("flat_coarse", CPI::Flat, 1e-3, {}, Linear());
    yoyCase("linear_coarse", CPI::Linear, 1e-3, {}, Linear());
    yoyCase("cubic", CPI::Flat, 1e-12, {}, Cubic());
    yoyCase("seasonal", CPI::Flat, 1e-12, seasonality, Linear());
    out.addCase("zero_curves", json::object(), zero);
    out.addCase("yoy_curves", json::object(), yoy);

    {
        // the function gives a new base date at every calculation, but the nodes are not placed again
        json e;
        std::vector<ext::shared_ptr<SimpleQuote>> quotes;
        const auto h = zeroHelpers(quotes, CPI::Flat);
        Date first = base;
        PiecewiseZeroInflationCurve<Linear> c(today, [&] { return first; }, Monthly, dc, h);
        const auto rate = [&](const Date& d) { return c.zeroRate(d); };
        e["first"] = state(c, read, rate);
        first = Date(1, June, 2007);
        e["not_recalculated"] = state(c, read, rate);
        quotes[4]->setValue(0.0325);
        e["recalculated"] = state(c, read, rate);
        out.addCase("base_date_function", json::object(), e);
    }

    {
        // helpers whose pillar is not after the base date are skipped
        json e;
        std::vector<ext::shared_ptr<SimpleQuote>> quotes;
        const Date start(1, September, 2006);
        auto h = zeroHelpers(quotes, CPI::Flat);
        h.push_back(make({Date(1, October, 2007), CPI::Flat, start}, 0.04));
        h.push_back(make({Date(1, September, 2007), CPI::Flat, start}, 0.05));
        PiecewiseZeroInflationCurve<Linear> c(today, base, Monthly, dc, h);
        e = state(c, read, [&](const Date& d) { return c.zeroRate(d); });
        PiecewiseZeroInflationCurve<Linear> none(
            today, base, Monthly, dc, std::vector<ext::shared_ptr<ZeroInflationTraits::helper>>(h.end() - 2, h.end()));
        e["all_expired"] = failure([&] { none.dates(); });
        out.addCase("expired", json::object(), e);
    }

    {
        json e;
        using Helpers = std::vector<ext::shared_ptr<ZeroInflationTraits::helper>>;
        const auto build = [&](const Helpers& h) {
            return failure([&] { PiecewiseZeroInflationCurve<Linear>(today, base, Monthly, dc, h).data(); });
        };
        e["no_helpers"] = build({});
        e["same_pillar"] = build({make({y5}), make({late})});
        e["same_latest_date"] =
            build({make({y5, CPI::Linear}), make({late, CPI::Linear, Date(), Pillar::CustomDate, Date(20, May, 2012)})});
        auto invalid = ext::make_shared<ZeroHelper>(Handle<Quote>(ext::make_shared<SimpleQuote>()), 3 * Months, y5, uk,
                                                    ModifiedFollowing, dc, rpi, CPI::Linear);
        e["invalid_quote"] = build({make({Date(13, August, 2008)}), invalid});
        e["not_bracketed"] = build({make({Date(13, August, 2008)}), make({y5, CPI::Linear}, 5.0)});
        out.addCase("refused", json::object(), e);
    }

    {
        // inflation curves start before their reference date
        json e;
        const auto look = [&](const std::string& name, const std::function<Rate()>& f) {
            try {
                e[name] = f();
            } catch (std::exception& error) {
                e[name] = std::string(error.what());
            }
        };
        for (const bool extrapolate : {false, true}) {
            const std::string x = extrapolate ? "_extrapolated" : "";
            const std::vector<std::pair<std::string, Date>> points = {{"before_base", Date(30, June, 2007)},
                                                                      {"base_period", Date(31, July, 2007)},
                                                                      {"last_period", Date(31, January, 2040)},
                                                                      {"past_end", Date(1, February, 2040)}};
            for (const auto& p : points) {
                look("zero_" + p.first + x, [&] { return curve->zeroRate(p.second, extrapolate); });
                look("yoy_" + p.first + x, [&] { return yoyCurve->yoyRate(p.second, extrapolate); });
            }
            const std::vector<std::pair<std::string, Time>> times = {
                {"time_before_base", -0.5}, {"time_before_reference", -0.0625}, {"time_inside", 5.25},
                {"time_past_end", 40.0}};
            for (const auto& p : times) {
                look("zero_" + p.first + x, [&] { return curve->zeroRate(p.second, extrapolate); });
                look("yoy_" + p.first + x, [&] { return yoyCurve->yoyRate(p.second, extrapolate); });
            }
        }
        look("zero_base_rate", [&] { return curve->baseRate(); });
        look("yoy_base_rate", [&] { return yoyCurve->baseRate(); });
        out.addCase("ranges", json::object(), e);
    }

    out.write();
    return 0;
}
