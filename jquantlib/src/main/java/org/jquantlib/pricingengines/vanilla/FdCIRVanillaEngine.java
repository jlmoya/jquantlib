/*
 Copyright (C) 2020 Lew Wei Hao
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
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
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.*;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmCIRSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.jquantlib.methods.finitedifferences.utilities.FdmQuantoHelper;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.time.Date;

/**
 * Finite-differences vanilla-option engine with stochastic short rate (Cox-Ingersoll-Ross) and Black-Scholes equity
 * dynamics.
 * <p>
 * Java port of v1.42.1 {@code ql/pricingengines/vanilla/fdcirvanillaengine.{hpp,cpp}}.
 * <p>
 * The 2-D PDE is rolled back on a (log-S, r) grid using a configurable ADI scheme (default ModifiedHundsdorfer per
 * C++). Greeks {@code delta}, {@code gamma}, and {@code theta} come from the bicubic-spline derivatives of
 * {@link FdmCIRSolver} in log-spot space (with the chain-rule jacobian applied for delta/gamma).
 *
 */
public class FdCIRVanillaEngine extends OneAssetOption.EngineImpl {

    private final CoxIngersollRossProcess cirProcess;
    private final GeneralizedBlackScholesProcess bsProcess;
    private final DividendSchedule dividends;
    private final int tGrid, xGrid, rGrid, dampingSteps;
    private final double rho;
    private final FdmSchemeDesc schemeDesc;
    private final FdmQuantoHelper quantoHelper;

    private final OneAssetOption.ArgumentsImpl a;
    private final OneAssetOption.ResultsImpl r;
    private final Option.GreeksImpl greeks;

    // ----------------------------------------------------------------
    // constructors
    // ----------------------------------------------------------------

    /** Full constructor without dividends. */
    public FdCIRVanillaEngine(final CoxIngersollRossProcess cirProcess, final GeneralizedBlackScholesProcess bsProcess,
            final int tGrid, final int xGrid, final int rGrid, final int dampingSteps, final double rho,
            final FdmSchemeDesc schemeDesc) {
        this(cirProcess, bsProcess, null, tGrid, xGrid, rGrid, dampingSteps, rho, schemeDesc, null);
    }

    /**
     * @param dividends    cash dividends, or {@code null}
     * @param quantoHelper quanto adjustment, or {@code null}; as in C++ it only shapes the equity grid
     */
    public FdCIRVanillaEngine(final CoxIngersollRossProcess cirProcess, final GeneralizedBlackScholesProcess bsProcess,
            final DividendSchedule dividends, final int tGrid, final int xGrid, final int rGrid, final int dampingSteps,
            final double rho, final FdmSchemeDesc schemeDesc, final FdmQuantoHelper quantoHelper) {
        super();
        QL.require(cirProcess != null, "null CIR process");
        QL.require(bsProcess != null, "null BS process");
        QL.require(schemeDesc != null, "null scheme descriptor");

        this.cirProcess = cirProcess;
        this.bsProcess = bsProcess;
        this.dividends = (dividends != null) ? dividends : new DividendSchedule();
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.rGrid = rGrid;
        this.dampingSteps = dampingSteps;
        this.rho = rho;
        this.schemeDesc = schemeDesc;
        this.quantoHelper = quantoHelper;

        this.a = (OneAssetOption.ArgumentsImpl) arguments_;
        this.r = (OneAssetOption.ResultsImpl) results_;
        this.greeks = this.r.greeks();
    }

    public FdCIRVanillaEngine(final CoxIngersollRossProcess cirProcess,
            final GeneralizedBlackScholesProcess bsProcess, final int tGrid, final int xGrid, final int rGrid,
            final int dampingSteps, final double rho) {
        this(cirProcess, bsProcess, (DividendSchedule) null, tGrid, xGrid, rGrid, dampingSteps, rho,
                FdmSchemeDesc.ModifiedHundsdorfer(), (FdmQuantoHelper) null);
    }

