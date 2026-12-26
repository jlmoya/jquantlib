/*
Copyright (C)
 2008 Praneet Tiwari
 2009 Ueli Hofstetter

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
package org.jquantlib.model.shortrate.onefactormodels;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.methods.lattices.TrinomialTree;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.Parameter;
import org.jquantlib.model.TermStructureFittingParameter;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.TimeGrid;

/**
 * Standard Black-Karasinski model class.
 * <p>
 * This class implements the standard Black-Karasinski model defined by
 * {@latex[ d\ln r_t = (\theta(t) - \alpha \ln r_t)dt + \sigma dW_t } where {@latex$ \alpha } and {@latex$ \sigma } are
 * constants.
 *
 * @author Praneet Tiwari
 * @category shortrate
 */
public class BlackKarasinski extends OneFactorModel implements TermStructureConsistentModel {
    // need permanent solution for this one

    private static final String no_defined_process_for_bk = "no defined process for Black-Karasinski";
    private final TermStructureConsistentModelClass termstructureConsistentModel;

    public BlackKarasinski(final Handle< YieldTermStructure > termStructure) {
        this(termStructure, 0.1, 0.1);
    }

    public BlackKarasinski(final Handle< YieldTermStructure > termStructure, final double a, final double sigma) {
        super(2);

        termstructureConsistentModel = new TermStructureConsistentModelClass(termStructure);
        // Phase 2b WI-3: write Parameters directly into arguments_ so the
        // calibratable vector and the read accessors share one source of
        // truth (replaces C++'s Parameter& reference-binding pattern).
        // See docs/migration/phase2b-design.md §3.3.
        arguments_.set(0, new ConstantParameter(a, new PositiveConstraint()));
        arguments_.set(1, new ConstantParameter(sigma, new PositiveConstraint()));

        // seems like we should have this.termStructure

        termStructure.addObserver(this);
    }

    public BlackKarasinski(final Handle< YieldTermStructure > termStructure, final double a) {
        this(termStructure, a, 0.1);
    }

    // Internal Parameter accessors (Phase 2b WI-3 indirection — replaces
    // the C++ Parameter& reference binding in the init list). Visibility
    // is protected for consistency with the Vasicek pattern.
    protected Parameter aParam() {
        return arguments_.get(0);
    }

    protected Parameter sigmaParam() {
        return arguments_.get(1);
    }

    public double /* @Real */a() {
        return aParam().get(0.0);
    }

    public double /* @Real */sigma() {
        return sigmaParam().get(0.0);
    }

    @Override
    public ShortRateDynamics dynamics() {
        throw new LibraryException(no_defined_process_for_bk); // QA:[RG]::verified
    }

    @Override
    public Lattice tree(final TimeGrid grid) {
        // Phase 2c WI-5 align: two BK-vs-C++ divergences in this method
        // (independent of the stub-fix that follows in the next commit):
        //   (1) TrinomialTree(... , isPositive=false) — C++
        //       blackkarasinski.cpp uses the default `isPositive=false`.
        //       The BK state x = ln(r) - phi is naturally signed, and
        //       isPositive=true triggers an infinite loop in TrinomialTree
        //       branching at x0_=0 (the "force x>0" while-loop never exits
        //       when the increment makes no progress on a zero pivot).
        //   (2) impl.set(grid.at(i), value) — C++ writes phi keyed on the
        //       grid TIME (grid[i]), not the integer index; NumericalImpl
        //       looks up by Time on subsequent tree.discount queries.
        // The numericTree below replaces the prior `null` placeholder.
        final TermStructureFittingParameter phi = new TermStructureFittingParameter(
                termstructureConsistentModel.termStructure());
        final ShortRateDynamics numericDynamics = (new Dynamics(phi, a(), sigma()));
        final TrinomialTree trinomial = new TrinomialTree(numericDynamics.process(), grid);
        // Phase 2c WI-5 stub-fix: build the calibrating ShortRateTree
        // mirroring C++ blackkarasinski.cpp tree(grid). Uses the inherited
        // 3-arg ShortRateTree ctor (no theta) — this method's own Brent
        // loop drives the per-step fit through impl.set(...) below.
        final ShortRateTree numericTree = new OneFactorModel.ShortRateTree(trinomial, numericDynamics, grid);

        final TermStructureFittingParameter.NumericalImpl impl = (TermStructureFittingParameter.NumericalImpl) (phi.implementation());
        impl.reset();
        double /* @Real */value = 1.0;
        final double /* @Real */vMin = -50.0;
        final double /* @Real */vMax = 50.0;
        for ( int /* @Size */i = 0; i < (grid.size() - 1); i++ ) {
            final double /* @Real */discountBond = termstructureConsistentModel.termStructure().currentLink()
                    .discount(grid.at(i + 1));
            final double /* @Real */xMin = trinomial.underlying(i, 0);
            final double /* @Real */dx = trinomial.dx(i);

            final Helper finder = new BlackKarasinski.Helper(i, xMin, dx, discountBond, numericTree);
            final Brent s1d = new Brent();
            s1d.setMaxEvaluations(1000);
            value = s1d.solve(finder, 1e-7, value, vMin, vMax);
            impl.set(grid.at(i), value);
        }
        return numericTree;
    }

    @Override
    public Handle< YieldTermStructure > termStructure() {
        return termstructureConsistentModel.termStructure();
    }

    private class Helper implements Ops.DoubleOp {
        private final int /* @Size */size_;
        private final double /* @Time */dt_;
        private final double /* @Real */xMin_, dx_;
        private final Array statePrices_;
        private final double /* @Real */discountBondPrice_;

        public Helper(final int /* @Size */i, final double /* @Real */xMin, final double /* @Real */dx,
                final double /* @Real */discountBondPrice, final OneFactorModel.ShortRateTree tree) {
            size_ = (tree.size(i));
            dt_ = (tree.timeGrid().dt(i));
            xMin_ = (xMin);
            dx_ = (dx);
            statePrices_ = (tree.statePrices(i));
            discountBondPrice_ = (discountBondPrice);
        }

        public double /* @Real */op /* () */(final double /* @Real */theta) {
            double /* @Real */value = discountBondPrice_;
            double /* @Real */x = xMin_;
            for ( int /* @Size */j = 0; j < size_; j++ ) {
                final double /* @Real */discount = JQuantMath.exp(-JQuantMath.exp(theta + x) * dt_);
                value -= statePrices_.get(j)/* [j] */ * discount;
                x += dx_;
            }
            return value;
        }
    }

    /**
     * Short-rate dynamics in the Black-Karasinski model
     * <p>
     * ! The short-rate is here \f[ r_t = e^{\varphi(t) + x_t} \f] where \f$ \varphi(t) \f$ is the deterministic
     * time-dependent parameter (which can not be determined analytically) used for term-structure fitting and \f$ x_t
     * \f$ is the state variable following an Ornstein-Uhlenbeck process.
     */
    private class Dynamics extends ShortRateDynamics {

        private final Parameter fitting_;

        public Dynamics(final Parameter fitting, final double /* @Real */alpha, final double /* @Real */sigma) {
            super(new OrnsteinUhlenbeckProcess(alpha, sigma, /* default */0.0, /* default */0.0));
            fitting_ = (fitting);
        }

        @Override
        public double /* @Real */variable(final double /* @Time */t, final double /* @Rate */r) {
            return JQuantMath.log(r) - fitting_.get(t);
        }

        @Override
        public double /* @Real */shortRate(final double /* @Time */t, final double /* @Real */x) {
            return JQuantMath.exp(x + fitting_.get(t));
        }
    }
}
