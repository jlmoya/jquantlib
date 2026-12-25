// migration-harness/cpp/probes/model/default_arguments_probe.cpp
// Results with the default arguments of constructors, and refusals of Hull-White and of the Heston SLV model.

#include <ql/version.hpp>
#include <ql/math/abcdmathfunction.hpp>
#include <ql/math/distributions/chisquaredistribution.hpp>
#include <ql/math/distributions/normaldistribution.hpp>
#include <ql/math/distributions/studenttdistribution.hpp>
#include <ql/math/integrals/gausslobattointegral.hpp>
#include <ql/math/integrals/kronrodintegral.hpp>
#include <ql/math/interpolations/abcdinterpolation.hpp>
#include <ql/math/interpolations/loginterpolation.hpp>
#include <ql/math/interpolations/mixedinterpolation.hpp>
#include <ql/math/rounding.hpp>
#include <ql/models/equity/hestonslvfdmmodel.hpp>
#include <ql/models/equity/hestonmodel.hpp>
#include <ql/models/shortrate/onefactormodels/coxingersollross.hpp>
#include <ql/models/shortrate/onefactormodels/hullwhite.hpp>
#include <ql/models/shortrate/onefactormodels/vasicek.hpp>
#include <ql/processes/coxingersollrossprocess.hpp>
#include <ql/quotes/simplequote.hpp>
#include <ql/termstructures/volatility/equityfx/localconstantvol.hpp>
#include <ql/termstructures/yield/flatforward.hpp>
#include <ql/time/daycounters/actual365fixed.hpp>
#include <functional>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("model/default_arguments", QL_VERSION, "default_arguments_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    Real option(const AffineModel& model) { return model.discountBondOption(Option::Call, 0.7, 1.0, 5.0); }

    template <class Factory>
    json interpolated(const Factory& factory) {
        const std::vector<Real> x{1.0, 2.0, 3.0, 4.0, 5.0, 6.0}, y{1.0, 1.1, 2.0, 2.05, 2.1, 5.0};
        Interpolation f = factory.interpolate(x.begin(), x.end(), y.begin());
        f.update();
        json values = json::array();
        for (const Real t : {1.3, 2.4, 3.5, 4.5, 5.7})
            values.push_back(f(t));
        return values;
    }

    json abcd(AbcdInterpolation f) {
        return json{f(0.75), f(2.5), f.a(), f.b(), f.c(), f.d()};
    }
}

int main() {
    const json none = json::object();
    out.addCase("vasicek", none, json{option(Vasicek()), option(Vasicek(0.04)), option(Vasicek(0.04, 0.2)),
                                      option(Vasicek(0.04, 0.2, 0.06)), option(Vasicek(0.04, 0.2, 0.06, 0.02))});
    out.addCase("cox-ingersoll-ross", none,
                json{option(CoxIngersollRoss()), option(CoxIngersollRoss(0.04)), option(CoxIngersollRoss(0.04, 0.12)),
                     option(CoxIngersollRoss(0.04, 0.12, 0.2))});
    out.addCase("cir process", none, json{CoxIngersollRossProcess(0.5, 0.2, 0.3).expectation(0.0, 0.3, 1.0)});

    out.addCase("abcd function", none, json{AbcdMathFunction(0.1)(2.0), AbcdMathFunction(0.1, 0.2)(2.0),
                                            AbcdMathFunction(0.1, 0.2, 0.3)(2.0)});
    out.addCase("rounding", none, json{Rounding(2, Rounding::Down)(1.239), Rounding(2, Rounding::Closest)(1.235)});
    out.addCase("normal", none, json{CumulativeNormalDistribution(0.5)(1.0), MaddockCumulativeNormal(0.5)(1.0),
                                     MaddockInverseCumulativeNormal(0.5)(0.3), MoroInverseCumulativeNormal(0.5)(0.3)});
    out.addCase("student", none, json{InverseCumulativeStudent(5, 1.0e-10)(0.8)});
    out.addCase("chi square", none, json{InverseNonCentralCumulativeChiSquareDistribution(4.0, 1.0, 100)(0.4)});
    const auto square = [](Real x) { return std::exp(-x * x); };
    out.addCase("integrals", none, json{GaussKronrodAdaptive(1.0e-8)(square, 0.0, 2.0),
                                        GaussLobattoIntegral(1000, 1.0e-6, 1.0e-10)(square, 0.0, 2.0)});

    out.addCase("log cubic", none, interpolated(LogCubic(CubicInterpolation::Spline)));
    out.addCase("log cubic, not monotonic", none, interpolated(LogCubic(CubicInterpolation::Spline, false)));
    out.addCase("log mixed", none, interpolated(LogMixedLinearCubic(2, MixedInterpolation::ShareRanges,
                                                                    CubicInterpolation::Spline, false)));
    out.addCase("mixed", none, interpolated(MixedLinearCubic(2, MixedInterpolation::ShareRanges,
                                                             CubicInterpolation::Spline, false)));
    const std::vector<Real> t{0.5, 1.0, 2.0, 3.0, 5.0}, v{0.20, 0.22, 0.21, 0.19, 0.17};
    out.addCase("abcd, fixed", none, abcd(AbcdInterpolation(t.begin(), t.end(), v.begin(), -0.02, 0.1, 0.6, 0.15, true,
                                                            true, true, true)));

    refused("convexity, price", [] { HullWhite::convexityBias(-1.0, 1.0, 1.25, 0.01, 0.1); });
    refused("convexity, t", [] { HullWhite::convexityBias(95.0, -1.0, 1.25, 0.01, 0.1); });
    refused("convexity, T", [] { HullWhite::convexityBias(95.0, 1.5, 1.25, 0.01, 0.1); });
    refused("convexity, sigma", [] { HullWhite::convexityBias(95.0, 1.0, 1.25, -0.01, 0.1); });
    refused("convexity, a", [] { HullWhite::convexityBias(95.0, 1.0, 1.25, 0.01, -0.1); });

    const Date today(16, September, 2015);
    const DayCounter dc = Actual365Fixed();
    const Handle<Quote> spot(ext::make_shared<SimpleQuote>(100.0));
    const Handle<YieldTermStructure> r(ext::make_shared<FlatForward>(today, 0.02, dc));
    const Handle<HestonModel> heston(ext::make_shared<HestonModel>(
        ext::make_shared<HestonProcess>(r, r, spot, 0.09, 1.0, 0.06, 0.4, -0.75)));
    const Handle<LocalVolTermStructure> vol(ext::make_shared<LocalConstantVol>(today, 0.3, dc));
    refused("slv, scheme", [&] {
        const HestonSLVFokkerPlanckFdmParams params = {
            51, 151, 500, 50, 100.0, 5, 2, 0.1, 1e-4, 10000, 1e-5, 1e-5, 0.0000025, 1.0, 0.1, 0.9, 1e-5,
            FdmHestonGreensFct::ZeroCorrelation, FdmSquareRootFwdOp::Log, FdmSchemeDesc::CrankNicolson()};
        HestonSLVFDMModel(vol, heston, today + Period(6, Months), params).leverageFunction();
    });
    out.write();
    return 0;
}
