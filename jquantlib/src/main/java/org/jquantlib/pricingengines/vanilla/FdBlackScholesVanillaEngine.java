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

/*
 Copyright (C) 2008 Andreas Gaida
 Copyright (C) 2008 Ralph Schreyer
 Copyright (C) 2008, 2009 Klaus Spanderen

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.Fdm1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmBlackScholesMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmBlackScholesSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite;
import org.jquantlib.methods.finitedifferences.utilities.EscrowedDividendAdjustment;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmEscrowedLogInnerValueCalculator;
import org.jquantlib.methods.finitedifferences.utilities.FdmInnerValueCalculator;
import org.jquantlib.methods.finitedifferences.utilities.FdmLogInnerValue;
import org.jquantlib.methods.finitedifferences.utilities.FdmQuantoHelper;
import org.jquantlib.pricingengines.UncheckedCast;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.time.Date;

/**
 * Finite-differences Black-Scholes vanilla option engine.
 * <p>
 * Java port of v1.42.1 {@code ql/pricingengines/vanilla/fdblackscholesvanillaengine.{hpp,cpp}}. With optional
 * cash dividends, quanto adjustment and local volatility.
 *
 * <h3>Constructor variants</h3>
 * <ul>
 *   <li>{@link #FdBlackScholesVanillaEngine(GeneralizedBlackScholesProcess)} — all defaults.</li>
 *   <li>{@link #FdBlackScholesVanillaEngine(GeneralizedBlackScholesProcess, int, int, int, FdmSchemeDesc)}
 *       — full grid parameters.</li>
 *   <li>{@link #FdBlackScholesVanillaEngine(GeneralizedBlackScholesProcess, DividendSchedule, int, int, int, FdmSchemeDesc)}
 *       — with discrete dividends (Spot model).</li>
 *   <li>{@link #FdBlackScholesVanillaEngine(GeneralizedBlackScholesProcess, FdmQuantoHelper, int, int, int)}
 *       — with quanto helper (Phase 5e.5b-CFC-d-214).</li>
 * </ul>
 *
 * <h3>Default parameters (matching C++ v1.42.1)</h3>
 * {@code tGrid=100, xGrid=100, dampingSteps=0, scheme=Douglas}.
 *
 * @author Phase 2m Track A port
 */
public class FdBlackScholesVanillaEngine extends OneAssetOption.EngineImpl {

    // --------------------------------------------------------------------
    // Cash-dividend model enum (mirrors C++ inner enum)
    // --------------------------------------------------------------------

    private final GeneralizedBlackScholesProcess process;

