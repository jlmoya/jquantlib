// migration-harness/cpp/probes/termstructures/volatility/surface_inputs_probe.cpp
// What the cap/floor, variance and local-volatility surfaces refuse, and how those with a floating reference date
// follow the evaluation date and their quotes.

#include <ql/version.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/atmsmilesection.hpp>
#include <ql/termstructures/volatility/capfloor/capfloortermvolcurve.hpp>
#include <ql/termstructures/volatility/capfloor/capfloortermvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/blackvariancesurface.hpp>
#include <ql/termstructures/volatility/equityfx/fixedlocalvolsurface.hpp>
#include <ql/termstructures/volatility/equityfx/localvolsurface.hpp>
#include <ql/termstructures/volatility/flatsmilesection.hpp>
#include <ql/termstructures/volatility/swaption/swaptionvolmatrix.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <array>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {

    std::string error(const std::function<void()>& f) {
        try {
            f();
        } catch (const std::exception& e) {
            return e.what();
        }
        return "no error";
    }

    // reads the volatility as soon as it is told of a change
    struct Reader : Observer {
        std::function<Real()> read;
        json seen = json::array();
        void update() override { seen.push_back(read()); }
        json taken() {
            json s = seen;
            seen = json::array();
            return s;
        }
    };

    Matrix matrix(Size rows, Size columns) {
        Matrix m(rows, columns);
        for (Size i = 0; i < rows; ++i)
            for (Size j = 0; j < columns; ++j)
                m[i][j] = 0.20 + 0.01 * i * i - 0.005 * j;
        return m;
    }

    typedef std::vector<std::vector<Handle<Quote>>> Quotes;

    Quotes quotes(const Matrix& m) {
        Quotes q(m.rows());
        for (Size i = 0; i < m.rows(); ++i)
            for (Size j = 0; j < m.columns(); ++j)
                q[i].push_back(Handle<Quote>(ext::make_shared<SimpleQuote>(m[i][j])));
        return q;
    }

    json dates(const std::vector<Date>& v) {
        json a = json::array();
        for (const Date& d : v)
            a.push_back(d.serialNumber());
        return a;
    }

}

