// migration-harness/cpp/probes/models/marketmodels/market_model_messages_probe.cpp
// What the market models say when they refuse their arguments, and the differences of two models.

#include <ql/version.hpp>
#include <ql/instruments/payoffs.hpp>
#include <ql/models/marketmodels/browniangenerators/mtbrowniangenerator.hpp>
#include <ql/models/marketmodels/callability/swapratetrigger.hpp>
#include <ql/models/marketmodels/correlations/expcorrelations.hpp>
#include <ql/models/marketmodels/correlations/timehomogeneousforwardcorrelation.hpp>
#include <ql/models/marketmodels/curvestates/lmmcurvestate.hpp>
#include <ql/models/marketmodels/evolutiondescription.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateiballand.hpp>
#include <ql/models/marketmodels/evolvers/lognormalfwdrateipc.hpp>
#include <ql/models/marketmodels/forwardforwardmappings.hpp>
#include <ql/models/marketmodels/marketmodeldifferences.hpp>
#include <ql/models/marketmodels/models/cotswaptofwdadapter.hpp>
#include <ql/models/marketmodels/models/ctsmmcapletcalibration.hpp>
#include <ql/models/marketmodels/models/flatvol.hpp>
#include <ql/models/marketmodels/models/fwdperiodadapter.hpp>
#include <ql/models/marketmodels/models/fwdtocotswapadapter.hpp>
#include <ql/models/marketmodels/models/piecewiseconstantabcdvariance.hpp>
#include <ql/models/marketmodels/models/pseudorootfacade.hpp>
#include <ql/models/marketmodels/models/volatilityinterpolationspecifierabcd.hpp>
#include <ql/models/marketmodels/pathwisegreeks/ratepseudorootjacobian.hpp>
#include <ql/models/marketmodels/pathwisegreeks/vegabumpcluster.hpp>
#include <ql/models/marketmodels/products/multistep/callspecifiedmultiproduct.hpp>
#include <ql/models/marketmodels/products/multistep/cashrebate.hpp>
#include <ql/models/marketmodels/products/multistep/multistepforwards.hpp>
#include <ql/models/marketmodels/products/multistep/multistepinversefloater.hpp>
#include <ql/models/marketmodels/products/multistep/multistepperiodcapletswaptions.hpp>
#include <ql/models/marketmodels/products/multistep/multistepswaption.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductcaplet.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductinversefloater.hpp>
#include <ql/models/marketmodels/products/pathwise/pathwiseproductswap.hpp>
#include <ql/models/marketmodels/swapforwardmappings.hpp>
#include <functional>
#include "../../common.hpp"

