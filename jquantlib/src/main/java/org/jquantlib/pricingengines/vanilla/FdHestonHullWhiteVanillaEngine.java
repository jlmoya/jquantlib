/*
 Copyright (C) 2009 Klaus Spanderen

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
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMultiStrikeMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonVarianceMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.FdmSimpleProcess1dMesher;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmHestonHullWhiteSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.GenericModelEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;

/** Finite-difference engine for vanilla options in the Heston model with Hull-White interest rates. */
public class FdHestonHullWhiteVanillaEngine
        extends GenericModelEngine< HestonModel, OneAssetOption.Arguments, OneAssetOption.Results > {

    private final HullWhiteProcess hwProcess;
    private final DividendSchedule dividends;
    private final double corrEquityShortRate;
    private final int tGrid, xGrid, vGrid, rGrid, dampingSteps;
    private final FdmSchemeDesc schemeDesc;
    private final boolean controlVariate;

    private double[] strikes = {};
    private final CachedStrikes cache = new CachedStrikes();

    /** Grids of 50 x 100 x 40 x 20 points, no damping, with control variate and the Hundsdorfer scheme. */
    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate) {
        this(model, hwProcess, corrEquityShortRate, 50, 100, 40, 20, 0, true, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid, final int xGrid, final int vGrid, final int rGrid,
            final int dampingSteps, final boolean controlVariate, final FdmSchemeDesc schemeDesc) {
        this(model, hwProcess, null, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, dampingSteps, controlVariate,
                schemeDesc);
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid) {
        this(model, hwProcess, corrEquityShortRate, tGrid, 100, 40, 20, 0, true, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid, final int xGrid) {
        this(model, hwProcess, corrEquityShortRate, tGrid, xGrid, 40, 20, 0, true, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid, final int xGrid, final int vGrid) {
        this(model, hwProcess, corrEquityShortRate, tGrid, xGrid, vGrid, 20, 0, true, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid, final int xGrid, final int vGrid, final int rGrid) {
        this(model, hwProcess, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, 0, true, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid, final int xGrid, final int vGrid, final int rGrid,
            final int dampingSteps) {
        this(model, hwProcess, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, dampingSteps, true,
                FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final double corrEquityShortRate, final int tGrid, final int xGrid, final int vGrid, final int rGrid,
            final int dampingSteps, final boolean controlVariate) {
        this(model, hwProcess, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, dampingSteps, controlVariate,
                FdmSchemeDesc.Hundsdorfer());
    }

    /**
     * @param dividends      cash dividends, or {@code null}
     * @param controlVariate whether to correct with the difference between the analytic and the finite-difference value
     *                       of the European option in the plain Heston model
     */
    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid, final int xGrid,
            final int vGrid, final int rGrid, final int dampingSteps, final boolean controlVariate,
            final FdmSchemeDesc schemeDesc) {
        super(model, new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        this.hwProcess = hwProcess;
        this.dividends = (dividends != null) ? dividends : new DividendSchedule();
        this.corrEquityShortRate = corrEquityShortRate;
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.vGrid = vGrid;
        this.rGrid = rGrid;
        this.dampingSteps = dampingSteps;
        this.controlVariate = controlVariate;
        this.schemeDesc = schemeDesc;
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate) {
        this(model, hwProcess, dividends, corrEquityShortRate, 50, 100, 40, 20, 0, true, FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid) {
        this(model, hwProcess, dividends, corrEquityShortRate, tGrid, 100, 40, 20, 0, true,
                FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid, final int xGrid) {
        this(model, hwProcess, dividends, corrEquityShortRate, tGrid, xGrid, 40, 20, 0, true,
                FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid, final int xGrid,
            final int vGrid) {
        this(model, hwProcess, dividends, corrEquityShortRate, tGrid, xGrid, vGrid, 20, 0, true,
                FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid, final int xGrid,
            final int vGrid, final int rGrid) {
        this(model, hwProcess, dividends, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, 0, true,
                FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid, final int xGrid,
            final int vGrid, final int rGrid, final int dampingSteps) {
        this(model, hwProcess, dividends, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, dampingSteps, true,
                FdmSchemeDesc.Hundsdorfer());
    }

    public FdHestonHullWhiteVanillaEngine(final HestonModel model, final HullWhiteProcess hwProcess,
            final DividendSchedule dividends, final double corrEquityShortRate, final int tGrid, final int xGrid,
            final int vGrid, final int rGrid, final int dampingSteps, final boolean controlVariate) {
        this(model, hwProcess, dividends, corrEquityShortRate, tGrid, xGrid, vGrid, rGrid, dampingSteps,
                controlVariate, FdmSchemeDesc.Hundsdorfer());
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;
        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;

        // 1. Cache lookup for precalculated results
        if ( cache.copyTo(args, r) ) {
            QL.require(dividends.isEmpty(), "multiple strikes engine does not work with discrete dividends");
            return;
        }

        // 2. Mesher
        final HestonProcess process = model().process();
        final double maturity = process.time(args.exercise.lastDate());

        // 2.1 The variance mesher
        final FdmHestonVarianceMesher vMesher = new FdmHestonVarianceMesher(vGrid, process, maturity,
                Math.max(5, tGrid / 50), 0.0001);

        // 2.2 The equity mesher
        QL.require(args.payoff instanceof StrikedTypePayoff, "wrong payoff type given");
        final StrikedTypePayoff payoff = (StrikedTypePayoff) args.payoff;
        final GeneralizedBlackScholesProcess bsProcess = FdmBlackScholesMesher.processHelper(process.s0(),
                process.dividendYield(), process.riskFreeRate(), vMesher.volaEstimate());

        final Fdm1dMesher equityMesher;
        if ( strikes.length == 0 ) {
            equityMesher = new FdmBlackScholesMesher(xGrid, bsProcess, maturity, payoff.strike(), Constants.NULL_REAL,
                    Constants.NULL_REAL, 0.0001, 1.5, payoff.strike(), 0.1, dividends);
        } else {
            QL.require(dividends.isEmpty(), "multiple strikes engine does not work with discrete dividends");
            equityMesher = new FdmBlackScholesMultiStrikeMesher(xGrid, bsProcess, maturity, strikes, 0.0001, 1.5,
                    payoff.strike(), 0.075);
        }

        // 2.3 The short rate mesher
        final Fdm1dMesher shortRateMesher = new FdmSimpleProcess1dMesher(rGrid,
                new OrnsteinUhlenbeckProcess(hwProcess.a(), hwProcess.sigma()), maturity);

        final FdmMesher mesher = new FdmMesherComposite(equityMesher, vMesher, shortRateMesher);

        // 3. Calculator
        final FdmLogInnerValue calculator = new FdmLogInnerValue(args.payoff, mesher, 0);

        // 4. Step conditions
        final FdmStepConditionComposite conditions = FdmStepConditionComposite.vanillaComposite(dividends, args.exercise,
                mesher, calculator, process.riskFreeRate().currentLink().referenceDate(),
                process.riskFreeRate().currentLink().dayCounter());

        // 5. No boundary conditions
        // 6. Solver
        final FdmHestonHullWhiteSolver solver = new FdmHestonHullWhiteSolver(process, hwProcess, corrEquityShortRate,
                new FdmSolverDesc(mesher, new FdmBoundaryConditionSet(), conditions, calculator, maturity, tGrid,
                        dampingSteps), schemeDesc);

        final double spot = process.s0().currentLink().value();
        final double v0 = process.v0();
        r.value = solver.valueAt(spot, v0, 0.0);
        r.greeks().delta = solver.deltaAt(spot, v0, 0.0, spot * 0.01);
        r.greeks().gamma = solver.gammaAt(spot, v0, 0.0, spot * 0.01);
        r.greeks().theta = solver.thetaAt(spot, v0, 0.0);

        cache.clear();
        for ( final double strike : strikes ) {
            final double d = payoff.strike() / strike;
            cache.add(args.exercise, payoff.optionType(), strike, solver.valueAt(spot * d, v0, 0.0) / d,
                    solver.deltaAt(spot * d, v0, 0.0, spot * d * 0.01),
                    solver.gammaAt(spot * d, v0, 0.0, spot * d * 0.01) * d, solver.thetaAt(spot * d, v0, 0.0) / d);
        }

        if ( controlVariate ) {
            final AnalyticHestonEngine analyticEngine = new AnalyticHestonEngine(model(), 164);
            final FdHestonVanillaEngine fdEngine = new FdHestonVanillaEngine(model(), tGrid, xGrid, vGrid, dampingSteps,
                    schemeDesc);
            fdEngine.enableMultipleStrikesCaching(strikes);
            final Exercise exercise = new EuropeanExercise(args.exercise.lastDate());

            r.value += bias(new VanillaOption(payoff, exercise), analyticEngine, fdEngine);
            for ( int i = 0; i < strikes.length; ++i ) {
                cache.correct(i, bias(new VanillaOption(new PlainVanillaPayoff(payoff.optionType(), strikes[i]), exercise),
                        analyticEngine, fdEngine));
            }
        }
    }

    private static double bias(final VanillaOption option, final AnalyticHestonEngine analyticEngine,
            final FdHestonVanillaEngine fdEngine) {
        option.setPricingEngine(analyticEngine);
        final double analyticNPV = option.NPV();
        option.setPricingEngine(fdEngine);
        return analyticNPV - option.NPV();
    }

    @Override
    public void update() {
        cache.clear();
        super.update();
    }

    /** Lets one solution serve options that only differ in their strike, for the strikes given here. */
    public void enableMultipleStrikesCaching(final double[] strikes) {
        this.strikes = strikes.clone();
        update();
    }
}
