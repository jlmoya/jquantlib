/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2010 Klaus Spanderen
*/
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmBatesSolver;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.pricingengines.GenericModelEngine;
import org.jquantlib.processes.BatesProcess;

/** Finite-difference engine for vanilla options in the Bates model, with optional cash dividends. */
public class FdBatesVanillaEngine
        extends GenericModelEngine< BatesModel, OneAssetOption.Arguments, OneAssetOption.Results > {

    private final DividendSchedule dividends;
    private final int tGrid, xGrid, vGrid, dampingSteps;
    private final FdmSchemeDesc schemeDesc;

    /** Grids of 100 x 100 x 50 points, no damping and the Hundsdorfer scheme. */
    public FdBatesVanillaEngine(final BatesModel model) {
        this(model, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        this(model, null, tGrid, xGrid, vGrid, dampingSteps, schemeDesc);
    }

    public FdBatesVanillaEngine(final BatesModel model, final int tGrid) {
        this(model, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final int tGrid, final int xGrid) {
        this(model, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final int tGrid, final int xGrid, final int vGrid) {
        this(model, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final int tGrid, final int xGrid, final int vGrid,
            final int dampingSteps) {
        this(model, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer());
    }

    /** @param dividends cash dividends, or {@code null} */
    public FdBatesVanillaEngine(final BatesModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps, final FdmSchemeDesc schemeDesc) {
        super(model, new OneAssetOption.ArgumentsImpl(), new OneAssetOption.ResultsImpl());
        this.dividends = (dividends != null) ? dividends : new DividendSchedule();
        this.tGrid = tGrid;
        this.xGrid = xGrid;
        this.vGrid = vGrid;
        this.dampingSteps = dampingSteps;
        this.schemeDesc = schemeDesc;
    }

    public FdBatesVanillaEngine(final BatesModel model, final DividendSchedule dividends) {
        this(model, dividends, 100, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final DividendSchedule dividends, final int tGrid) {
        this(model, dividends, tGrid, 100, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid) {
        this(model, dividends, tGrid, xGrid, 50, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid) {
        this(model, dividends, tGrid, xGrid, vGrid, 0, FdmSchemeDesc.Hundsdorfer());
    }

    public FdBatesVanillaEngine(final BatesModel model, final DividendSchedule dividends, final int tGrid,
            final int xGrid, final int vGrid, final int dampingSteps) {
        this(model, dividends, tGrid, xGrid, vGrid, dampingSteps, FdmSchemeDesc.Hundsdorfer());
    }

    @Override
    public void calculate() {
        final OneAssetOption.ArgumentsImpl args = (OneAssetOption.ArgumentsImpl) arguments_;

        final FdHestonVanillaEngine helperEngine = new FdHestonVanillaEngine(model(), dividends, tGrid, xGrid, vGrid,
                dampingSteps, schemeDesc);
        final OneAssetOption.ArgumentsImpl helperArgs = (OneAssetOption.ArgumentsImpl) helperEngine.getArguments();
        helperArgs.payoff = args.payoff;
        helperArgs.exercise = args.exercise;

        final BatesProcess process = (BatesProcess) model().process();
        final FdmBatesSolver solver = new FdmBatesSolver(process, helperEngine.getSolverDesc(2.0), schemeDesc);

        final double v0 = process.v0();
        final double spot = process.s0().currentLink().value();

        final OneAssetOption.ResultsImpl r = (OneAssetOption.ResultsImpl) results_;
        r.value = solver.valueAt(spot, v0);
        r.greeks().delta = solver.deltaAt(spot, v0);
        r.greeks().gamma = solver.gammaAt(spot, v0);
        r.greeks().theta = solver.thetaAt(spot, v0);
    }
}