    // --------------------------------------------------------------------
    // fields
    // --------------------------------------------------------------------
    private final DividendSchedule dividends;
    private final int tGrid;
    private final int xGrid;
    private final int dampingSteps;
    private final FdmSchemeDesc schemeDesc;
    private final CashDividendModel cashDividendModel;
    private final FdmQuantoHelper quantoHelper;
    private final boolean localVol;
    private final double illegalLocalVolOverwrite;
    private final OneAssetOption.ArgumentsImpl a;
    private final OneAssetOption.ResultsImpl r;
    private final Option.GreeksImpl greeks;
    /**
     * Convenience — all C++ defaults (tGrid=100, xGrid=100, dampingSteps=0, scheme=Douglas, no dividends, Spot model).
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process) {
        this(process, null, null, 100, 100, 0, FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    /**
     * With discrete dividends and the C++ defaults for all other parameters.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends) {
        this(process, dividends, 100, 100, 0, FdmSchemeDesc.Douglas());
    }

    // --------------------------------------------------------------------
    // constructors
    // --------------------------------------------------------------------

    /**
     * Grid parameters only (no dividends, Spot model).
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid, final int xGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(process, null, null, tGrid, xGrid, dampingSteps, schemeDesc, false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    /**
     * Local-vol-aware overload mirroring the C++ ctor
     * {@code FdBlackScholesVanillaEngine(process, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
     * illegalLocalVolOverwrite)}.
     *
     * @param illegalLocalVolOverwrite fallback {@code sigma} substituted when
     *                                 {@code process.localVolatility().localVol(t, S)} throws; a negative value
     *                                 disables the fallback, as C++'s {@code -Null<Real>::value} sentinel.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid, final int xGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final boolean localVol,
            final double illegalLocalVolOverwrite) {
        this(process, null, null, tGrid, xGrid, dampingSteps, schemeDesc, localVol, illegalLocalVolOverwrite, CashDividendModel.Spot);
    }

    /**
     * With discrete dividends (Spot model).
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(process, dividends, null, tGrid, xGrid, dampingSteps, schemeDesc, false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    /**
     * Quanto overload — adds an {@link FdmQuantoHelper} hook (matches the C++ v1.42.1 constructor
     * {@code (process, quantoHelper, tGrid, xGrid, damping)}). No discrete dividends; Spot model; Douglas scheme.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final FdmQuantoHelper quantoHelper,
            final int tGrid, final int xGrid, final int dampingSteps) {
        this(process, null, quantoHelper, tGrid, xGrid, dampingSteps, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    /**
     * Quanto overload with custom scheme.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final FdmQuantoHelper quantoHelper,
            final int tGrid, final int xGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(process, null, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    /**
     * Quanto + discrete dividends overload.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps) {
        this(process, dividends, quantoHelper, tGrid, xGrid, dampingSteps, FdmSchemeDesc.Douglas(),
                false, -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    /**
     * Back-compat full constructor (no quanto helper) mirroring the previous signature; delegates to the quanto-aware
     * full constructor.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final CashDividendModel cashDividendModel) {
        this(process, dividends, null, tGrid, xGrid, dampingSteps, schemeDesc, false, -Constants.NULL_REAL,
                cashDividendModel);
    }

    /**
     * Full constructor mirroring C++ v1.42.1.
     *
     * @param process                  GBS process
     * @param dividends                discrete cash dividends (null / empty = none)
     * @param quantoHelper             optional FDM quanto helper (null = no quanto)
     * @param tGrid                    number of time steps
     * @param xGrid                    number of log-space grid points
     * @param dampingSteps             number of leading implicit-Euler damping steps
     * @param schemeDesc               FDM scheme descriptor
     * @param cashDividendModel        dividend model (only Spot supported currently)
     * @param localVol                 when {@code true} the FDM operator uses {@code process.localVolatility()} instead
     *                                 of the constant-vol forward-variance lookup
     * @param illegalLocalVolOverwrite fallback {@code sigma} when local-vol evaluation throws; a negative value
     *                                 disables it
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final boolean localVol, final double illegalLocalVolOverwrite,
            final CashDividendModel cashDividendModel) {
        super();
        QL.require(process != null, "null GBS process");

        this.process = process;
        this.dividends = (dividends != null) ? dividends : new DividendSchedule();
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.dampingSteps = dampingSteps;
        this.schemeDesc = schemeDesc;
        this.cashDividendModel = cashDividendModel;
        this.quantoHelper = quantoHelper;
        this.localVol = localVol;
        this.illegalLocalVolOverwrite = illegalLocalVolOverwrite;

        this.a = (OneAssetOption.ArgumentsImpl) arguments_;
        this.r = (OneAssetOption.ResultsImpl) results_;
        this.greeks = r.greeks();

        process.addObserver(this);
        if ( quantoHelper != null ) {
            quantoHelper.addObserver(this);
        }
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid) {
        this(process, (DividendSchedule) null, (FdmQuantoHelper) null, tGrid, 100, 0, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid,
            final int xGrid) {
        this(process, (DividendSchedule) null, (FdmQuantoHelper) null, tGrid, xGrid, 0, FdmSchemeDesc.Douglas(),
                false, -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid, final int xGrid,
            final int dampingSteps) {
        this(process, (DividendSchedule) null, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps,
                FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid, final int xGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final boolean localVol) {
        this(process, (DividendSchedule) null, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps, schemeDesc,
                localVol, -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final int tGrid, final int xGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc, final boolean localVol,
            final double illegalLocalVolOverwrite, final CashDividendModel cashDividendModel) {
        this(process, (DividendSchedule) null, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps, schemeDesc,
                localVol, illegalLocalVolOverwrite, cashDividendModel);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid) {
        this(process, dividends, (FdmQuantoHelper) null, tGrid, 100, 0, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid) {
        this(process, dividends, (FdmQuantoHelper) null, tGrid, xGrid, 0, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid, final int dampingSteps) {
        this(process, dividends, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final boolean localVol) {
        this(process, dividends, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final boolean localVol, final double illegalLocalVolOverwrite) {
        this(process, dividends, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                illegalLocalVolOverwrite, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final int tGrid, final int xGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc,
            final boolean localVol, final double illegalLocalVolOverwrite,
            final CashDividendModel cashDividendModel) {
        this(process, dividends, (FdmQuantoHelper) null, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                illegalLocalVolOverwrite, cashDividendModel);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process,
            final FdmQuantoHelper quantoHelper) {
        this(process, (DividendSchedule) null, quantoHelper, 100, 100, 0, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process,
            final FdmQuantoHelper quantoHelper, final int tGrid) {
        this(process, (DividendSchedule) null, quantoHelper, tGrid, 100, 0, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid) {
        this(process, (DividendSchedule) null, quantoHelper, tGrid, xGrid, 0, FdmSchemeDesc.Douglas(), false,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final boolean localVol) {
        this(process, (DividendSchedule) null, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                -Constants.NULL_REAL, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final boolean localVol, final double illegalLocalVolOverwrite) {
        this(process, (DividendSchedule) null, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                illegalLocalVolOverwrite, CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final boolean localVol, final double illegalLocalVolOverwrite,
            final CashDividendModel cashDividendModel) {
        this(process, (DividendSchedule) null, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                illegalLocalVolOverwrite, cashDividendModel);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper) {
        this(process, dividends, quantoHelper, 100, 100, 0, FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid) {
        this(process, dividends, quantoHelper, tGrid, 100, 0, FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid) {
        this(process, dividends, quantoHelper, tGrid, xGrid, 0, FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc) {
        this(process, dividends, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, false, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final boolean localVol) {
        this(process, dividends, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, localVol, -Constants.NULL_REAL,
                CashDividendModel.Spot);
    }

    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final boolean localVol, final double illegalLocalVolOverwrite) {
        this(process, dividends, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, localVol,
                illegalLocalVolOverwrite, CashDividendModel.Spot);
    }

    /**
     * Back-compat full constructor pre-dating the {@code localVol} parameters.
     */
    public FdBlackScholesVanillaEngine(final GeneralizedBlackScholesProcess process, final DividendSchedule dividends,
            final FdmQuantoHelper quantoHelper, final int tGrid, final int xGrid, final int dampingSteps,
            final FdmSchemeDesc schemeDesc, final CashDividendModel cashDividendModel) {
        this(process, dividends, quantoHelper, tGrid, xGrid, dampingSteps, schemeDesc, false, -Constants.NULL_REAL,
                cashDividendModel);
    }

