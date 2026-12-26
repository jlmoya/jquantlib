/*
 Copyright (C) 2008 Andreas Gaida
 Copyright (C) 2008, 2009 Ralph Schreyer
 Copyright (C) 2008, 2009, 2015 Klaus Spanderen
 Copyright (C) 2015 Johannes Göttker-Schnetmann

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
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMultiStrikeMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonLocalVolatilityVarianceMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmHestonSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.jquantlib.methods.finitedifferences.utilities.FdmQuantoHelper;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.GenericModelEngine;
import org.jquantlib.pricingengines.UncheckedCast;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.termstructures.LocalVolTermStructure;

/**
 * Finite-difference engine for vanilla options in the Heston model, with optional cash dividends, quanto adjustment and
 * leverage function (stochastic local volatility).
 */
public class FdHestonVanillaEngine
        extends GenericModelEngine< HestonModel, OneAssetOption.Arguments, OneAssetOption.Results > {

    private final DividendSchedule dividends;
    private final int tGrid, xGrid, vGrid, dampingSteps;
    private final FdmSchemeDesc schemeDesc;
    private final LocalVolTermStructure leverageFct;
    private final FdmQuantoHelper quantoHelper;
    private final double mixingFactor;

    private double[] strikes = {};
    private final CachedStrikes cache = new CachedStrikes();

    /** Grids of 100 x 100 x 50 points, no damping and the Hundsdorfer scheme. */
    public FdHestonVanillaEngine(final HestonModel model) {
        this(model, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct,
            final double mixingFactor) {
        this(model, null, null, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, mixingFactor);
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid) {
        this(model, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid, final int xGrid) {
        this(model, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid) {
        this(model, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, dividends, null, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final LocalVolTermStructure leverageFct, final double mixingFactor) {
        this(model, dividends, null, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, mixingFactor);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends) {
        this(model, dividends, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid) {
        this(model, dividends, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid) {
        this(model, dividends, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid) {
        this(model, dividends, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps) {
        this(model, dividends, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final LocalVolTermStructure leverageFct) {
        this(model, dividends, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final LocalVolTermStructure leverageFct, final double mixingFactor) {
        this(model, null, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, mixingFactor);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper) {
        this(model, quantoHelper, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid) {
        this(model, quantoHelper, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid,
            final int xGrid) {
        this(model, quantoHelper, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid,
            final int xGrid, final int vGrid) {
        this(model, quantoHelper, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer(), (LocalVolTermStructure) null,
                1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps) {
        this(model, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final FdmQuantoHelper quantoHelper, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final LocalVolTermStructure leverageFct) {
        this(model, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    /**
     * @param dividends    cash dividends, or {@code null}
     * @param quantoHelper quanto adjustment, or {@code null}
     * @param leverageFct  leverage function L(t, S), or {@code null} for the plain Heston model
     * @param mixingFactor factor on the volatility of the variance
     */
    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct,
            final double mixingFactor) {
        super(model, new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        this.dividends = (dividends != null) ? dividends : new DividendSchedule();
        this.quantoHelper = quantoHelper;
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.vGrid = vGrid;
        this.dampingSteps = dampingSteps;
        this.schemeDesc = schemeDesc;
        this.leverageFct = leverageFct;
        this.mixingFactor = mixingFactor;
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper) {
        this(model, dividends, quantoHelper, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid) {
        this(model, dividends, quantoHelper, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid) {
        this(model, dividends, quantoHelper, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int vGrid) {
        this(model, dividends, quantoHelper, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps) {
        this(model, dividends, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer(),
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, dividends, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, schemeDesc,
                (LocalVolTermStructure) null, 1.0);
    }

    public FdHestonVanillaEngine(final HestonModel model, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final LocalVolTermStructure leverageFct) {
        this(model, dividends, quantoHelper, tGrid, xGrid, vGrid, dampingSteps, schemeDesc, leverageFct, 1.0);
    }

    /**
     * Grid, conditions and calculator for the current arguments; also used by the Bates engine.
     *
     * @param equityScaleFactor not used, as in C++
     */
    public FdmSolverDesc getSolverDesc(final double equityScaleFactor) {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;

        // 1. Mesher
        final HestonProcess process = model().process();
        final double maturity = process.time(args.exercise.lastDate());

        // 1.1 The variance mesher
        final FdmHestonLocalVolatilityVarianceMesher vMesher = new FdmHestonLocalVolatilityVarianceMesher(vGrid,
                process, leverageFct, maturity, Math.max(5, tGrid / 50), 0.0001, mixingFactor);

        // 1.2 The equity mesher
        final double strike = UncheckedCast.to(StrikedTypePayoff.class, args.payoff).strike();
        final GeneralizedBlackScholesProcess bsProcess = FdmBlackScholesMesher.processHelper(process.s0(),
                process.dividendYield(), process.riskFreeRate(), vMesher.volaEstimate());

        final Fdm1dMesher equityMesher;
        if ( strikes.length == 0 ) {
            equityMesher = new FdmBlackScholesMesher(xGrid, bsProcess, maturity, strike, Constants.NULL_REAL,
                    Constants.NULL_REAL, 0.0001, 2.0, strike, 0.1, dividends, quantoHelper, 0.0);
        } else {
            QL.require(dividends.isEmpty(), "multiple strikes engine does not work with discrete dividends");
            equityMesher = new FdmBlackScholesMultiStrikeMesher(xGrid, bsProcess, maturity, strikes, 0.0001, 1.5, strike,
                    0.075);
        }

        final FdmMesher mesher = new FdmMesherComposite(equityMesher, vMesher);

        // 2. Calculator
        final FdmLogInnerValue calculator = new FdmLogInnerValue(args.payoff, mesher, 0);

        // 3. Step conditions
        final FdmStepConditionComposite conditions = FdmStepConditionComposite.vanillaComposite(dividends, args.exercise,
                mesher, calculator, process.riskFreeRate().currentLink().referenceDate(),
                process.riskFreeRate().currentLink().dayCounter());

        // 4. No boundary conditions
        // 5. Solver
        return new FdmSolverDesc(mesher, new FdmBoundaryConditionSet(), conditions, calculator, maturity, tGrid,
                dampingSteps);
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;
        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;

        if ( cache.copyTo(args, r) ) {
            QL.require(dividends.isEmpty(), "multiple strikes engine does not work with discrete dividends");
            return;
        }

        final HestonProcess process = model().process();
        final FdmHestonSolver solver = new FdmHestonSolver(process, getSolverDesc(1.5), schemeDesc, quantoHelper,
                leverageFct, mixingFactor);

        final double v0 = process.v0();
        final double spot = process.s0().currentLink().value();

        r.value = solver.valueAt(spot, v0);
        r.greeks().delta = solver.deltaAt(spot, v0);
        r.greeks().gamma = solver.gammaAt(spot, v0);
        r.greeks().theta = solver.thetaAt(spot, v0);

        final StrikedTypePayoff payoff = UncheckedCast.to(StrikedTypePayoff.class, args.payoff);
        cache.clear();
        for ( final double strike : strikes ) {
            final double d = payoff.strike() / strike;
            cache.add(args.exercise, payoff.optionType(), strike, solver.valueAt(spot * d, v0) / d,
                    solver.deltaAt(spot * d, v0), solver.gammaAt(spot * d, v0) * d, solver.thetaAt(spot * d, v0) / d);
        }
    }

    @Override
    public void update() {
        cache.clear();
        super.update();
    }

    /** Lets one solution serve options that only differ in their strike, for the strikes given here. */
    public void enableMultipleStrikesCaching(final double[] strikes) {
        this.strikes = strikes.clone();
        cache.clear();
    }
}
