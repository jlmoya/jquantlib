// migration-harness/cpp/probes/termstructures/volatility/xabr_swaption_cubes_probe.cpp
// The SABR and ZABR swaption cubes: what they interpolate, keep and refuse. Most cubes have fixed parameters, so that
// no optimizer stands between the input and the result.

#include <ql/version.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/math/optimization/endcriteria.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/settings.hpp>
#include <ql/termstructures/volatility/swaption/interpolatedswaptionvolatilitycube.hpp>
#include <ql/termstructures/volatility/swaption/sabrswaptionvolatilitycube.hpp>
#include <ql/termstructures/volatility/swaption/swaptionvolmatrix.hpp>
#include <ql/termstructures/volatility/swaption/zabrswaptionvolatilitycube.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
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

    json rows(const Matrix& m) {
        json r = json::array();
        for (Size i = 0; i < m.rows(); ++i)
            for (Size j = 0; j < m.columns(); ++j)
                r.push_back(m[i][j]);
        return r;
    }

    std::vector<std::vector<Handle<Quote> > > handles(const std::vector<std::vector<ext::shared_ptr<SimpleQuote> > >& q) {
        std::vector<std::vector<Handle<Quote> > > r;
        for (const auto& row : q) {
            r.emplace_back();
            for (const auto& x : row)
                r.back().emplace_back(x);
        }
        return r;
    }

    struct Market {
        std::vector<Period> optionTenors = {1 * Years, 3 * Years, 7 * Years};
        std::vector<Period> swapTenors = {12 * Months, 5 * Years, 10 * Years};
        std::vector<Spread> strikes = {-0.02, -0.01, 0.0, 0.005, 0.02};
        std::vector<std::vector<ext::shared_ptr<SimpleQuote> > > spreads, guess;
        ext::shared_ptr<SwaptionVolatilityMatrix> atm;
        ext::shared_ptr<SwapIndex> longIndex, shortIndex;
        Real tolerance = 1.0;
        std::vector<bool> fixed;
        bool atmCalibrated = false, backwardFlat = false, maxError = false;
        ext::shared_ptr<EndCriteria> endCriteria;

        explicit Market(Size parameters, VolatilityType type = ShiftedLognormal, Real shift = 0.0)
        : fixed(parameters, true) {
            const Handle<YieldTermStructure> curve(ext::make_shared<FlatForward>(0, TARGET(), 0.035, Actual365Fixed()));
            longIndex = ext::make_shared<EuriborSwapIsdaFixA>(2 * Years, curve);
            shortIndex = ext::make_shared<EuriborSwapIsdaFixA>(1 * Years, curve);
            const Real scale = type == Normal ? 0.035 : 1.0;
            Matrix vols(4, 4), shifts(4, 4, shift);
            for (Size i = 0; i < 4; ++i)
                for (Size j = 0; j < 4; ++j)
                    vols[i][j] = scale * (0.2 - 0.01 * i - 0.007 * j + 0.0015 * i * j);
            atm = ext::make_shared<SwaptionVolatilityMatrix>(
                TARGET(), Following, std::vector<Period>{1 * Years, 2 * Years, 4 * Years, 7 * Years},
                std::vector<Period>{1 * Years, 2 * Years, 5 * Years, 10 * Years}, vols, Actual365Fixed(), false, type,
                shifts);
            for (Size i = 0; i < 9; ++i) {
                spreads.emplace_back();
                for (Real s : {0.06, 0.02, 0.0, -0.002, 0.011})
                    spreads.back().push_back(ext::make_shared<SimpleQuote>(scale * s * (1.0 - 0.05 * i)));
                guess.emplace_back();
                const std::vector<Real> p = {0.04 + 0.002 * i, 0.5 + 0.02 * i, 0.4 - 0.01 * i, -0.2 + 0.03 * i,
                                             0.8 + 0.05 * i};
                for (Size k = 0; k < parameters; ++k)
                    guess.back().push_back(ext::make_shared<SimpleQuote>(p[k]));
            }
        }

        template <class Cube>
        ext::shared_ptr<Cube> cube(bool vegaWeighted = false) const {
            return ext::make_shared<Cube>(Handle<SwaptionVolatilityStructure>(atm), optionTenors, swapTenors, strikes,
                                          handles(spreads), longIndex, shortIndex, vegaWeighted, handles(guess), fixed,
                                          atmCalibrated, endCriteria, tolerance,
                                          ext::shared_ptr<OptimizationMethod>(), Null<Real>(), maxError, 50,
                                          backwardFlat);
        }
    };

    template <class Cube>
    json volatilities(const ext::shared_ptr<Cube>& cube) {
        json r = json::array();
        for (Time t : {0.5, 1.7, 5.0, 9.0})
            for (Time length : {0.5, 1.0, 3.0, 12.0})
                for (Rate k : {0.02, 0.05})
                    r.push_back(cube->volatility(t, length, k, true));
        return r;
    }

    template <class Cube>
    json described(const ext::shared_ptr<Cube>& cube, bool dense) {
        json e;
        e["sparse"] = rows(cube->sparseSabrParameters());
        if (dense) {
            e["dense"] = rows(cube->denseSabrParameters());
            e["atm calibrated"] = rows(cube->volCubeAtmCalibrated());
        }
        e["market"] = rows(cube->marketVolCube());
        e["volatilities"] = volatilities(cube);
        return e;
    }

    template <class Cube>
    void cubes(ReferenceWriter& out, const std::string& name, Size parameters, VolatilityType type = ShiftedLognormal) {
        for (bool atmCalibrated : {false, true})
            for (bool backwardFlat : {false, true}) {
                Market m(parameters, type);
                m.atmCalibrated = atmCalibrated;
                m.backwardFlat = backwardFlat;
                out.addCase(name + (atmCalibrated ? ", atm calibrated" : "") + (backwardFlat ? ", backward flat" : ""),
                            json::object(), described(m.cube<Cube>(), atmCalibrated));
            }
    }

    template <class Kernel>
    void kernel(ReferenceWriter& out, const std::string& name) {
        typedef XabrSwaptionVolatilityCube<SwaptionVolCubeZabrModel<Kernel> > Cube;
        Market m(5);
        const auto cube = m.cube<Cube>();
        out.addCase("zabr kernel " + name, json::object(),
                    {{"sparse", rows(cube->sparseSabrParameters())},
                     {"volatility", {cube->volatility(1.7, 3.0, 0.02, true), cube->volatility(5.0, 7.0, 0.05, true)}}});
    }
}