    /**
     * {@inheritDoc}
     * <p>
     * Implements the five-step FDM workflow from C++:
     * <ol>
     *   <li>Mesher ({@link FdmBlackScholesMesher} in ln-S space)</li>
     *   <li>Inner-value calculator ({@link FdmLogInnerValue})</li>
     *   <li>Step conditions ({@link FdmStepConditionComposite#vanillaComposite})</li>
     *   <li>Boundary conditions (empty)</li>
     *   <li>Solver ({@link FdmBlackScholesSolver} → {@link FdmBlackScholesSolver})</li>
     * </ol>
     */
    @Override
    public void calculate() {

        // --- retrieve arguments ---
        final StrikedTypePayoff payoff = UncheckedCast.to(StrikedTypePayoff.class, a.payoff);
        QL.require(payoff != null, "non-striked payoff given");

        // maturity / settlement (per v1.42.1)
        final Date exerciseDate = a.exercise.lastDate();
        final double maturity = process.time(exerciseDate);
        final Date settlementDate = process.riskFreeRate().currentLink().referenceDate();

        // 0. Cash dividend model — Spot or Escrowed (port of v1.42.1
        // fdblackscholesvanillaengine.cpp lines 109-152)
        double spotAdjustment = 0.0;
        DividendSchedule dividendSchedule = new DividendSchedule();
        EscrowedDividendAdjustment escrowedDivAdj = null;

        switch ( cashDividendModel ) {
        case Spot:
            dividendSchedule = dividends;
            break;
        case Escrowed:
            if ( a.exercise.type() != Exercise.Type.European ) {
                // add dividend dates as stopping times (no amount; pure stopping)
                for ( final org.jquantlib.cashflow.Dividend cf : dividends ) {
                    dividendSchedule.add(new FixedDividend(0.0, cf.date()));
                }
            }
            QL.require(quantoHelper == null, "Escrowed dividend model is not supported for Quanto-Options");

            escrowedDivAdj = new EscrowedDividendAdjustment(dividends, process.riskFreeRate(),
                    process.dividendYield(), (final Date d) -> process.time(d), maturity);

            spotAdjustment = escrowedDivAdj.dividendAdjustment(process.time(settlementDate));

            QL.require(process.x0() + spotAdjustment > 0.0, "spot minus dividends becomes negative");
            break;
        default:
            throw new LibraryException("unknown cash dividend model");
        }

        // 1. Mesher
        final Fdm1dMesher equityMesher = new FdmBlackScholesMesher(xGrid, process, maturity, payoff.strike(),
                Constants.NULL_REAL, Constants.NULL_REAL, 0.0001, 1.5, payoff.strike(), 0.1, dividendSchedule,
                quantoHelper, spotAdjustment);

        final FdmMesher mesher = new FdmMesherComposite(equityMesher);

        // 2. Calculator
        final FdmInnerValueCalculator calculator = new FdmLogInnerValue(payoff, mesher, 0);

        // Early-exercise calculator — Escrowed uses spot - PV(future-dividends)
        final FdmInnerValueCalculator earlyExerciseCalculator = switch (cashDividendModel) {
            case Spot -> calculator;
            case Escrowed -> new FdmEscrowedLogInnerValueCalculator(escrowedDivAdj, payoff, mesher, 0);
            default -> calculator;
        };

        // 3. Step conditions
        final org.jquantlib.daycounters.DayCounter dc = process.riskFreeRate().currentLink().dayCounter();

        final FdmStepConditionComposite conditions = FdmStepConditionComposite.vanillaComposite(dividendSchedule,
                a.exercise, mesher, earlyExerciseCalculator, settlementDate, dc);

        // 4. Boundary conditions (empty)
        final FdmBoundaryConditionSet boundaries = new FdmBoundaryConditionSet();

        // 5. Solver
        final FdmSolverDesc solverDesc = new FdmSolverDesc(mesher, boundaries, conditions, calculator, maturity, tGrid,
                dampingSteps);

        final FdmBlackScholesSolver solver = new FdmBlackScholesSolver(process, payoff.strike(), solverDesc,
                schemeDesc, localVol, illegalLocalVolOverwrite, quantoHelper);

        final double spot = process.x0() + spotAdjustment;

        r.value = solver.valueAt(spot);
        greeks.delta = solver.deltaAt(spot);
        greeks.gamma = solver.gammaAt(spot);
        greeks.theta = solver.thetaAt(spot);
    }

    // --------------------------------------------------------------------
    // PricingEngine implementation
    // --------------------------------------------------------------------

    /** Cash-dividend model for discrete dividends. */
    public enum CashDividendModel {
        /**
         * Spot model: dividends are deducted from the spot at payment time. Grid nodes shift at each dividend date.
         */
        Spot,
        /**
         * Escrowed model: PV of future dividends is subtracted from spot via
         * {@link EscrowedDividendAdjustment}. Not supported with Quanto helper.
         */
        Escrowed
    }
}
