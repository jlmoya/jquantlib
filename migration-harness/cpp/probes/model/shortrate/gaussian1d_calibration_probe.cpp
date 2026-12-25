// migration-harness/cpp/probes/model/shortrate/gaussian1d_calibration_probe.cpp
// Calibration of the Gsr and Markov functional models, what they tell to their observers, and what they refuse.

#include <ql/version.hpp>
#include <ql/indexes/ibor/euribor.hpp>
#include <ql/indexes/swap/euriborswap.hpp>
#include <ql/math/optimization/levenbergmarquardt.hpp>
#include <ql/models/shortrate/calibrationhelpers/swaptionhelper.hpp>
#include <ql/models/shortrate/onefactormodels/gsr.hpp>
#include <ql/models/shortrate/onefactormodels/markovfunctional.hpp>
#include <ql/pricingengines/swaption/gaussian1dswaptionengine.hpp>
#include <ql/processes/gsrprocess.hpp>
#include <ql/processes/mfstateprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/optionlet/constantoptionletvol.hpp>
#include <ql/termstructures/volatility/swaption/swaptionconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/calendars/target.hpp>
#include <ql/time/daycounters/actual360.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <ql/time/daycounters/thirty360.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("model/shortrate/gaussian1d_calibration", QL_VERSION, "gaussian1d_calibration_probe");

    const Date today(16, September, 2015);
    Handle<YieldTermStructure> curve;

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    std::vector<Real> values(const Array& a) { return std::vector<Real>(a.begin(), a.end()); }

    std::vector<Date> steps(Size n) {
        std::vector<Date> d;
        for (Size i = 1; i <= n; ++i)
            d.push_back(TARGET().advance(today, Period(Integer(i), Years)));
        return d;
    }

    typedef std::vector<ext::shared_ptr<BlackCalibrationHelper>> Helpers;

    Helpers helpers(const ext::shared_ptr<PricingEngine>& engine) {
        const std::vector<Real> vols{0.25, 0.22, 0.20, 0.19};
        Helpers h;
        for (Size i = 0; i < 4; ++i) {
            h.push_back(ext::make_shared<SwaptionHelper>(
                Period(Integer(i + 1), Years), Period(Integer(5 - i), Years),
                Handle<Quote>(ext::make_shared<SimpleQuote>(vols[i])), ext::make_shared<Euribor6M>(curve),
                Period(1, Years), Thirty360(Thirty360::BondBasis), Actual360(), curve));
            h.back()->setPricingEngine(engine);
        }
        return h;
    }

    struct Counter : public Observer {
        int n = 0;
        void update() override { ++n; }
    };

    void gsr() {
        const EndCriteria end(1000, 100, 1.0e-8, 1.0e-8, 1.0e-8);
        LevenbergMarquardt method;
        {
            const auto model = ext::make_shared<Gsr>(curve, steps(3), std::vector<Real>(4, 0.01), 0.02);
            const auto h = helpers(ext::make_shared<Gaussian1dSwaptionEngine>(model, 64, 7.0, true, false));
            model->calibrateVolatilitiesIterative(h, method, end);
            out.addCase("gsr, volatilities one by one", json::object(), values(model->volatility()));
            out.addCase("gsr, reversion stays", json::object(), values(model->reversion()));
            std::vector<Real> prices;
            for (const auto& x : h)
                prices.push_back(x->modelValue());
            out.addCase("gsr, prices after the calibration", json::object(), prices);
            out.addCase("gsr, parameters", json::object(), values(model->params()));
        }
        {
            const auto model = ext::make_shared<Gsr>(curve, steps(3), std::vector<Real>(4, 0.01), 0.02);
            const auto h = helpers(ext::make_shared<Gaussian1dSwaptionEngine>(model, 64, 7.0, true, false));
            model->calibrate(std::vector<ext::shared_ptr<CalibrationHelper>>(h.begin(), h.end()), method, end,
                             Constraint(), std::vector<Real>(), model->FixedReversions());
            out.addCase("gsr, volatilities together", json::object(), values(model->volatility()));
        }
        {
            const auto model =
                ext::make_shared<Gsr>(curve, steps(1), std::vector<Real>(2, 0.008), std::vector<Real>(2, 0.02));
            Helpers h = helpers(ext::make_shared<Gaussian1dSwaptionEngine>(model, 64, 7.0, true, false));
            h.resize(2);
            model->calibrateReversionsIterative(h, method, end);
            out.addCase("gsr, reversions one by one", json::object(), values(model->reversion()));
            out.addCase("gsr, volatilities stay", json::object(), values(model->volatility()));
        }
        const auto vol = ext::make_shared<SimpleQuote>(0.01), reversion = ext::make_shared<SimpleQuote>(0.02);
        RelinkableHandle<YieldTermStructure> moving(*curve);
        const auto model = ext::make_shared<Gsr>(moving, steps(1), std::vector<Handle<Quote>>(2, Handle<Quote>(vol)),
                                                 Handle<Quote>(reversion));
        Counter ofProcess, ofModel;
        ofProcess.registerWith(model->stateProcess());
        ofModel.registerWith(model);
        json n = json::array();
        const auto count = [&](const std::string& what) {
            n.push_back({{"what", what}, {"process", ofProcess.n > 0}, {"model", ofModel.n > 0}});
            ofProcess.n = ofModel.n = 0;
        };
        model->zerobond(2.0, 1.0, 0.5);
        count("a price");
        vol->setValue(0.011);
        count("a volatility");
        model->zerobond(2.0, 1.0, 0.5);
        reversion->setValue(0.03);
        count("a reversion");
        model->zerobond(2.0, 1.0, 0.5);
        moving.linkTo(ext::make_shared<FlatForward>(today, 0.02, Actual365Fixed()));
        count("a curve");
        model->setParams(Array{0.01, 0.02, 0.03});
        count("parameters");
        model->numeraireTime(50.0);
        count("a forward measure time");
        out.addCase("gsr, who hears of", json::object(), n);
        const auto fixed = [&](const std::vector<bool>& b) {
            std::vector<int> v(b.begin(), b.end());
            return v;
        };
        out.addCase("gsr, fixed reversions", json::object(), fixed(model->FixedReversions()));
        out.addCase("gsr, fixed volatilities", json::object(), fixed(model->FixedVolatilities()));
        out.addCase("gsr, move volatility", json::object(), fixed(model->MoveVolatility(1)));
        out.addCase("gsr, move reversion", json::object(), fixed(model->MoveReversion(0)));
        refused("gsr, volatility that does not exist", [&] { model->MoveVolatility(2); });
        refused("gsr, reversion that does not exist", [&] { model->MoveReversion(1); });
    }

    void gsrMessages() {
        const std::vector<Real> two(2, 0.01), three(3, 0.01);
        refused("gsr, no curve", [&] { Gsr(Handle<YieldTermStructure>(), steps(1), two, 0.02); });
        refused("gsr, step before today", [&] { Gsr(curve, {today - 100}, two, 0.02); });
        refused("gsr, steps that decrease", [&] {
            Gsr(curve, {today + 500, today + 400}, three, 0.02);
        });
        refused("gsr, too many volatilities", [&] { Gsr(curve, steps(1), three, 0.02); });
        refused("gsr, too many reversions", [&] { Gsr(curve, steps(1), two, three); });
        const GsrProcess process(Array{1.0}, Array{0.01, 0.01}, Array{0.02}, 10.0);
        refused("gsr process, time", [&] { process.time(today); });
        refused("gsr process, after the measure", [&] { process.variance(0.0, 0.0, 12.3456789); });
        refused("gsr process, before today", [&] { process.diffusion(-1.23456789, 0.0); });
        refused("gsr process, G with w before t", [&] { process.G(2.123456789, 1.123456789, 0.0); });
        refused("gsr process, G after the measure", [&] { process.G(2.123456789, 11.123456789, 0.0); });
        refused("gsr process, volatilities", [&] { GsrProcess(Array{1.0}, Array{0.01}, Array{0.02}); });
        refused("gsr process, reversions",
                [&] { GsrProcess(Array{1.0}, Array{0.01, 0.01}, Array{0.02, 0.02, 0.02}); });
        refused("gsr process, times", [&] {
            GsrProcess(Array{1.123456789, 1.0}, Array{0.01, 0.01, 0.01}, Array{0.02});
        });
        refused("mf process, volatilities", [&] { MfStateProcess(0.02, Array{1.0}, Array{0.01}); });
        refused("mf process, times", [&] {
            MfStateProcess(0.02, Array{1.123456789, 1.0}, Array{0.01, 0.01, 0.01});
        });
        refused("mf process, negative volatility", [&] {
            MfStateProcess(0.02, Array{1.0}, Array{0.01, -0.0123456789});
        });
        const GsrProcess fromDates(Array{1.0}, Array{0.01, 0.01}, Array{0.02}, 60.0, today, Actual365Fixed());
        out.addCase("gsr process, forward measure time without one", json::object(),
                    GsrProcess(Array{1.0}, Array{0.01, 0.01}, Array{0.02}).getForwardMeasureTime());
        out.addCase("gsr process, time of a date", json::object(), fromDates.time(today + 73));
    }

    typedef MarkovFunctional::ModelSettings Settings_;

    ext::shared_ptr<MarkovFunctional> markov(const Settings_& settings,
                                             const std::vector<Date>& expiries = steps(2),
                                             const std::vector<Period>& tenors = {4 * Years, 3 * Years}) {
        const Handle<SwaptionVolatilityStructure> vol(ext::make_shared<ConstantSwaptionVolatility>(
            today, TARGET(), ModifiedFollowing, 0.20, Actual365Fixed()));
        return ext::make_shared<MarkovFunctional>(curve, 0.01, steps(2), std::vector<Real>(3, 1.0), vol, expiries,
                                                  tenors, ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, curve),
                                                  settings);
    }

    void markovFunctional() {
        const Settings_ settings = Settings_().withYGridPoints(16).withMarketRateAccuracy(1.0E-13);
        const EndCriteria end(1000, 100, 1.0e-8, 1.0e-8, 1.0e-8);
        for (const bool all : {false, true}) {
            const auto model = markov(settings);
            LevenbergMarquardt method;
            const auto engine = ext::make_shared<Gaussian1dSwaptionEngine>(model, 32, 7.0, true, false);
            Helpers h;
            for (const Real vol : {0.209, 0.207, 0.205}) {
                h.push_back(ext::make_shared<SwaptionHelper>(
                    Period(Integer(h.size() + 1), Years), Period(2, Years),
                    Handle<Quote>(ext::make_shared<SimpleQuote>(vol)), ext::make_shared<Euribor6M>(curve),
                    Period(1, Years), Thirty360(Thirty360::BondBasis), Actual360(), curve));
                h.back()->setPricingEngine(engine);
            }
            model->setParams(Array{1.0, 0.9, 1.1});
            std::vector<Real> implied;
            for (const auto& x : h)
                implied.push_back(x->impliedVolatility(x->modelValue(), 1.0E-10, 1000, 0.001, 3.0));
            if (!all)
                out.addCase("markov, implied volatilities", json::object(), implied);
            model->setParams(Array{1.0, 1.0, 1.0});
            if (all)
                model->calibrate(h, method, end, Constraint(), std::vector<Real>(), std::vector<bool>(3, false));
            else
                model->calibrate(h, method, end);
            if (all)
                out.addCase("markov, the first volatility moves when all are free", json::object(),
                            model->volatility()[0] != 1.0);
            else
                out.addCase("markov, the first volatility is fixed", json::object(), values(model->volatility()));
        }
        const auto model = markov(settings);
        model->setParams(Array{1.0, 1.1, 1.2});
        out.addCase("markov, parameters", json::object(), values(model->params()));
        refused("markov, too few parameters", [&] { model->setParams(Array{1.0, 1.1}); });
        refused("markov, too many parameters", [&] { model->setParams(Array{1.0, 1.1, 1.2, 1.3}); });
        const Settings_ defaults;
        out.addCase("settings, defaults", json::object(),
                    json{{"yGridPoints", defaults.yGridPoints_},
                         {"yStdDevs", defaults.yStdDevs_},
                         {"gaussHermitePoints", defaults.gaussHermitePoints_},
                         {"digitalGap", defaults.digitalGap_},
                         {"marketRateAccuracy", defaults.marketRateAccuracy_},
                         {"lowerRateBound", defaults.lowerRateBound_},
                         {"upperRateBound", defaults.upperRateBound_},
                         {"adjustments", defaults.adjustments_}});
    }

    void markovMessages() {
        const auto settings = [&](const std::string& name, const Settings_& s) {
            refused("markov, " + name, [&] { markov(s); });
        };
        settings("no grid point", Settings_().withYGridPoints(0));
        settings("standard deviations", Settings_().withYStdDevs(-1.23456789));
        settings("no integration point", Settings_().withGaussHermitePoints(0));
        settings("digital gap", Settings_().withDigitalGap(-1.23456789E-5));
        settings("accuracy", Settings_().withMarketRateAccuracy(-1.23456789E-7));
        settings("lower bound with Kahale", Settings_().withLowerRateBound(0.0123456789));
        settings("bounds", Settings_().withUpperRateBound(-0.0123456789));
        settings("no factory", Settings_().withAdjustments(Settings_::CustomSmile));
        settings("three smiles", Settings_().withAdjustments(Settings_::CustomSmile | Settings_::KahaleSmile |
                                                             Settings_::SabrSmile));
        refused("markov, sizes", [&] { markov(Settings_(), steps(2), {4 * Years}); });
        refused("markov, no expiry", [&] { markov(Settings_(), {}, {}); });
        refused("markov, expiry twice",
                [&] { markov(Settings_(), {steps(1)[0], steps(1)[0]}, {4 * Years, 3 * Years}); });
        const Handle<OptionletVolatilityStructure> vol(ext::make_shared<ConstantOptionletVolatility>(
            today, TARGET(), ModifiedFollowing, 0.20, Actual365Fixed()));
        const auto index = ext::make_shared<Euribor6M>(curve);
        const auto caplets = [&](const std::vector<Date>& stepDates, const std::vector<Real>& vols,
                                 const std::vector<Date>& expiries) {
            return MarkovFunctional(curve, 0.01, stepDates, vols, vol, expiries, index);
        };
        const std::vector<Real> two(2, 1.0), three(3, 1.0);
        refused("markov, no caplet expiry", [&] { caplets(steps(1), two, {}); });
        refused("markov, caplet expiry twice", [&] { caplets(steps(1), two, {steps(1)[0], steps(1)[0]}); });
        refused("markov, step before today", [&] { caplets({today - 100}, two, steps(1)); });
        refused("markov, steps that decrease", [&] { caplets({today + 500, today + 400}, three, steps(1)); });
        refused("markov, too many volatilities", [&] { caplets(steps(1), three, steps(1)); });
        refused("markov, no curve", [&] {
            MarkovFunctional(Handle<YieldTermStructure>(), 0.01, steps(1), two, vol, steps(1), index);
        });
        refused("markov, no caplet volatility", [&] {
            MarkovFunctional(curve, 0.01, steps(1), two, Handle<OptionletVolatilityStructure>(), steps(1), index);
        });
        refused("markov, no swaption volatility", [&] {
            MarkovFunctional(curve, 0.01, steps(1), two, Handle<SwaptionVolatilityStructure>(), steps(1),
                             {4 * Years}, ext::make_shared<EuriborSwapIsdaFixA>(5 * Years, curve));
        });
    }

    void trace() {
        const auto model = markov(Settings_(8, 5.0, 16, 1.0E-5, 1.0E-7, 0.0, 2.0,
                                            Settings_::KahaleSmile | Settings_::SmileExponentialExtrapolation,
                                            {0.5, 1.0, 1.5}));
        refused("markov, outputs that nobody asked for", [&] {
            MarkovFunctional::ModelOutputs o;
            o.dirty_ = true;
            std::ostringstream s;
            s << o;
        });
        out.addCase("markov, messages of a model", json::object(), model->modelOutputs().messages_);
    }
}

int main() {
    Settings::instance().evaluationDate() = today;
    curve = Handle<YieldTermStructure>(ext::make_shared<FlatForward>(today, 0.03, Actual365Fixed()));
    gsr();
    gsrMessages();
    markovMessages();
    trace();
    markovFunctional();
    out.write();
    return 0;
}