int main() {
    ReferenceWriter out("termstructures/volatility/surface_inputs", QL_VERSION, "surface_inputs_probe");
    const Date today(16, September, 2015), later(16, March, 2016);
    Settings::instance().evaluationDate() = today;
    const TARGET calendar;
    const Actual365Fixed dc;
    const std::vector<Period> tenors = {1 * Years, 2 * Years, 5 * Years, 7 * Years};
    const std::vector<Rate> strikes = {0.01, 0.02, 0.03, 0.05};

    const auto surface = [&](const std::vector<Period>& t, const std::vector<Rate>& k, const Matrix& m) {
        return error([&] { CapFloorTermVolSurface(today, calendar, Following, t, k, m, dc); });
    };
    const auto curve = [&](const std::vector<Period>& t, const std::vector<Volatility>& v) {
        return error([&] { CapFloorTermVolCurve(today, calendar, Following, t, v, dc); });
    };
    Quotes shortRow = quotes(matrix(4, 4));
    shortRow[2].pop_back();
    Quotes emptyQuote = quotes(matrix(4, 4));
    emptyQuote[1][1] = Handle<Quote>();
    out.addCase("cap/floor surface", json::object(),
                {{"no tenors", surface({}, strikes, Matrix(0, 4))},
                 {"rows", surface(tenors, strikes, matrix(3, 4))},
                 {"negative tenor", surface({-1 * Years, 2 * Years, 5 * Years, 7 * Years}, strikes, matrix(4, 4))},
                 {"no first tenor", surface({0 * Days, 2 * Years, 5 * Years, 7 * Years}, strikes, matrix(4, 4))},
                 {"tenors", surface({1 * Years, 5 * Years, 5 * Years, 7 * Years}, strikes, matrix(4, 4))},
                 {"columns", surface(tenors, strikes, matrix(4, 3))},
                 {"strikes", surface(tenors, {0.01, 0.02, 0.02, 0.05}, matrix(4, 4))},
                 {"short row", error([&] {
                      CapFloorTermVolSurface(today, calendar, Following, tenors, strikes, shortRow, dc);
                  })},
                 {"empty quote", error([&] {
                      CapFloorTermVolSurface(today, calendar, Following, tenors, strikes, emptyQuote, dc);
                  })}});
    out.addCase("cap/floor curve", json::object(),
                {{"no tenors", curve({}, {})},
                 {"volatilities", curve(tenors, {0.2, 0.3})},
                 {"negative tenor", curve({-1 * Years, 2 * Years}, {0.2, 0.3})},
                 {"no first tenor", curve({0 * Days, 2 * Years}, {0.2, 0.3})},
                 {"tenors", curve({1 * Years, 5 * Years, 5 * Years, 7 * Years}, {0.2, 0.3, 0.4, 0.5})}});

    const std::vector<Date> expiries = {today + 100, today + 200, today + 400};
    const auto variance = [&](const std::vector<Date>& d, const Matrix& m) {
        return error([&] { BlackVarianceSurface(today, calendar, d, strikes, m, dc); });
    };
    out.addCase("variance surface", json::object(),
                {{"columns", variance(expiries, matrix(4, 2))},
                 {"rows", variance(expiries, matrix(3, 3))},
                 {"early", variance({today - 1, today + 200, today + 400}, matrix(4, 3))},
                 {"twice", variance({today + 100, today + 100, today + 400}, matrix(4, 3))},
                 {"calendar", BlackVarianceSurface(today, calendar, expiries, strikes, matrix(4, 3), dc)
                                  .calendar()
                                  .name()}});
    const auto local = [&](const std::vector<Date>& d, const std::vector<Real>& k, const Matrix& m) {
        return error([&] { FixedLocalVolSurface(today, d, k, ext::make_shared<Matrix>(m), dc); });
    };
    const auto timed = [&](const std::vector<Time>& t, Size n) {
        return error([&] {
            const std::vector<ext::shared_ptr<std::vector<Real>>> k(n, ext::make_shared<std::vector<Real>>(strikes));
            FixedLocalVolSurface(today, t, k, ext::make_shared<Matrix>(matrix(4, 3)), dc);
        });
    };
    out.addCase("local-volatility surface", json::object(),
                {{"columns", local(expiries, strikes, matrix(4, 2))},
                 {"rows", local(expiries, strikes, matrix(3, 3))},
                 {"early", local({today - 1, today + 200, today + 400}, strikes, matrix(4, 3))},
                 {"twice", local({today + 100, today + 100, today + 400}, strikes, matrix(4, 3))},
                 {"strikes", local(expiries, {0.01, 0.03, 0.02, 0.05}, matrix(4, 3))},
                 {"negative time", timed({-0.1, 0.5, 1.0}, 3)},
                 {"strikes for each time", timed({0.1, 0.5, 1.0}, 2)}});

    // outside of the strikes and between the times, with the constructors that leave the extrapolations out
    const auto outside = [&](const FixedLocalVolSurface& s) {
        json v = json::array();
        for (const Time t : {0.1, 0.4, 0.9})
            for (const Real k : {0.005, 0.025, 0.08})
                v.push_back(s.localVol(t, k, true));
        return v;
    };
    const auto interpolator = FixedLocalVolSurface::InterpolatorDefaultExtrapolation;
    const auto surfaces = [&](const auto& t, const auto& k) {
        const auto m = ext::make_shared<Matrix>(matrix(4, 3));
        return json{{"both constant", outside(FixedLocalVolSurface(today, t, k, m, dc))},
                    {"upper constant", outside(FixedLocalVolSurface(today, t, k, m, dc, interpolator))},
                    {"none constant", outside(FixedLocalVolSurface(today, t, k, m, dc, interpolator, interpolator))}};
    };
    const std::vector<Time> times = {0.2, 0.5, 1.0};
    out.addCase("extrapolation/dates", json::object(), surfaces(expiries, strikes));
    out.addCase("extrapolation/times", json::object(), surfaces(times, strikes));
    out.addCase("extrapolation/strikes for each time", json::object(),
                surfaces(times, std::vector<ext::shared_ptr<std::vector<Real>>>(
                                    3, ext::make_shared<std::vector<Real>>(strikes))));

    // times a few epsilons before the middle of two days
    for (const Size days : {38, 1186}) {
        for (const Real epsilons : {-600.0, -300.0, -100.0, 100.0}) {
            const Time t = (days + 0.5) / 365.0 + epsilons * QL_EPSILON;
            const std::vector<Time> last = {0.01, 0.02, t};
            const auto m = ext::make_shared<Matrix>(matrix(4, 3));
            out.addCase("last date/" + std::to_string(days) + "/" + std::to_string(int(epsilons)), {{"time", t}},
                        {{"times", FixedLocalVolSurface(today, last, strikes, m, dc).maxDate().serialNumber()},
                         {"strikes for each time",
                          FixedLocalVolSurface(today, last,
                                               std::vector<ext::shared_ptr<std::vector<Real>>>(
                                                   3, ext::make_shared<std::vector<Real>>(strikes)),
                                               m, dc)
                              .maxDate()
                              .serialNumber()}});
        }
    }

    // the local volatility of a variance that decreases, and of one with a corner that points upwards
    const std::vector<Real> levels = {80.0, 100.0, 120.0};
    const auto localVolatility = [&](const std::array<Volatility, 3>& row, const std::array<Volatility, 3>& corner,
                                     Time t, Real level) -> json {
        Matrix m(3, 3);
        for (Size i = 0; i < 3; ++i)
            for (Size j = 0; j < 3; ++j)
                m[i][j] = row[j] + corner[i];
        const LocalVolSurface s(
            Handle<BlackVolTermStructure>(ext::make_shared<BlackVarianceSurface>(today, calendar, expiries, levels, m, dc)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.03, dc)),
            Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.01, dc)), 100.0);
        try {
            return s.localVol(t, level, true);
        } catch (const std::exception& e) {
            return e.what();
        }
    };
    const std::array<Volatility, 3> smooth = {0.0, 0.0, 0.0}, corner = {0.0, 0.1, 0.0};
    out.addCase("local volatility of a variance", json::object(),
                {{"regular", localVolatility({0.2, 0.21, 0.22}, smooth, 0.4, 95.0)},
                 {"at time zero", localVolatility({0.2, 0.21, 0.22}, smooth, 0.0, 95.0)},
                 {"decreasing", localVolatility({0.3, 0.1, 0.05}, smooth, 0.4, 95.0)},
                 {"decreasing from a corner", localVolatility({0.2, 0.1, 0.22}, smooth, 200.0 / 365.0, 105.5)},
                 {"decreasing after a corner", localVolatility({0.2, 0.3, 0.1}, smooth, 200.0 / 365.0, 105.5)},
                 {"upwards corner", localVolatility({0.2, 0.21, 0.22}, corner, 0.4, 100.0)},
                 {"upwards corner later", localVolatility({0.2, 0.21, 0.22}, corner, 1.0, 100.0)}});

    const auto flat = ext::make_shared<FlatSmileSection>(1.0, 0.2, dc, 0.03);
    out.addCase("missing level", json::object(),
                {{"none", AtmSmileSection(flat, Null<Real>()).atmLevel()}, {"given", AtmSmileSection(flat, 0.04).atmLevel()}});

    // a reader that asks at once sees the old value and then the new one
    const auto follow = [&](const std::string& name, const ext::shared_ptr<TermStructure>& ts, const auto& vol,
                            const auto& optionDates, const auto& optionTimes, const ext::shared_ptr<SimpleQuote>& q) {
        Settings::instance().evaluationDate() = today;
        json r;
        const auto state = [&] {
            return json{{"dates", dates(optionDates())}, {"times", optionTimes()}, {"volatility", vol()},
                        {"max date", ts->maxDate().serialNumber()}};
        };
        r["first"] = state();
        Reader reader;
        reader.read = vol;
        reader.registerWith(ts);
        Settings::instance().evaluationDate() = later;
        r["told of the date"] = reader.taken();
        r["later"] = state();
        q->setValue(0.5);
        r["told of the quote"] = reader.taken();
        r["quote"] = state();
        Settings::instance().evaluationDate() = today;
        r["told of the way back"] = reader.taken();
        r["back"] = state();
        out.addCase(name, json::object(), r);
    };
    {
        const Quotes q = quotes(matrix(4, 4));
        const auto s = ext::make_shared<CapFloorTermVolSurface>(0, calendar, Following, tenors, strikes, q, dc);
        follow("moving cap/floor surface", s, [&] { return s->volatility(3.3, 0.025); },
               [&] { return s->optionDates(); }, [&] { return s->optionTimes(); },
               ext::dynamic_pointer_cast<SimpleQuote>(*q[1][1]));
    }
    {
        const Quotes q = quotes(matrix(4, 4));
        std::vector<Handle<Quote>> v;
        for (const auto& row : q)
            v.push_back(row[0]);
        const auto c = ext::make_shared<CapFloorTermVolCurve>(0, calendar, Following, tenors, v, dc);
        follow("moving cap/floor curve", c, [&] { return c->volatility(3.3, 0.025); },
               [&] { return c->optionDates(); }, [&] { return c->optionTimes(); },
               ext::dynamic_pointer_cast<SimpleQuote>(*q[1][0]));
    }
    {
        const Quotes q = quotes(matrix(4, 4));
        const std::vector<Period> swaps = {1 * Years, 2 * Years, 5 * Years, 10 * Years};
        const auto m = ext::make_shared<SwaptionVolatilityMatrix>(calendar, Following, tenors, swaps, q, dc);
        follow("moving swaption matrix", m, [&] { return m->volatility(3.3, 3.0, 0.025); },
               [&] { return m->optionDates(); }, [&] { return m->optionTimes(); },
               ext::dynamic_pointer_cast<SimpleQuote>(*q[1][1]));
    }

    out.write();
    return 0;
}
