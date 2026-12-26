/*
 Copyright (C) 2008 Andreas Gaida
 Copyright (C) 2008, 2009 Ralph Schreyer
 Copyright (C) 2008, 2009 Klaus Spanderen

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
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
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
import org.jquantlib.methods.finitedifferences.utilities.FdmDividendHandler;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.UncheckedCast;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.termstructures.LocalVolTermStructure;

/** Finite-difference engine for barrier options in the Heston model, with optional cash dividends and leverage function. */
public class FdHestonBarrierEngine extends BarrierOption.EngineImpl {

    private final HestonModel model;
    private final DividendSchedule dividends;
    private final int tGrid, xGrid, vGrid, dampingSteps;
    private final FdmSchemeDesc schemeDesc;
    private final LocalVolTermStructure leverageFct;
    private final double mixingFactor;

    /** Grids of 100 x 100 x 50 points, no damping and the Hundsdorfer scheme. */
    public FdHestonBarrierEngine(final HestonModel model) {
        this(model, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    /** No damping and the Hundsdorfer scheme. */
    public FdHestonBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid) {
        this(model, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct,
            final double mixingFactor) {
        this(model, null, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, mixingFactor);
    }

    public FdHestonBarrierEngine(final HestonModel model, final int tGrid) {
        this(model, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final int tGrid, final int xGrid) {
        this(model, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, dividends, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, null, 1.0);
    }

    /**
     * @param dividends    cash dividends, or {@code null}
     * @param leverageFct  leverage function L(t, S), or {@code null} for the plain Heston model
     * @param mixingFactor factor on the volatility of the variance
     */
    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final LocalVolTermStructure leverageFct, final double mixingFactor) {
        this.model = model;
        this.dividends = (dividends != null) ? dividends : new DividendSchedule();
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.vGrid = vGrid;
        this.dampingSteps = dampingSteps;
        this.schemeDesc = schemeDesc;
        this.leverageFct = leverageFct;
        this.mixingFactor = mixingFactor;
        model.addObserver(this);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends) {
        this(model, dividends, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid) {
        this(model, dividends, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid) {
        this(model, dividends, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid) {
        this(model, dividends, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps) {
        this(model, dividends, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonBarrierEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final LocalVolTermStructure leverageFct) {
        this(model, dividends, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    @Override
    public void calculate() {
        final BarrierOption.ArgumentsImpl args = (BarrierOption.ArgumentsImpl) arguments_;

        // 1. Mesher
        final HestonProcess process = model.process();
        final double maturity = process.time(args.exercise.lastDate());

        // 1.1 The variance mesher
        final FdmHestonLocalVolatilityVarianceMesher vMesher = new FdmHestonLocalVolatilityVarianceMesher(vGrid,
                process, leverageFct, maturity, Math.max(5, tGrid / 50), 0.0001, mixingFactor);

        // 1.2 The equity mesher
        final StrikedTypePayoff payoff = UncheckedCast.to(StrikedTypePayoff.class, args.payoff);
        final boolean down = args.barrierType == BarrierType.DownIn || args.barrierType == BarrierType.DownOut;
        final double bound = JQuantMath.log(args.barrier);
        final Fdm1dMesher equityMesher = new FdmBlackScholesMesher(xGrid,
                FdmBlackScholesMesher.processHelper(process.s0(), process.dividendYield(), process.riskFreeRate(),
                        vMesher.volaEstimate()), maturity, payoff.strike(), down ? bound : Constants.NULL_REAL,
                down ? Constants.NULL_REAL : bound, 0.0001, 1.5, Constants.NULL_REAL, Constants.NULL_REAL, dividends);

        final FdmMesher mesher = new FdmMesherComposite(equityMesher, vMesher);

        // 2. Calculator
        final FdmLogInnerValue calculator = new FdmLogInnerValue(payoff, mesher, 0);

        // 3. Step conditions: one stopping time per dividend
        QL.require(args.exercise.type() == Exercise.Type.European, "only european style option are supported");
        final FdmStepConditionComposite.Conditions stepConditions = new FdmStepConditionComposite.Conditions();
        final List< List< Double > > stoppingTimes = new ArrayList<>();
        if ( !dividends.isEmpty() ) {
            final FdmDividendHandler dividendCondition = new FdmDividendHandler(dividends, mesher,
                    process.riskFreeRate().currentLink().referenceDate(),
                    process.riskFreeRate().currentLink().dayCounter(), 0);
            stepConditions.add(dividendCondition);
            stoppingTimes.add(dividendCondition.dividendTimes().stream().map(t -> Math.min(maturity, t)).toList());
        }
        final FdmStepConditionComposite conditions = new FdmStepConditionComposite(stoppingTimes, stepConditions);

        // 4. Boundary conditions
        final List< BoundaryCondition< FdmLinearOp > > boundaries = List.of(new FdmDirichletBoundary(mesher, args.rebate, 0,
                down ? BoundaryCondition.Side.Lower : BoundaryCondition.Side.Upper));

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

        // 6. An in-barrier option is a vanilla option plus the rebate less the out-barrier option. As in C++, neither
        //    the vanilla option nor the rebate uses the leverage function or the mixing factor.
        if ( args.barrierType == BarrierType.DownIn || args.barrierType == BarrierType.UpIn ) {
            final VanillaOption vanillaOption = new VanillaOption(payoff, args.exercise);
            vanillaOption.setPricingEngine(
                    new FdHestonVanillaEngine(model, dividends, tGrid, xGrid, vGrid, dampingSteps, schemeDesc));

            final BarrierOption rebateOption = new BarrierOption(args.barrierType, args.barrier, args.rebate, payoff,
                    args.exercise);
            rebateOption.setPricingEngine(
                    new FdHestonRebateEngine(model, dividends, tGrid, Math.max(20, xGrid / 4), Math.max(10, vGrid / 4),
                            (dampingSteps > 0) ? Math.min(1, dampingSteps / 2) : 0, schemeDesc));

            r.value = vanillaOption.NPV() + rebateOption.NPV() - r.value;
            r.greeks().delta = vanillaOption.delta() + rebateOption.delta() - r.greeks().delta;
            r.greeks().gamma = vanillaOption.gamma() + rebateOption.gamma() - r.greeks().gamma;
            r.greeks().theta = vanillaOption.theta() + rebateOption.theta() - r.greeks().theta;
        }
    }
}