    public FdCIRVanillaEngine(final CoxIngersollRossProcess cirProcess,
            final GeneralizedBlackScholesProcess bsProcess, final int tGrid, final int xGrid, final int rGrid,
            final int dampingSteps, final double rho, final FdmSchemeDesc schemeDesc,
            final FdmQuantoHelper quantoHelper) {
        this(cirProcess, bsProcess, (DividendSchedule) null, tGrid, xGrid, rGrid, dampingSteps, rho, schemeDesc,
                quantoHelper);
    }

    public FdCIRVanillaEngine(final CoxIngersollRossProcess cirProcess,
            final GeneralizedBlackScholesProcess bsProcess, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int rGrid, final int dampingSteps, final double rho) {
        this(cirProcess, bsProcess, dividends, tGrid, xGrid, rGrid, dampingSteps, rho,
                FdmSchemeDesc.ModifiedHundsdorfer(), (FdmQuantoHelper) null);
    }

    public FdCIRVanillaEngine(final CoxIngersollRossProcess cirProcess,
            final GeneralizedBlackScholesProcess bsProcess, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int rGrid, final int dampingSteps, final double rho,
            final FdmSchemeDesc schemeDesc) {
        this(cirProcess, bsProcess, dividends, tGrid, xGrid, rGrid, dampingSteps, rho, schemeDesc,
                (FdmQuantoHelper) null);
    }

    // ----------------------------------------------------------------
    // public solver descriptor (mirrors C++ getSolverDesc)
    // ----------------------------------------------------------------

    /**
     * Build the {@link FdmSolverDesc} for the configured grid sizes.
     *
     * @param equityScaleFactor not used, as in C++
     */
    public FdmSolverDesc getSolverDesc(final double equityScaleFactor) {
        QL.require(a.payoff instanceof StrikedTypePayoff, "non-striked payoff given");
        final StrikedTypePayoff payoff = (StrikedTypePayoff) a.payoff;

        final double maturity = bsProcess.time(a.exercise.lastDate());

        // The short-rate mesher (CIR)
        final Fdm1dMesher shortRateMesher = new FdmSimpleProcess1dMesher(rGrid, cirProcess, maturity, tGrid, 0.0001,
                Constants.NULL_REAL);

        // The equity mesher (log-spot Black-Scholes)
        final Fdm1dMesher equityMesher = new FdmBlackScholesMesher(xGrid, bsProcess, maturity, payoff.strike(),
                Constants.NULL_REAL, Constants.NULL_REAL, 0.0001, 1.5, payoff.strike(), 0.1, dividends, quantoHelper,
                0.0);

        final FdmMesher mesher = new FdmMesherComposite(equityMesher, shortRateMesher);

        // Calculator
        final FdmLogInnerValue calculator = new FdmLogInnerValue(a.payoff, mesher, 0);

        // Step conditions
        final Date refDate = bsProcess.riskFreeRate().currentLink().referenceDate();
        final DayCounter dc = bsProcess.riskFreeRate().currentLink().dayCounter();

        final FdmStepConditionComposite conditions = FdmStepConditionComposite.vanillaComposite(dividends, a.exercise,
                mesher, calculator, refDate, dc);

        // Boundary conditions (empty)
        final FdmBoundaryConditionSet boundaries = new FdmBoundaryConditionSet();

        return new FdmSolverDesc(mesher, boundaries, conditions, calculator, maturity, tGrid, dampingSteps);
    }

    // ----------------------------------------------------------------
    // PricingEngine
    // ----------------------------------------------------------------

    @Override
    public void calculate() {
        QL.require(a.payoff instanceof StrikedTypePayoff, "non-striked payoff given");
        final StrikedTypePayoff payoff = (StrikedTypePayoff) a.payoff;

        final FdmCIRSolver solver = new FdmCIRSolver(cirProcess, bsProcess, getSolverDesc(1.5), schemeDesc, rho,
                payoff.strike());

        final double r0 = cirProcess.x0();
        final double spot = bsProcess.x0();

        this.r.value = solver.valueAt(spot, r0);
        this.greeks.delta = solver.deltaAt(spot, r0);
        this.greeks.gamma = solver.gammaAt(spot, r0);
        this.greeks.theta = solver.thetaAt(spot, r0);
    }
}
