/*
 Copyright (C) 2016 Klaus Spanderen

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.pricingengines.barrier;

import java.util.ArrayList;
import java.util.List;
import org.jquantlib.QL;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonLocalVolatilityVarianceMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOp;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmHestonSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite;
import org.jquantlib.methods.finitedifferences.utilities.BoundaryCondition;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmDirichletBoundary;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.UncheckedCast;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.termstructures.LocalVolTermStructure;

/** Finite-difference engine for double knock-out barrier options in the Heston model, with optional leverage function. */
public class FdHestonDoubleBarrierEngine extends DoubleBarrierOption.EngineImpl {

    private final HestonModel model;
    private final int tGrid, xGrid, vGrid, dampingSteps;
    private final FdmSchemeDesc schemeDesc;
    private final LocalVolTermStructure leverageFct;
    private final double mixingFactor;

    /** Grids of 100 x 100 x 50 points, no damping and the Hundsdorfer scheme. */
    public FdHestonDoubleBarrierEngine(final HestonModel model) {
        this(model, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, null, 1.0);
    }

    /**
     * @param leverageFct  leverage function L(t, S), or {@code null} for the plain Heston model
     * @param mixingFactor factor on the volatility of the variance
     */
    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct,
            final double mixingFactor) {
        this.model = model;
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.vGrid = vGrid;
        this.dampingSteps = dampingSteps;
        this.schemeDesc = schemeDesc;
        this.leverageFct = leverageFct;
        this.mixingFactor = mixingFactor;
        model.addObserver(this);
    }

    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid) {
        this(model, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid, final int xGrid) {
        this(model, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid) {
        this(model, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonDoubleBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    @Override
    public void calculate() {
        final DoubleBarrierOption.ArgumentsImpl args = args();
        QL.require(args.barrierType == DoubleBarrierType.KnockOut, "only Knock-Out double barrier options are supported");

        // 1. Mesher
        final HestonProcess process = model.process();
        final double maturity = process.time(args.exercise.lastDate());

        // 1.1 The variance mesher
        final FdmHestonLocalVolatilityVarianceMesher vMesher = new FdmHestonLocalVolatilityVarianceMesher(vGrid,
                process, leverageFct, maturity, Math.max(5, tGrid / 50), 0.0001, mixingFactor);

        // 1.2 The equity mesher
        final StrikedTypePayoff payoff = UncheckedCast.to(StrikedTypePayoff.class, args.payoff);
        final Fdm1dMesher equityMesher = new FdmBlackScholesMesher(xGrid,
                FdmBlackScholesMesher.processHelper(process.s0(), process.dividendYield(), process.riskFreeRate(),
                        vMesher.volaEstimate()), maturity, payoff.strike(), JQuantMath.log(args.barrier_lo),
                JQuantMath.log(args.barrier_hi), 0.0001, 1.5, Constants.NULL_REAL, Constants.NULL_REAL, null);

        final FdmMesher mesher = new FdmMesherComposite(equityMesher, vMesher);

        // 2. Calculator
        final FdmLogInnerValue calculator = new FdmLogInnerValue(payoff, mesher, 0);

        // 3. No step conditions
        QL.require(args.exercise.type() == Exercise.Type.European, "only european style option are supported");
        final FdmStepConditionComposite conditions = new FdmStepConditionComposite(new ArrayList<>(),
                new FdmStepConditionComposite.Conditions());

        // 4. Boundary conditions
        final List< BoundaryCondition< FdmLinearOp > > boundaries = List.of(
                new FdmDirichletBoundary(mesher, args.rebate, 0, BoundaryCondition.Side.Lower),
                new FdmDirichletBoundary(mesher, args.rebate, 0, BoundaryCondition.Side.Upper));

        // 5. Solver
        final FdmHestonSolver solver = new FdmHestonSolver(process,
                new FdmSolverDesc(mesher, new FdmBoundaryConditionSet(boundaries), conditions, calculator, maturity, tGrid,
                        dampingSteps), schemeDesc, null, leverageFct, mixingFactor);

        final double spot = process.s0().currentLink().value();
        final double v0 = process.v0();
        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;
        r.value = solver.valueAt(spot, v0);
        r.greeks().delta = solver.deltaAt(spot, v0);
        r.greeks().gamma = solver.gammaAt(spot, v0);
        r.greeks().theta = solver.thetaAt(spot, v0);
    }
}
