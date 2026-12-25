/*
 Copyright (C) 2008 Andreas Gaida
 Copyright (C) 2008, 2009 Ralph Schreyer
 Copyright (C) 2008, 2009, 2011, 2014, 2015 Klaus Spanderen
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
package org.jquantlib.methods.finitedifferences.solvers;

import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.finitedifferences.operators.FdmBatesOp;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.utilities.FdmQuantoHelper;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.util.LazyObject;

/** Solver for the Bates model: Heston dynamics with jumps in the spot. */
public class FdmBatesSolver extends LazyObject {

    private final BatesProcess process;
    private final FdmSolverDesc solverDesc;
    private final FdmSchemeDesc schemeDesc;
    private final int integroIntegrationOrder;
    private final FdmQuantoHelper quantoHelper;

    private Fdm2DimSolver solver;

    public FdmBatesSolver(final BatesProcess process, final FdmSolverDesc solverDesc, final FdmSchemeDesc schemeDesc) {
        this(process, solverDesc, schemeDesc, 12, null);
    }

    public FdmBatesSolver(final BatesProcess process, final FdmSolverDesc solverDesc, final FdmSchemeDesc schemeDesc,
            final int integroIntegrationOrder, final FdmQuantoHelper quantoHelper) {
        this.process = process;
        this.solverDesc = solverDesc;
        this.schemeDesc = schemeDesc;
        this.integroIntegrationOrder = integroIntegrationOrder;
        this.quantoHelper = quantoHelper;

        process.addObserver(this);
        if ( quantoHelper != null ) {
            quantoHelper.addObserver(this);
        }
    }

    public FdmBatesSolver(final BatesProcess process, final FdmSolverDesc solverDesc) {
        this(process, solverDesc, FdmSchemeDesc.Hundsdorfer(), 12, null);
    }

    public FdmBatesSolver(final BatesProcess process, final FdmSolverDesc solverDesc, final FdmSchemeDesc schemeDesc,
            final int integroIntegrationOrder) {
        this(process, solverDesc, schemeDesc, integroIntegrationOrder, null);
    }

    @Override
    protected void performCalculations() {
        solver = new Fdm2DimSolver(solverDesc, schemeDesc, new FdmBatesOp(solverDesc.mesher, process, solverDesc.bcSet,
                integroIntegrationOrder, quantoHelper));
    }

    public double valueAt(final double s, final double v) {
        calculate();
        return solver.interpolateAt(JQuantMath.log(s), v);
    }

    public double deltaAt(final double s, final double v) {
        calculate();
        return solver.derivativeX(JQuantMath.log(s), v) / s;
    }

    public double gammaAt(final double s, final double v) {
        calculate();
        final double x = JQuantMath.log(s);
        return (solver.derivativeXX(x, v) - solver.derivativeX(x, v)) / (s * s);
    }

    public double thetaAt(final double s, final double v) {
        calculate();
        return solver.thetaAt(JQuantMath.log(s), v);
    }
}
