/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.finitedifferences;

import java.util.ArrayList;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.finitedifferences.FdmExtendedOrnsteinUhlenbeckOp;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.finitedifferences.StandardFiniteDifferenceModel;
import org.jquantlib.methods.finitedifferences.TridiagonalOperator;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.Fdm2dBlackScholesOp;
import org.jquantlib.methods.finitedifferences.operators.FdmBatesOp;
import org.jquantlib.methods.finitedifferences.operators.FdmCIROp;
import org.jquantlib.methods.finitedifferences.operators.FdmHestonFwdOp;
import org.jquantlib.methods.finitedifferences.operators.FdmHestonHullWhiteOp;
import org.jquantlib.methods.finitedifferences.operators.FdmHestonOp;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpComposite;
import org.jquantlib.methods.finitedifferences.operators.FdmOrnsteinUhlenbeckOp;
import org.jquantlib.methods.finitedifferences.operators.FdmSabrOp;
import org.jquantlib.methods.finitedifferences.operators.FdmSquareRootFwdOp;
import org.jquantlib.methods.finitedifferences.operators.NinePointLinearOp;
import org.jquantlib.methods.finitedifferences.operators.TripleBandLinearOp;
import org.jquantlib.methods.finitedifferences.utilities.BoundaryCondition;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmTimeDepDirichletBoundary;
import org.jquantlib.methods.finitedifferences.utilities.GBSMRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.SmileSectionRNDCalculator;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * What the finite-difference classes say when they refuse their arguments, against C++. Reference:
 * {@code migration-harness/cpp/probes/methods/finitedifferences/finite_difference_messages_probe.cpp}.
 */
public class FiniteDifferenceMessagesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader
            .load("methods/finitedifferences/finite_difference_messages");

    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date saved;

    @Before
    public void setUp() {
        saved = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(saved);
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private static Array ones(final int size) {
        return new Array(size).fill(1.0);
    }

    private static TridiagonalOperator tridiagonal(final double first, final double second) {
        final TridiagonalOperator op = new TridiagonalOperator(3);
        op.setFirstRow(first, 1.0);
        op.setMidRow(1, 1.0, second, 1.0);
        op.setLastRow(1.0, 4.0);
        return op;
    }

    @Test
    public void tridiagonalOperators() {
        refused("tridiagonal, one row", () -> new TridiagonalOperator(1));
        refused("tridiagonal, low", () -> new TridiagonalOperator(new Array(3), new Array(3), new Array(2)));
        refused("tridiagonal, high", () -> new TridiagonalOperator(new Array(2), new Array(3), new Array(1)));
        refused("tridiagonal, middle row 0", () -> tridiagonal(4.0, 4.0).setMidRow(0, 1.0, 1.0, 1.0));
        refused("tridiagonal, middle row 2", () -> tridiagonal(4.0, 4.0).setMidRow(2, 1.0, 1.0, 1.0));
        refused("tridiagonal, apply without rows", () -> new TridiagonalOperator().applyTo(new Array(3)));
        refused("tridiagonal, apply", () -> tridiagonal(4.0, 4.0).applyTo(new Array(4)));
        refused("tridiagonal, solve without rows", () -> new TridiagonalOperator().solveFor(new Array(3)));
        refused("tridiagonal, solve", () -> tridiagonal(4.0, 4.0).solveFor(new Array(2)));
        refused("tridiagonal, solve", () -> tridiagonal(4.0, 4.0).solveFor(new double[2]));
        refused("tridiagonal, solve", () -> tridiagonal(4.0, 4.0).solveFor(new Array(2), new Array(3)));
        refused("tridiagonal, first element", () -> tridiagonal(0.0, 4.0).solveFor(ones(3)));
        refused("tridiagonal, first element almost zero", () -> tridiagonal(1.0e-30, 4.0).solveFor(ones(3)));
        refused("tridiagonal, first element almost zero",
                () -> tridiagonal(1.0e-30, 4.0).solveFor(new double[] {1.0, 1.0, 1.0}));
        refused("tridiagonal, singular", () -> tridiagonal(2.0, 0.5).solveFor(ones(3)));
        refused("tridiagonal, SOR without rows", () -> new TridiagonalOperator().SOR(new Array(3), 1.0e-4));
        refused("tridiagonal, SOR", () -> tridiagonal(4.0, 4.0).SOR(new Array(2), 1.0e-4));
        refused("tridiagonal, SOR, tolerance", () -> {
            final TridiagonalOperator op = new TridiagonalOperator(2);
            op.setFirstRow(1.0, 1.0);
            op.setLastRow(1.0, 1.0);
            op.SOR(new Array(new double[] {1.0, 0.0}), 1.0e-4);
        });
        refused("model, backwards", () -> new StandardFiniteDifferenceModel(tridiagonal(4.0, 4.0), new ArrayList<>())
                .rollback(ones(3), 0.25, 0.5, 2));
        check.assertNoDifference();
    }

    private static FdmMesher mesher(final double from2, final double to2) {
        return new FdmMesherComposite(new Uniform1dMesher(4.0, 5.2, 5), new Uniform1dMesher(from2, to2, 4));
    }

    private static FdmMesher mesher3() {
        return new FdmMesherComposite(new Uniform1dMesher(4.0, 5.2, 5), new Uniform1dMesher(0.01, 0.1, 4),
                new Uniform1dMesher(-0.1, 0.1, 3));
    }

    private static Handle<YieldTermStructure> flat(final double r) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), r, new Actual365Fixed()));
    }

    private static Handle<Quote> spot() {
        return new Handle<Quote>(new SimpleQuote(100.0));
    }

    private static GeneralizedBlackScholesProcess process(final BlackVolTermStructure vol) {
        return new GeneralizedBlackScholesProcess(spot(), flat(0.01), flat(0.03), new Handle<>(vol));
    }

    private static GeneralizedBlackScholesProcess process(final double vol) {
        return process(new BlackConstantVol(TODAY.clone(), new NullCalendar(), vol, new Actual365Fixed()));
    }

    private static HestonProcess heston() {
        return new HestonProcess(flat(0.03), flat(0.01), spot(), 0.04, 1.5, 0.05, 0.4, -0.6);
    }

    private void directions(final String name, final FdmLinearOpComposite op, final int size, final int direction) {
        refused(name + ", apply", () -> op.applyDirection(direction, ones(size)));
        refused(name + ", solve", () -> op.solveSplitting(direction, ones(size), 0.5));
    }

    /** Nothing else than what has to be written. */
    private static final class PlainOperator implements FdmLinearOpComposite {
        @Override
        public int size() {
            return 1;
        }

        @Override
        public void setTime(final double t1, final double t2) {
            // the same at every time
        }

        @Override
        public Array apply(final Array r) {
            return r;
        }

        @Override
        public Array applyMixed(final Array r) {
            return r;
        }

        @Override
        public Array applyDirection(final int direction, final Array r) {
            return r;
        }

        @Override
        public Array solveSplitting(final int direction, final Array r, final double s) {
            return r;
        }

        @Override
        public Array preconditioner(final Array r, final double dt) {
            return r;
        }
    }

    @Test
    public void operators() {
        final FdmMesher variance = mesher(0.01, 0.1);
        final FdmHestonOp hestonOp = new FdmHestonOp(variance, heston());
        hestonOp.setTime(0.1, 0.2);
        directions("Heston", hestonOp, 20, 2);
        final FdmHestonFwdOp fwdOp = new FdmHestonFwdOp(variance, heston());
        fwdOp.setTime(0.1, 0.2);
        directions("Heston forward", fwdOp, 20, 2);
        final HullWhiteProcess hullWhite = new HullWhiteProcess(flat(0.03), 0.1, 0.01);
        final FdmHestonHullWhiteOp hhwOp = new FdmHestonHullWhiteOp(mesher3(), heston(), hullWhite, 0.3);
        hhwOp.setTime(0.1, 0.2);
        directions("Heston Hull-White", hhwOp, 60, 3);
        refused("Heston Hull-White, correlation",
                () -> new FdmHestonHullWhiteOp(mesher3(), heston(), hullWhite, 0.9));
        final FdmSabrOp sabrOp = new FdmSabrOp(mesher(-2.0, 0.0), flat(0.03).currentLink(), 100.0, 0.3, 0.5, 0.4,
                -0.2);
        sabrOp.setTime(0.1, 0.2);
        directions("SABR", sabrOp, 20, 2);
        final Fdm2dBlackScholesOp twoAssets = new Fdm2dBlackScholesOp(mesher(4.0, 5.2), process(0.2), process(0.3),
                0.4, 1.0);
        twoAssets.setTime(0.1, 0.2);
        directions("two assets", twoAssets, 20, 2);
        final FdmCIROp cirOp = new FdmCIROp(mesher(0.01, 0.1), new CoxIngersollRossProcess(0.2, 0.1, 0.05, 0.04),
                process(0.2), 0.3, 100.0);
        cirOp.setTime(0.1, 0.2);
        directions("CIR", cirOp, 20, 2);

        // the curve ends after a year
        final YieldTermStructure curve = new InterpolatedDiscountCurve<>(LogLinear.class,
                new Date[] {TODAY.clone(), TODAY.add(365)}, new double[] {1.0, 0.97}, new Actual365Fixed());
        final FdmMesher line = new FdmMesherComposite(new Uniform1dMesher(-0.5, 0.5, 5));
        refused("Ornstein-Uhlenbeck, after the end of the curve",
                () -> new FdmOrnsteinUhlenbeckOp(line, new OrnsteinUhlenbeckProcess(1.0, 0.2), curve)
                        .setTime(1.5, 2.0));
        refused("extended Ornstein-Uhlenbeck, after the end of the curve",
                () -> new FdmExtendedOrnsteinUhlenbeckOp(line,
                        new ExtendedOrnsteinUhlenbeckProcess(1.0, 0.2, 0.0, x -> x), curve,
                        new FdmBoundaryConditionSet()).setTime(1.5, 2.0));

        final BatesProcess bates = new BatesProcess(flat(0.03), flat(0.01), spot(), 0.04, 1.5, 0.05, 0.4, -0.6, 0.3,
                -0.1, 0.2);
        final FdmBatesOp batesOp = new FdmBatesOp(variance, bates, new FdmBoundaryConditionSet(), 12);
        refused("Bates, matrix", batesOp::toMatrix);
        refused("Bates, matrices", batesOp::toMatrixDecomp);
        final FdmBoundaryConditionSet timeDependent = new FdmBoundaryConditionSet();
        timeDependent.add(new FdmTimeDepDirichletBoundary(variance, t -> 1.0, 0, BoundaryCondition.Side.Upper));
        final FdmBatesOp other = new FdmBatesOp(variance, bates, timeDependent, 12);
        other.setTime(0.1, 0.2);
        refused("Bates, boundary that is not constant", () -> other.apply(ones(20)));
        refused("matrices that nobody wrote", () -> new PlainOperator().toMatrixDecomp());
        refused("matrix that nobody wrote", () -> new PlainOperator().toMatrix());
        refused("matrix that nobody wrote", () -> new PlainOperator().toSparseMatrix());

        final FdmSquareRootFwdOp rootOp = new FdmSquareRootFwdOp(
                new FdmMesherComposite(new Uniform1dMesher(0.01, 0.1, 5)), 1.5, 0.05, 0.4, 0);
        refused("square root, index", () -> rootOp.v(7));
        refused("nine points", () -> new NinePointLinearOp(0, 1, variance).apply(new Array(19)));
        refused("three bands", () -> new TripleBandLinearOp(0, variance).apply(new Array(19)));
        refused("three bands, solve",
                () -> new TripleBandLinearOp(0, variance).solveSplitting(new Array(19), 1.0, 1.0));
        refused("three bands, multiply", () -> new TripleBandLinearOp(0, variance).multR(new Array(19)));
        check.assertNoDifference();
    }

    @Test
    public void meshers() {
        final double none = Constants.NULL_REAL;
        refused("mesher, end", () -> new Concentrating1dMesher(1.0, 1.0, 10));
        refused("mesher, point", () -> new Concentrating1dMesher(0.0, 1.0, 10, 1.5, 0.1));
        refused("mesher, density", () -> new Concentrating1dMesher(0.0, 1.0, 10, 0.5, -0.1));
        refused("mesher, density without point", () -> new Concentrating1dMesher(0.0, 1.0, 10, none, -0.1));
        refused("mesher, no density", () -> new Concentrating1dMesher(0.0, 1.0, 10, 0.5, none));
        refused("mesher, no density",
                () -> new Concentrating1dMesher(0.0, 1.0, 10, 0.5, Concentrating1dMesher.NULL_REAL));
        refused("mesher, no point", () -> new Concentrating1dMesher(0.0, 1.0, 10, none, none, true));
        check.assertNoDifference();
    }

    @Test
    public void utilities() {
        final FdmMesher variance = mesher(0.01, 0.1);
        refused("boundary, wrong size", () -> {
            final FdmTimeDepDirichletBoundary boundary = FdmTimeDepDirichletBoundary.withValuesAlong(variance,
                    t -> ones(3), 0, BoundaryCondition.Side.Lower);
            boundary.setTime(0.5);
            boundary.applyAfterApplying(new Array(20));
        });
        refused("boundary, no values",
                () -> new FdmTimeDepDirichletBoundary(variance, null, 0, BoundaryCondition.Side.Lower).setTime(0.5));
        refused("smile without level",
                () -> new SmileSectionRNDCalculator(new FlatSmileSection(1.0, 0.2, new Actual365Fixed()))
                        .invcdf(0.5, 1.0));
        final Matrix vols = new Matrix(new double[][] {{5.0}, {0.2}, {0.2}});
        final BlackVarianceSurface surface = new BlackVarianceSurface(TODAY.clone(), new Date[] {TODAY.add(365)},
                new Array(new double[] {1.0e-6, 100.0, 1.0e6}), vols, new Actual365Fixed());
        surface.enableExtrapolation();
        refused("no interval", () -> new GBSMRNDCalculator(process(surface)).invcdf(1.0e-3, 1.0));
        check.assertNoDifference();
    }
}