int main() {
    ReferenceWriter out("termstructures/volatility/xabr_swaption_cubes", QL_VERSION, "xabr_swaption_cubes_probe");
    const Date today(16, September, 2015);
    Settings::instance().evaluationDate() = today;

    cubes<SabrSwaptionVolatilityCube>(out, "sabr", 4);
    cubes<ZabrSwaptionVolatilityCube>(out, "zabr", 5);
    kernel<ZabrShortMaturityLognormal>(out, "short maturity lognormal");
    kernel<ZabrShortMaturityNormal>(out, "short maturity normal");
    kernel<ZabrLocalVolatility>(out, "local volatility");

    // normal and shifted surfaces at the money
    {
        Market normal(5, Normal), shifted(5, ShiftedLognormal, 0.01);
        const auto cube = shifted.cube<ZabrSwaptionVolatilityCube>();
        json e;
        e["normal"] = described(normal.cube<ZabrSwaptionVolatilityCube>(), false);
        e["shifted, sparse"] = rows(cube->sparseSabrParameters());
        e["shifted, volatility"] = error([&] { cube->volatility(1.7, 3.0, 0.02, true); });
        shifted.atmCalibrated = true;
        e["shifted, atm calibrated"] =
            error([&] { shifted.cube<ZabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
        Market sabr(4, ShiftedLognormal, 0.01);
        sabr.atmCalibrated = true;
        e["sabr shifted"] = described(sabr.cube<SabrSwaptionVolatilityCube>(), true);
        Market sabrNormal(4, Normal);
        sabrNormal.atmCalibrated = true;
        e["sabr normal"] = described(sabrNormal.cube<SabrSwaptionVolatilityCube>(), true);
        out.addCase("other volatility types", json::object(), e);
    }

    // the parameters that a recalibration leaves
    {
        Market m(4);
        const auto cube = m.cube<SabrSwaptionVolatilityCube>();
        json e;
        e["too early"] = error([&] { cube->recalibration(0.7, 5 * Years); });
        e["sparse"] = rows(cube->sparseSabrParameters());
        cube->recalibration(0.7, 60 * Months);
        e["recalibrated"] = rows(cube->sparseSabrParameters());
        cube->recalibration({0.6, 0.65, 0.75}, 1 * Years);
        cube->recalibration({2 * Years, 5 * Years}, {0.3, 0.45}, 10 * Years);
        e["again"] = rows(cube->sparseSabrParameters());
        m.spreads[0][0]->setValue(0.05);
        e["after a new spread"] = rows(cube->sparseSabrParameters());
        Settings::instance().evaluationDate() = today + 200;
        e["at a later date"] = rows(cube->sparseSabrParameters());
        m.guess[4][0]->setValue(0.05);
        e["after a new guess"] = rows(cube->sparseSabrParameters());
        Settings::instance().evaluationDate() = today;
        e["beta size"] = error([&] { cube->recalibration({0.6, 0.65}, 1 * Years); });
        e["beta size of terms"] = error([&] { cube->recalibration({2 * Years}, {0.3, 0.45}, 10 * Years); });
        e["no such tenor"] = error([&] { cube->recalibration(0.7, 4 * Years); });
        m.atmCalibrated = true;
        const auto dense = m.cube<SabrSwaptionVolatilityCube>();
        dense->sparseSabrParameters();
        dense->recalibration(0.7, 5 * Years);
        e["dense, recalibrated"] = rows(dense->denseSabrParameters());
        dense->updateAfterRecalibration();
        e["dense, updated"] = rows(dense->denseSabrParameters());
        Market z(5);
        z.atmCalibrated = true;
        const auto zabr = z.cube<ZabrSwaptionVolatilityCube>();
        zabr->sparseSabrParameters();
        zabr->recalibration(0.7, 5 * Years);
        e["zabr dense, recalibrated"] = rows(zabr->denseSabrParameters());
        out.addCase("recalibration", json::object(), e);
    }

    // refused fits
    {
        json e;
        for (bool maxError : {false, true}) {
            const std::string suffix = maxError ? ", max error" : "";
            Market m(4), z(5);
            m.maxError = z.maxError = maxError;
            m.tolerance = z.tolerance = 0.001;
            e["tolerance" + suffix] = error([&] { m.cube<SabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
            e["zabr tolerance" + suffix] = error([&] { z.cube<ZabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
        }
        Market m(4), z(5);
        for (auto* x : {&m, &z}) {
            x->fixed[0] = false;
            x->endCriteria = ext::make_shared<EndCriteria>(3, 2, 1e-8, 1e-8, 1e-8);
        }
        e["max iterations"] = error([&] { m.cube<SabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
        e["zabr max iterations"] = error([&] { z.cube<ZabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
        for (bool maxError : {false, true}) {
            const std::string suffix = maxError ? ", max error" : "";
            Market a(4), b(5);
            a.maxError = b.maxError = maxError;
            // good enough for the first calibration, not with another beta
            a.tolerance = b.tolerance = 0.5;
            const auto sabr = a.cube<SabrSwaptionVolatilityCube>();
            sabr->sparseSabrParameters();
            e["section tolerance" + suffix] = error([&] { sabr->recalibration(0.01, 5 * Years); });
            const auto zabr = b.cube<ZabrSwaptionVolatilityCube>();
            zabr->sparseSabrParameters();
            e["zabr section tolerance" + suffix] = error([&] { zabr->recalibration(0.01, 5 * Years); });
        }
        Market f(5);
        f.fixed = {true, true, true, true};
        e["four flags"] = error([&] { f.cube<ZabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
        out.addCase("refused fits", json::object(), e);
    }

    // what the base classes refuse
    {
        json e;
        const auto refused = [&](const std::string& what, const std::function<void(Market&)>& change) {
            Market m(4);
            change(m);
            e[what] = error([&] { m.cube<SabrSwaptionVolatilityCube>()->sparseSabrParameters(); });
        };
        refused("strikes", [](Market& m) { m.strikes[3] = -0.005; });
        refused("no spreads", [](Market& m) { m.spreads.clear(); });
        refused("rows of spreads", [](Market& m) { m.spreads.pop_back(); });
        refused("columns of spreads", [](Market& m) { m.spreads[1].pop_back(); });
        refused("indexes", [](Market& m) { std::swap(m.longIndex, m.shortIndex); });
        refused("no strikes", [](Market& m) {
            m.strikes.clear();
            for (auto& row : m.spreads)
                row.clear();
        });
        refused("first option tenor", [](Market& m) { m.optionTenors[0] = 0 * Days; });
        refused("option tenors", [](Market& m) { m.optionTenors[2] = 36 * Months; });
        refused("first swap tenor", [](Market& m) { m.swapTenors[0] = -1 * Years; });
        refused("swap tenors", [](Market& m) { m.swapTenors[1] = 12 * Months; });
        refused("one option tenor", [](Market& m) { m.optionTenors.resize(1), m.spreads.resize(3); });
        refused("one swap tenor", [](Market& m) { m.swapTenors.resize(1), m.spreads.resize(3); });
        Market m(4);
        m.swapTenors[2] = 20 * Years;
        const auto beyond = m.cube<SabrSwaptionVolatilityCube>();
        m.atm->disableExtrapolation();
        e["beyond the surface at the money"] = error([&] { beyond->sparseSabrParameters(); });
        Market one(4);
        one.strikes.resize(1);
        for (auto& row : one.spreads)
            row.resize(1);
        e["one strike"] = error([&] {
            InterpolatedSwaptionVolatilityCube(Handle<SwaptionVolatilityStructure>(one.atm), one.optionTenors,
                                               one.swapTenors, one.strikes, handles(one.spreads), one.longIndex,
                                               one.shortIndex, false)
                .volatility(1.7, 3.0, 0.02, true);
        });
        const std::vector<Period> tenors = {1 * Years, 2 * Years};
        const auto matrix = [&](const std::vector<Date>& dates) {
            SwaptionVolatilityMatrix(today, TARGET(), Following, dates, tenors, Matrix(2, 2, 0.2), Actual365Fixed());
        };
        e["first option date"] = error([&] { matrix({today, today + 100}); });
        e["option dates"] = error([&] { matrix({today + 100, today + 100}); });
        out.addCase("refused cubes", json::object(), e);
    }
    out.write();
    return 0;
}
