// migration-harness/cpp/probes/experimental/volatility/zabr_cube_probe.cpp
// ZABR volatility cube for swaptions on the market of test-suite/swaptionvolatilitycube.cpp: kernels, interpolation of
// the parameters, normal and shifted at-the-money volatilities, new calibration of one swap tenor and the errors.

#include "../../common.hpp"
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/swaption/swaptionvolmatrix.hpp>
#include <ql/termstructures/volatility/swaption/zabrswaptionvolatilitycube.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/nullcalendar.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/version.hpp>
#include <functional>

using namespace QuantLib;
using jqml_harness::json;

namespace {

    typedef std::vector<std::vector<Handle<Quote> > > Quotes;

    json result(const std::function<json()>& f) {
        try {
            return f();
        } catch (const std::exception& e) {
            return e.what();
        }
    }

    json rows(const Matrix& m) {
        json r = json::array();
        for (Size i = 0; i < m.rows(); ++i)
            r.push_back(std::vector<Real>(m.row_begin(i), m.row_end(i)));
        return r;
    }

    Quotes quotes(const std::vector<std::vector<Real> >& x) {
        Quotes q(x.size());
        for (Size i = 0; i < x.size(); ++i)
            for (Real v : x[i])
                q[i].emplace_back(ext::make_shared<SimpleQuote>(v));
        return q;
    }

    const std::vector<std::vector<Real> > atmVols{
        {0.1300, 0.1560, 0.1390, 0.1220}, {0.1440, 0.1580, 0.1460, 0.1260}, {0.1600, 0.1590, 0.1470, 0.1290},
        {0.1640, 0.1470, 0.1370, 0.1220}, {0.1400, 0.1300, 0.1250, 0.1100}, {0.1130, 0.1090, 0.1070, 0.0930}};
    const std::vector<std::vector<Real> > volSpreads{
        {0.0599, 0.0049, 0.0000, -0.0001, 0.0127},  {0.0729, 0.0086, 0.0000, -0.0024, 0.0098},
        {0.0738, 0.0102, 0.0000, -0.0039, 0.0065},  {0.0465, 0.0063, 0.0000, -0.0032, -0.0010},
        {0.0558, 0.0084, 0.0000, -0.0050, -0.0057}, {0.0576, 0.0083, 0.0000, -0.0043, -0.0014},
        {0.0437, 0.0059, 0.0000, -0.0030, -0.0006}, {0.0533, 0.0078, 0.0000, -0.0045, -0.0046},
        {0.0545, 0.0079, 0.0000, -0.0042, -0.0020}};

    struct Market {
        std::vector<Period> cubeOptions{1 * Years, 10 * Years, 30 * Years};
        std::vector<Period> cubeSwaps{2 * Years, 10 * Years, 30 * Years};
        std::vector<Spread> strikeSpreads{-0.020, -0.005, 0.000, 0.005, 0.020};
        VolatilityType type = ShiftedLognormal;
        Real shift = 0.0;
        bool atmCalibrated = true;
        bool fixed = true;
        Size flags = 5;
        bool useMaxError = false;
        bool backwardFlat = false;
        Real maxErrorTolerance = 1.0;
        ext::shared_ptr<EndCriteria> endCriteria;

        template <class Kernel>
        ext::shared_ptr<XabrSwaptionVolatilityCube<SwaptionVolCubeZabrModel<Kernel> > > cube() const {
            const Handle<SwaptionVolatilityStructure> atm(ext::make_shared<SwaptionVolatilityMatrix>(
                TARGET(), ModifiedFollowing,
                std::vector<Period>{1 * Months, 6 * Months, 1 * Years, 5 * Years, 10 * Years, 30 * Years},
                std::vector<Period>{1 * Years, 5 * Years, 10 * Years, 30 * Years}, quotes(atmVols), Actual365Fixed(),
                false, type,
                shift == 0.0 ? std::vector<std::vector<Real> >()
                             : std::vector<std::vector<Real> >(6, std::vector<Real>(4, shift))));
            const Handle<YieldTermStructure> curve(
                ext::make_shared<FlatForward>(0, NullCalendar(), 0.05, Actual365Fixed()));
            // the guess of each node is different, so that the interpolation of the parameters shows
            std::vector<std::vector<Real> > guess;
            for (Size i = 0; i < 9; ++i)
                guess.push_back({type == Normal ? 0.02 : 0.035 - 0.001 * i, 0.5 + 0.01 * i, 0.4 - 0.02 * i, -0.02 * i,
                                 1.0 - 0.03 * i});
            std::vector<bool> isFixed(flags, fixed);
            isFixed[1] = true;
            if (flags > 4)
                isFixed[4] = true;
            return ext::make_shared<XabrSwaptionVolatilityCube<SwaptionVolCubeZabrModel<Kernel> > >(
                atm, cubeOptions, cubeSwaps, strikeSpreads, quotes(volSpreads),
                ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve),
                ext::make_shared<EuriborSwapIsdaFixA>(1 * Years, curve), false, quotes(guess), isFixed, atmCalibrated,
                endCriteria, maxErrorTolerance, ext::shared_ptr<OptimizationMethod>(), Null<Real>(), useMaxError, 50,
                backwardFlat);
        }
    };

    template <class C>
    json volatilities(const C& cube) {
        json r = json::array();
        for (Time t : {0.05, 1.0, 1.5, 3.0, 7.0, 10.2, 25.0})
            for (Time l : {1.0, 2.0, 4.0, 10.0, 20.0})
                for (Rate k : {0.025, 0.045, 0.05, 0.08})
                    r.push_back(result([&] { return cube->volatility(t, l, k, true); }));
        return r;
    }

    template <class Kernel>
    json cube(const Market& m) {
        const auto c = m.cube<Kernel>();
        json r{{"sparse", result([&] { return rows(c->sparseSabrParameters()); })},
               {"volatility", volatilities(c)}};
        if (m.atmCalibrated) {
            r["dense"] = result([&] { return rows(c->denseSabrParameters()); });
            r["atmCalibrated"] = result([&] { return rows(c->volCubeAtmCalibrated()); });
        }
        return r;
    }

}

