/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.models.HestonSLVFDMModel;
import org.jquantlib.experimental.models.HestonSLVFokkerPlanckFdmParams;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.AbcdMathFunction;
import org.jquantlib.math.Ops;
import org.jquantlib.math.Rounding;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.distributions.InverseCumulativeStudent;
import org.jquantlib.math.distributions.InverseNonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.MaddockCumulativeNormal;
import org.jquantlib.math.distributions.MaddockInverseCumulativeNormal;
import org.jquantlib.math.distributions.MoroInverseCumulativeNormal;
import org.jquantlib.math.integrals.GaussKronrodAdaptive;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.math.interpolations.AbcdInterpolation;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.MixedLinearCubicInterpolation.Behavior;
import org.jquantlib.math.interpolations.factories.LogCubic;
import org.jquantlib.math.interpolations.factories.LogMixedLinearCubic;
import org.jquantlib.math.interpolations.factories.MixedLinearCubic;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.operators.FdmSquareRootFwdOp.TransformationType;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.AffineModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Test;

/**
 * Constructors without the last arguments take the defaults of C++; refusals of Hull-White and of the Heston SLV
 * model. Reference: {@code migration-harness/cpp/probes/model/default_arguments_probe.cpp}.
 */
public class DefaultArgumentsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("model/default_arguments");

    private final ReferenceCheck check = new ReferenceCheck();

    private void values(final String name, final double... calculated) {
        check.values(name, REFERENCE.getCase(name).expectedRaw(), 1.0e-12, () -> calculated);
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static double option(final AffineModel model) {
        return model.discountBondOption(Option.Type.Call, 0.7, 1.0, 5.0);
    }

    @Test
    public void models() {
        values("vasicek", option(new Vasicek()), option(new Vasicek(0.04)), option(new Vasicek(0.04, 0.2)),
                option(new Vasicek(0.04, 0.2, 0.06)), option(new Vasicek(0.04, 0.2, 0.06, 0.02)));
        values("cox-ingersoll-ross", option(new CoxIngersollRoss()), option(new CoxIngersollRoss(0.04)),
                option(new CoxIngersollRoss(0.04, 0.12)), option(new CoxIngersollRoss(0.04, 0.12, 0.2)));
        values("cir process", new CoxIngersollRossProcess(0.5, 0.2, 0.3).expectation(0.0, 0.3, 1.0));
        check.assertNoDifference();
    }

    @Test
    public void functions() {
        values("abcd function", new AbcdMathFunction(0.1).op(2.0), new AbcdMathFunction(0.1, 0.2).op(2.0),
                new AbcdMathFunction(0.1, 0.2, 0.3).op(2.0));
        values("rounding", new Rounding(2, Rounding.Type.Down).operator(1.239),
                new Rounding(2, Rounding.Type.Closest).operator(1.235));
        values("normal", new CumulativeNormalDistribution(0.5).op(1.0), new MaddockCumulativeNormal(0.5).op(1.0),
                new MaddockInverseCumulativeNormal(0.5).op(0.3), new MoroInverseCumulativeNormal(0.5).op(0.3));
        values("student", new InverseCumulativeStudent(5, 1.0e-10).op(0.8));
        values("chi square", new InverseNonCentralCumulativeChiSquareDistribution(4.0, 1.0, 100).op(0.4));
        final Ops.DoubleOp f = x -> Math.exp(-x * x);
        values("integrals", new GaussKronrodAdaptive(1.0e-8).op(f, 0.0, 2.0),
                new GaussLobattoIntegral(1000, 1.0e-6, 1.0e-10).op(f, 0.0, 2.0));
        check.assertNoDifference();
    }

    private void interpolated(final String name, final Interpolation.Interpolator factory) {
        final Array x = new Array(new double[] {1.0, 2.0, 3.0, 4.0, 5.0, 6.0});
        final Array y = new Array(new double[] {1.0, 1.1, 2.0, 2.05, 2.1, 5.0});
        final Interpolation f = factory.interpolate(x, y);
        f.update();
        values(name, f.op(1.3), f.op(2.4), f.op(3.5), f.op(4.5), f.op(5.7));
    }

    @Test
    public void interpolations() {
        interpolated("log cubic", new LogCubic(DerivativeApprox.Spline));
        interpolated("log cubic, not monotonic", new LogCubic(DerivativeApprox.Spline, false));
        interpolated("log mixed", new LogMixedLinearCubic(2, Behavior.ShareRanges, DerivativeApprox.Spline, false));
        interpolated("mixed", new MixedLinearCubic(2, Behavior.ShareRanges, DerivativeApprox.Spline, false));
        final AbcdInterpolation abcd = new AbcdInterpolation(new Array(new double[] {0.5, 1.0, 2.0, 3.0, 5.0}),
                new Array(new double[] {0.20, 0.22, 0.21, 0.19, 0.17}), -0.02, 0.1, 0.6, 0.15, true, true, true, true);
        values("abcd, fixed", abcd.op(0.75), abcd.op(2.5), abcd.a(), abcd.b(), abcd.c(), abcd.d());
        check.assertNoDifference();
    }

    @Test
    public void refusals() {
        refused("convexity, price", () -> HullWhite.convexityBias(-1.0, 1.0, 1.25, 0.01, 0.1));
        refused("convexity, t", () -> HullWhite.convexityBias(95.0, -1.0, 1.25, 0.01, 0.1));
        refused("convexity, T", () -> HullWhite.convexityBias(95.0, 1.5, 1.25, 0.01, 0.1));
        refused("convexity, sigma", () -> HullWhite.convexityBias(95.0, 1.0, 1.25, -0.01, 0.1));
        refused("convexity, a", () -> HullWhite.convexityBias(95.0, 1.0, 1.25, 0.01, -0.1));

        final Date today = new Date(16, Month.September, 2015);
        final DayCounter dc = new Actual365Fixed();
        final Handle<Quote> spot = new Handle<>(new SimpleQuote(100.0));
        final Handle<YieldTermStructure> r = new Handle<>(new FlatForward(today, 0.02, dc));
        final Handle<HestonModel> heston = new Handle<>(
                new HestonModel(new HestonProcess(r, r, spot, 0.09, 1.0, 0.06, 0.4, -0.75)));
        final Handle<LocalVolTermStructure> vol = new Handle<>(new LocalConstantVol(today, 0.3, dc));
        refused("slv, scheme", () -> new HestonSLVFDMModel(vol, heston, new Date(16, Month.March, 2016),
                new HestonSLVFokkerPlanckFdmParams(51, 151, 500, 50, 100.0, 5, 2, 0.1, 1e-4, 10000, 1e-5, 1e-5,
                        0.0000025, 1.0, 0.1, 0.9, 1e-5, HestonSLVFokkerPlanckFdmParams.GreensFctAlgorithm.ZeroCorrelation,
                        TransformationType.Log, FdmSchemeDesc.CrankNicolson())).leverageFunction());
        check.assertNoDifference();
    }
}