namespace QuantLib {
    // defined in flatvol.cpp, not declared in a header
    Real flatVolCovariance(Time t1, Time t2, Time T, Time S, Volatility v1, Volatility v2);
}

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("models/marketmodels/market_model_messages", QL_VERSION, "market_model_messages_probe");

    typedef std::vector<Real> Reals;

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    const Reals rateTimes{0.5, 1.0, 1.5, 2.0, 2.5};

    json numbers(const Matrix& m) {
        json rows = json::array();
        for (Size i = 0; i < m.rows(); ++i)
            for (Size j = 0; j < m.columns(); ++j)
                rows.push_back(m[i][j]);
        return rows;
    }

    ext::shared_ptr<PiecewiseConstantCorrelation> correlation(const Reals& times = rateTimes) {
        return ext::make_shared<ExponentialForwardCorrelation>(times, 0.5, 0.2);
    }

    ext::shared_ptr<MarketModel> flat(Real vol,
                                      const Reals& displacements = Reals(4, 0.01),
                                      const Reals& evolutionTimes = Reals(),
                                      const Reals& rates = Reals{0.03, 0.035, 0.04, 0.045}) {
        return ext::make_shared<FlatVol>(Reals(4, vol), correlation(), EvolutionDescription(rateTimes, evolutionTimes),
                                         4, rates, displacements);
    }

    std::vector<ext::shared_ptr<PiecewiseConstantVariance> > variances(const Reals& times, Real d) {
        std::vector<ext::shared_ptr<PiecewiseConstantVariance> > v;
        for (Size i = 0; i + 1 < times.size(); ++i)
            v.push_back(ext::make_shared<PiecewiseConstantAbcdVariance>(0.02, 0.1, 0.5, d, i, times));
        return v;
    }

    LMMCurveState curve(const Reals& times = rateTimes) {
        LMMCurveState cs(times);
        cs.setOnForwardRates(Reals(times.size() - 1, 0.04));
        return cs;
    }

    void evolutions() {
        refused("evolution, last time", [] { EvolutionDescription(rateTimes, Reals{0.5, 2.25}); });
        refused("evolution, no rate times", [] { EvolutionDescription(Reals{}, Reals{0.5}); });
        refused("evolution, one rate time", [] { EvolutionDescription(Reals{0.5}); });
        refused("evolution, expired numeraire",
                [] { checkCompatibility(EvolutionDescription(rateTimes), std::vector<Size>{0, 0, 2, 3}); });
        refused("correlation, times", [] { ExponentialForwardCorrelation(rateTimes, 0.5, 0.2, 1.0, Reals{0.5, 1.0}); });
        refused("correlation, last time",
                [] { ExponentialForwardCorrelation(rateTimes, 0.5, 0.2, 0.5, Reals{0.5, 3.0}); });
        refused("correlation, starts at zero", [] { ExponentialForwardCorrelation(Reals{0.0, 1.0, 2.0}, 0.5, 0.2); });
        refused("correlation, not increasing", [] { ExponentialForwardCorrelation(Reals{0.5, 1.0, 1.0}, 0.5, 0.2); });
        refused("homogeneous correlation, starts at zero",
                [] { TimeHomogeneousForwardCorrelation(Matrix(2, 2, 1.0), Reals{0.0, 1.0, 2.0}); });
        refused("trigger, sizes", [] { SwapRateTrigger(rateTimes, Reals{0.01}, Reals{0.5, 1.0}); });
        refused("forward mappings, jacobian",
                [] { ForwardForwardMappings::ForwardForwardJacobian(curve(), 2, 2); });
        refused("forward mappings, y matrix",
                [] { ForwardForwardMappings::YMatrix(curve(), Reals(4, 0.0), Reals(2, 0.0), 2, 2); });
        refused("forward mappings, curve", [] { ForwardForwardMappings::RestrictCurveState(curve(), 2, 2); });
        refused("swaption volatility",
                [] { SwapForwardMappings::swaptionImpliedVolatility(*flat(0.2), 2, 2); });
    }

    void models() {
        refused("market model, covariance", [] { flat(0.2)->covariance(4); });
        refused("market model, total covariance", [] { flat(0.2)->totalCovariance(5); });
        const Reals other{0.01, 0.01, 0.02, 0.01}, jump{0.5, 1.5, 2.0};
        refused("from swaps, displacement", [&] { CotSwapToFwdAdapter{flat(0.2, other)}; });
        refused("from swaps, skipped time", [&] { CotSwapToFwdAdapter{flat(0.2, Reals(4, 0.01), jump)}; });
        refused("to swaps, displacement", [&] { FwdToCotSwapAdapter{flat(0.2, other)}; });
        refused("to swaps, skipped time", [&] { FwdToCotSwapAdapter{flat(0.2, Reals(4, 0.01), jump)}; });
        refused("flat volatility, bounds", [] { flatVolCovariance(2.0, 1.0, 3.0, 3.0, 0.2, 0.2); });
        refused("period adapter, period", [] { FwdPeriodAdapter(flat(0.2), 0, 0, Reals()); });
        refused("period adapter, offset", [] { FwdPeriodAdapter(flat(0.2), 2, 2, Reals()); });
        refused("period adapter, displacements", [] { FwdPeriodAdapter(flat(0.2), 2, 0, Reals(3, 0.01)); });

        const std::vector<Matrix> roots(3, Matrix(4, 4, 0.1));
        refused("facade, one rate time", [&] { PseudoRootFacade(roots, Reals{0.5}, Reals(4, 0.04), Reals(4, 0.0)); });
        refused("facade, steps", [&] { PseudoRootFacade(roots, rateTimes, Reals(4, 0.04), Reals(4, 0.0)); });

        std::vector<PiecewiseConstantAbcdVariance> big;
        const Reals bigTimes{0.5, 1.5, 2.5};
        for (Size i = 0; i < 2; ++i)
            big.emplace_back(0.02, 0.1, 0.5, 0.1, i, bigTimes);
        refused("interpolated volatility, sizes",
                [&] { VolatilityInterpolationSpecifierabcd(1, 0, big, rateTimes, 0.2); });
        refused("interpolated volatility, times",
                [&] { VolatilityInterpolationSpecifierabcd(2, 1, big, Reals{0.25, 0.5, 1.0, 1.75, 2.0, 2.5}, 0.2); });
        refused("interpolated volatility, scales", [&] {
            VolatilityInterpolationSpecifierabcd(2, 0, big, rateTimes, 0.2).setScalingFactors(Reals(3, 1.0));
        });

        refused("jacobian, columns", [] {
            RatePseudoRootJacobianAllElements jacobian(Matrix(4, 2, 0.1), 1, 1, Reals(4, 0.5), Reals(4, 0.0));
            std::vector<Matrix> B(4, Matrix(4, 3, 0.0));
            jacobian.getBumps(Reals(4, 0.04), Reals(5, 1.0), Reals(4, 0.04), Reals(2, 0.0), B);
        });
        refused("vega cluster, factors", [] { VegaBumpCluster(1, 1, 0, 1, 0, 1); });
        refused("vega cluster, rates", [] { VegaBumpCluster(0, 1, 1, 1, 0, 1); });
        refused("vega cluster, steps", [] { VegaBumpCluster(0, 1, 0, 1, 1, 1); });

        const std::vector<Size> spot{0, 1, 2, 3};
        const MTBrownianGeneratorFactory factory(42);
        refused("balland evolver", [&] { LogNormalFwdRateiBalland(flat(0.2), factory, spot); });
        refused("predictor-corrector evolver", [&] { LogNormalFwdRateIpc(flat(0.2), factory, spot); });
    }

    class Calibration : public CTSMMCapletCalibration {
      public:
        explicit Calibration(Real d)
        : CTSMMCapletCalibration(EvolutionDescription(rateTimes), correlation(), variances(rateTimes, d),
                                 volatilities(d), ext::make_shared<LMMCurveState>(curve()), 0.0) {
            // QuantLib 1.44.1 first sets this flag in calibrate(), after our first swapPseudoRoot call.
            calibrated_ = false;
        }

      protected:
        static Reals volatilities(Real d) {
            Reals v;
            const auto all = variances(rateTimes, d);
            for (Size i = 0; i < all.size(); ++i)
                v.push_back(all[i]->totalVolatility(i));
            return v;
        }
        Natural calibrationImpl_(Natural, Natural, Real) override {
            const auto model = flat(0.2);
            swapCovariancePseudoRoots_.clear();
            for (Size i = 0; i < model->numberOfSteps(); ++i)
                swapCovariancePseudoRoots_.push_back(model->pseudoRoot(i));
            return 0;
        }
    };

    // a total volatility of 20% for the last rate, without rounding
    class LastVariance : public PiecewiseConstantVariance {
      public:
        const Reals& variances() const override { return variances_; }
        const Reals& volatilities() const override { return variances_; }
        const Reals& rateTimes() const override { return rateTimes_; }

      private:
        Reals variances_{0.0, 0.0, 0.0, 2.0 * (0.2 * 0.2)};
        Reals rateTimes_ = ::rateTimes;
    };

    void calibrations() {
        const auto check = [](const EvolutionDescription& evolution, const PiecewiseConstantCorrelation& corr,
                              const std::vector<ext::shared_ptr<PiecewiseConstantVariance> >& v, const Reals& caplets,
                              const CurveState& cs) {
            CTSMMCapletCalibration::performChecks(evolution, corr, v, caplets, cs);
        };
        const Reals others{0.5, 1.0, 1.5, 2.0, 3.0}, fewer{0.5, 1.0, 1.5, 2.0};
        const EvolutionDescription evolution(rateTimes);
        const Reals vols(4, 0.2);
        refused("caplets, correlation times", [&] {
            check(evolution, *correlation(fewer), variances(rateTimes, 0.1), vols, curve());
        });
        refused("caplets, curve times",
                [&] { check(evolution, *correlation(), variances(rateTimes, 0.1), vols, curve(others)); });
        refused("caplets, swap variances",
                [&] { check(evolution, *correlation(), variances(fewer, 0.1), vols, curve()); });
        const ExponentialForwardCorrelation three(fewer, 0.5, 0.2, 0.5, fewer);
        refused("caplets, correlation rates", [&] { check(evolution, three, variances(rateTimes, 0.1), vols, curve()); });
        refused("caplets, volatilities",
                [&] { check(evolution, *correlation(), variances(rateTimes, 0.1), Reals(3, 0.2), curve()); });
        const Reals jump{0.5, 1.5, 2.0};
        const ExponentialForwardCorrelation skips(rateTimes, 0.5, 0.2, 0.5, jump);
        refused("caplets, evolution times", [&] {
            check(EvolutionDescription(rateTimes, jump), skips, variances(rateTimes, 0.1), vols, curve());
        });
        auto simple = variances(rateTimes, 0.1);
        simple.back() = ext::make_shared<LastVariance>();
        refused("caplets, last volatility",
                [&] { check(evolution, *correlation(), simple, Reals{0.2, 0.2, 0.2, 0.17}, curve()); });
        refused("caplets, last volatility 1e-13",
                [&] { check(evolution, *correlation(), simple, Reals{0.2, 0.2, 0.2, 0.2 + 1.0e-13}, curve()); });
        refused("caplets, last volatility 1e-15",
                [&] { check(evolution, *correlation(), simple, Reals{0.2, 0.2, 0.2, 0.2 + 1.0e-15}, curve()); });
        Calibration calibration(0.1);
        refused("caplets, not calibrated", [&] { calibration.swapPseudoRoot(0); });
        calibration.calibrate(4, 1, 1.0);
        refused("caplets, pseudo root", [&] { calibration.swapPseudoRoot(4); });
        out.addCase("caplets, errors", json::object(),
                    json{calibration.capletRmsError(), calibration.capletMaxError(), calibration.swaptionRmsError(),
                         calibration.swaptionMaxError()});
    }

    template <class Floater>
    void inverseFloaters(const std::string& name) {
        for (Size k = 0; k < 6; ++k) {
            std::vector<Reals> a(6, Reals(4, 0.5));
            a[5] = Reals{1.0, 1.5, 2.0, 2.5};
            a[k].pop_back();
            refused(name + " " + std::to_string(k),
                    [&] { Floater(rateTimes, a[0], a[1], a[2], a[3], a[4], a[5], true); });
        }
    }

    void products() {
        inverseFloaters<MultiStepInverseFloater>("inverse floater");
        inverseFloaters<MarketModelPathwiseInverseFloater>("pathwise inverse floater");

        const ext::shared_ptr<StrikedTypePayoff> call = ext::make_shared<PlainVanillaPayoff>(Option::Call, 0.04);
        const auto swaptions = [&](const Reals& times, Size caplets, Size swaptionTimes, Size payoffs,
                                   Size swapPayoffs, Size period, Size offset) {
            Reals t{1.5, 2.5, 3.5};
            MultiStepPeriodCapletSwaptions(times, Reals(t.begin(), t.begin() + caplets),
                                           Reals(t.begin(), t.begin() + swaptionTimes),
                                           std::vector<ext::shared_ptr<StrikedTypePayoff> >(payoffs, call),
                                           std::vector<ext::shared_ptr<StrikedTypePayoff> >(swapPayoffs, call), period,
                                           offset);
        };
        refused("period swaptions, offset", [&] { swaptions(rateTimes, 2, 2, 2, 2, 2, 2); });
        refused("period swaptions, no rates", [&] { swaptions(rateTimes, 2, 2, 2, 2, 5, 0); });
        refused("period swaptions, option times", [&] { swaptions(rateTimes, 3, 2, 2, 2, 2, 0); });
        refused("period swaptions, option payoffs", [&] { swaptions(rateTimes, 2, 2, 3, 2, 2, 0); });
        refused("period swaptions, swaption times", [&] { swaptions(rateTimes, 2, 3, 2, 2, 2, 0); });
        refused("period swaptions, swaption payoffs", [&] { swaptions(rateTimes, 2, 2, 2, 3, 2, 0); });
        refused("swaption, start", [&] {
            auto payoff = call;
            MultiStepSwaption(rateTimes, 2, 2, payoff);
        });
        refused("swaption, end", [&] {
            auto payoff = call;
            MultiStepSwaption(rateTimes, 2, 5, payoff);
        });
        const Reals payments{1.0, 1.5, 2.0, 2.5};
        typedef std::vector<std::pair<Size, Size> > Ranges;
        refused("pathwise cap, start", [&] {
            MarketModelPathwiseMultiDeflatedCap(rateTimes, Reals(4, 0.5), payments, 0.04, Ranges{{0, 2}, {3, 2}});
        });
        refused("pathwise cap, end", [&] {
            MarketModelPathwiseMultiDeflatedCap(rateTimes, Reals(4, 0.5), payments, 0.04, Ranges{{0, 2}, {1, 5}});
        });
        refused("cash rebate, numeraires", [&] {
            MarketModelCashRebate(EvolutionDescription(rateTimes), payments, Matrix(1, 4, 0.0), 1).suggestedNumeraires();
        });
    }

    void values() {
        const auto one = flat(0.3), two = flat(0.2);
        out.addCase("differences, total", json::object(), rateVolDifferences(*one, *two));
        out.addCase("differences, instantaneous", json::object(), rateInstVolDifferences(*one, *two, 2));
        const auto rates = flat(0.2, Reals(4, 0.01), Reals(), Reals(4, 0.05));
        const auto times = flat(0.2, Reals(4, 0.01), Reals{0.5, 1.0});
        refused("differences, total, rates", [&] { rateVolDifferences(*one, *rates); });
        refused("differences, total, times", [&] { rateVolDifferences(*one, *times); });
        refused("differences, instantaneous, rates", [&] { rateInstVolDifferences(*one, *rates, 2); });
        refused("differences, instantaneous, times", [&] { rateInstVolDifferences(*one, *times, 2); });
        refused("differences, instantaneous, index", [&] { rateInstVolDifferences(*one, *two, 4); });

        const FwdPeriodAdapter adapter(flat(0.2, Reals{0.01, 0.02, 0.03, 0.05}), 2, 0, Reals());
        out.addCase("period adapter", json::object(),
                    json{{"displacements", adapter.displacements()},
                         {"rates", adapter.initialRates()},
                         {"root", numbers(adapter.pseudoRoot(0))}});

        // a copy goes on where the original stands
        const Reals payments{1.0, 1.5, 2.0, 2.5};
        const Reals exerciseTimes{0.5, 1.0, 1.5};
        MultiStepForwards forwards(rateTimes, Reals(4, 0.5), payments, Reals(4, 0.03));
        // Clone copies the step indices. Reset each input, including the equivalent of the default zero rebate.
        forwards.reset();
        const Size products = forwards.numberOfProducts();
        MarketModelCashRebate rebate(EvolutionDescription(rateTimes, exerciseTimes), exerciseTimes,
                                     Matrix(products, exerciseTimes.size(), 0.0), products);
        rebate.reset();
        for (const bool called : {false, true}) {
            SwapRateTrigger trigger(rateTimes, Reals(exerciseTimes.size(), called ? 0.0 : 1.0), exerciseTimes);
            trigger.reset();
            for (const bool callable : {false, true}) {
                CallSpecifiedMultiProduct product(forwards, trigger, rebate);
                if (!callable)
                    product.disableCallability();
                product.reset();
                std::vector<Size> number(product.numberOfProducts());
                std::vector<std::vector<MarketModelMultiProduct::CashFlow> > flows(
                    product.numberOfProducts(),
                    std::vector<MarketModelMultiProduct::CashFlow>(product.maxNumberOfCashFlowsPerProductPerStep()));
                const LMMCurveState cs = curve();
                product.nextTimeStep(cs, number, flows);
                const auto copy = product.clone();
                json steps = json::array();
                for (bool done = false; !done;) {
                    done = copy->nextTimeStep(cs, number, flows);
                    json paid = json::array();
                    for (Size i = 0; i < number.size(); ++i)
                        for (Size j = 0; j < number[i]; ++j)
                            paid.push_back(json{i, flows[i][j].timeIndex, flows[i][j].amount});
                    steps.push_back(paid);
                }
                out.addCase(std::string("copy, ") + (called ? "called" : "not called") +
                                (callable ? "" : ", not callable"),
                            json{{"trigger", called ? 0.0 : 1.0}, {"callable", callable}}, steps);
            }
        }
    }
}

int main() {
    evolutions();
    models();
    calibrations();
    products();
    values();
    out.write();
    return 0;
}