int main() {
    Settings::instance().evaluationDate() = Date(16, September, 2015);
    jqml_harness::ReferenceWriter out("experimental/volatility/zabr_cube", QL_VERSION, "zabr_cube_probe");
    const json none = json::object();
    Market m;
    out.addCase("lognormal kernel", none, cube<ZabrShortMaturityLognormal>(m));
    out.addCase("normal kernel", none, cube<ZabrShortMaturityNormal>(m));
    m.atmCalibrated = false;
    m.backwardFlat = true;
    out.addCase("backward flat", none, cube<ZabrShortMaturityLognormal>(m));
    m.backwardFlat = false;
    out.addCase("sparse parameters only", none, cube<ZabrShortMaturityLognormal>(m));
    m.shift = 0.02;
    out.addCase("shifted, sparse parameters only", none, cube<ZabrShortMaturityLognormal>(m));
    m.atmCalibrated = true;
    out.addCase("shifted", none, cube<ZabrShortMaturityLognormal>(m));
    m.shift = 0.0;
    m.type = Normal;
    out.addCase("normal volatilities", none, cube<ZabrShortMaturityNormal>(m));
    m.type = ShiftedLognormal;
    m.cubeSwaps[1] = 120 * Months;
    out.addCase("swap tenor in months", none, cube<ZabrShortMaturityLognormal>(m));
    m.cubeSwaps[1] = 10 * Years;
    m.cubeOptions[2] = 40 * Years;
    out.addCase("option tenor after the last volatility", none, cube<ZabrShortMaturityLognormal>(m));
    m.cubeOptions[2] = 30 * Years;
    m.fixed = false;
    json calibrated = cube<ZabrShortMaturityLognormal>(m);
    // the largest error of a fit changes by 7e-7 of itself for a change of the rate by one unit in the last place
    calibrated.erase("dense");
    out.addCase("calibrated", none, calibrated);
    m.fixed = true;
    m.maxErrorTolerance = 1e-5;
    out.addCase("tolerance exceeded", none, cube<ZabrShortMaturityLognormal>(m));
    m.useMaxError = true;
    out.addCase("maximum error exceeded", none, cube<ZabrShortMaturityLognormal>(m));
    m.useMaxError = false;
    m.maxErrorTolerance = 1.0;
    m.flags = 4;
    out.addCase("four fixed flags", none, cube<ZabrShortMaturityLognormal>(m));
    m.flags = 5;

    for (bool atm : {true, false}) {
        m.atmCalibrated = atm;
        const auto c = m.cube<ZabrShortMaturityLognormal>();
        json r;
        r["notFound"] = result([&]() -> json { c->recalibration(0.6, 5 * Years); return nullptr; });
        c->sparseSabrParameters();
        r["wrongSize"] =
            result([&]() -> json { c->recalibration(std::vector<Real>{0.6, 0.7}, 10 * Years); return nullptr; });
        r["wrongLengths"] = result([&]() -> json {
            c->recalibration(std::vector<Period>{1 * Years}, std::vector<Real>{0.6, 0.7}, 10 * Years);
            return nullptr;
        });
        c->recalibration(0.6, 10 * Years);
        r["one"] = {{"sparse", rows(c->sparseSabrParameters())}, {"volatility", volatilities(c)}};
        c->recalibration(std::vector<Real>{0.55, 0.6, 0.65}, 2 * Years);
        r["several"] = {{"sparse", rows(c->sparseSabrParameters())}, {"volatility", volatilities(c)}};
        c->recalibration(std::vector<Period>{2 * Years, 20 * Years}, std::vector<Real>{0.5, 0.7}, 30 * Years);
        r["interpolated"] = {{"sparse", rows(c->sparseSabrParameters())}, {"volatility", volatilities(c)}};
        c->updateAfterRecalibration();
        r["updated"] = {{"sparse", rows(c->sparseSabrParameters())}, {"volatility", volatilities(c)}};
        c->update();
        r["again"] = {{"sparse", rows(c->sparseSabrParameters())}, {"volatility", volatilities(c)}};
        out.addCase(atm ? "recalibration" : "recalibration, sparse parameters only", none, r);
    }
    {
        m.atmCalibrated = false;
        const auto c = m.cube<ZabrShortMaturityLognormal>();
        c->sparseSabrParameters();
        json r;
        m.maxErrorTolerance = 0.05;
        const auto strict = m.cube<ZabrShortMaturityLognormal>();
        r["before"] = result([&] { strict->sparseSabrParameters(); return nullptr; });
        r["section"] = result([&]() -> json { strict->recalibration(0.9, 10 * Years); return nullptr; });
        m.useMaxError = true;
        const auto strictMax = m.cube<ZabrShortMaturityLognormal>();
        r["beforeMax"] = result([&] { strictMax->sparseSabrParameters(); return nullptr; });
        r["sectionMax"] = result([&]() -> json { strictMax->recalibration(0.9, 10 * Years); return nullptr; });
        out.addCase("section errors", none, r);
    }
    out.write();
    return 0;
}
