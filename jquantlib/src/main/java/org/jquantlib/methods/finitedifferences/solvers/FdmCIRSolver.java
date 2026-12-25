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
import org.jquantlib.methods.finitedifferences.operators.FdmCIROp;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.util.LazyObject;

/** Solver for a Black-Scholes process with Cox-Ingersoll-Ross interest rates. */
public class FdmCIRSolver extends LazyObject {

    private final CoxIngersollRossProcess cirProcess;
    private final GeneralizedBlackScholesProcess bsProcess;
    private final FdmSolverDesc solverDesc;
    private final FdmSchemeDesc schemeDesc;
    private final double rho;
    private final double strike;

    private Fdm2DimSolver solver;

    public FdmCIRSolver(final CoxIngersollRossProcess cirProcess, final GeneralizedBlackScholesProcess bsProcess,
            final FdmSolverDesc solverDesc, final FdmSchemeDesc schemeDesc, final double rho, final double strike) {
        this.cirProcess = cirProcess;
        this.bsProcess = bsProcess;
        this.solverDesc = solverDesc;
        this.schemeDesc = schemeDesc;
        this.rho = rho;
        this.strike = strike;

        bsProcess.addObserver(this);
        cirProcess.addObserver(this);
    }

    public FdmCIRSolver(final CoxIngersollRossProcess cirProcess, final GeneralizedBlackScholesProcess bsProcess,
            final FdmSolverDesc solverDesc) {
        this(cirProcess, bsProcess, solverDesc, FdmSchemeDesc.Hundsdorfer(), 1.0, 1.0);
    }

    public FdmCIRSolver(final CoxIngersollRossProcess cirProcess, final GeneralizedBlackScholesProcess bsProcess,
            final FdmSolverDesc solverDesc, final FdmSchemeDesc schemeDesc) {
        this(cirProcess, bsProcess, solverDesc, schemeDesc, 1.0, 1.0);
    }

    public FdmCIRSolver(final CoxIngersollRossProcess cirProcess, final GeneralizedBlackScholesProcess bsProcess,
            final FdmSolverDesc solverDesc, final FdmSchemeDesc schemeDesc, final double rho) {
        this(cirProcess, bsProcess, solverDesc, schemeDesc, rho, 1.0);
    }

    @Override
    protected void performCalculations() {
        solver = new Fdm2DimSolver(solverDesc, schemeDesc, new FdmCIROp(solverDesc.mesher, cirProcess, bsProcess, rho,
                strike));
    }

    public double valueAt(final double s, final double r) {
        calculate();
        return solver.interpolateAt(JQuantMath.log(s), r);
    }

    public double deltaAt(final double s, final double r) {
        calculate();
        return solver.derivativeX(JQuantMath.log(s), r) / s;
    }

    public double gammaAt(final double s, final double r) {
        calculate();
        final double x = JQuantMath.log(s);
        return (solver.derivativeXX(x, r) - solver.derivativeX(x, r)) / (s * s);
    }

    public double thetaAt(final double s, final double r) {
        calculate();
        return solver.thetaAt(JQuantMath.log(s), r);
    }
}
