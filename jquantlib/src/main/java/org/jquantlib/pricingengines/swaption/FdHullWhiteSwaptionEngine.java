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

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2011 Klaus Spanderen

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.FdmSimpleProcess1dMesher;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.methods.finitedifferences.solvers.FdmHullWhiteSolver;
import org.jquantlib.methods.finitedifferences.solvers.FdmSolverDesc;
import org.jquantlib.methods.finitedifferences.stepconditions.FdmStepConditionComposite;
import org.jquantlib.methods.finitedifferences.utilities.FdmAffineModelSwapInnerValue;
import org.jquantlib.methods.finitedifferences.utilities.FdmBoundaryConditionSet;
import org.jquantlib.methods.finitedifferences.utilities.FdmInnerValueCalculator;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finite-difference Hull-White swaption engine.
 * <p>
 * Java port of QuantLib v1.42.1 {@code ql/pricingengines/swaption/fdhullwhiteswaptionengine.{hpp,cpp}}. Discretises the
 * Hull-White short-rate PDE on a 1-D mesh in the Ornstein-Uhlenbeck state variable {@code x = r - phi(t)} and rolls
 * back the intrinsic value of the underlying swap from the exercise date to the evaluation date with an ADI
 * scheme (default {@link FdmSchemeDesc#Douglas()} matching C++).
 *
 * <h3>Java port deviations from C++ v1.42.1</h3>
 * <ul>
 * <li>C++ {@code GenericModelEngine<HullWhite, Swaption::arguments,
 *     Swaption::results>} becomes a direct subclass of
 *     {@link Swaption.EngineImpl} (which itself extends
 *     {@code GenericEngine<Swaption.Arguments, Swaption.Results>}). The model
 *     reference is held as a private field and observed manually, mirroring
 *     {@link JamshidianSwaptionEngine}'s shape (Phase 2e/2f precedent for
 *     swaption engines that are conceptually
 *     {@code GenericModelEngine<HullWhite,...>}).
 * <li>The exercise dates -&gt; {@code t2d} mapping uses Java {@code Double}
 *     keys (year-fraction times). C++ uses {@code std::map<Time, Date>}
 *     with the same key type.
 * </ul>
 *
 * <h3>Default constructor parameters (matching C++ v1.42.1)</h3>
 * <p>{@code tGrid = 100}, {@code xGrid = 100}, {@code dampingSteps = 0},
 * {@code invEps = 1e-5}, scheme = {@code FdmSchemeDesc::Douglas()}.
 *
 * @author Phase 2h WI-2 port
 * @see HullWhite
 * @see FdmHullWhiteSolver
 * @see FdmAffineModelSwapInnerValue
 */
public class FdHullWhiteSwaptionEngine extends Swaption.EngineImpl {

    private final HullWhite model_;
    private final int tGrid_;
    private final int xGrid_;
    private final int dampingSteps_;
    private final double invEps_;
    private final FdmSchemeDesc schemeDesc_;

    /**
     * Convenience: defaults match C++ v1.42.1 (tGrid=100, xGrid=100, dampingSteps=0, invEps=1e-5, scheme=Douglas).
     */
    public FdHullWhiteSwaptionEngine(final HullWhite model) {
        this(model, 100, 100, 0, 1.0e-5, FdmSchemeDesc.Douglas());
    }

    public FdHullWhiteSwaptionEngine(final HullWhite model, final int tGrid, final int xGrid) {
        this(model, tGrid, xGrid, 0, 1.0e-5, FdmSchemeDesc.Douglas());
    }

    public FdHullWhiteSwaptionEngine(final HullWhite model, final int tGrid, final int xGrid, final int dampingSteps) {
        this(model, tGrid, xGrid, dampingSteps, 1.0e-5, FdmSchemeDesc.Douglas());
    }

    /**
     * Full constructor mirroring C++ v1.42.1 {@code FdHullWhiteSwaptionEngine::FdHullWhiteSwaptionEngine}.
     *
     * @param model        Hull-White short-rate model (non-null).
     * @param tGrid        number of time steps in the rollback.
     * @param xGrid        number of state-space grid points.
     * @param dampingSteps number of leading implicit-Euler damping steps applied before the main scheme.
     * @param invEps       tail percentile for the {@link FdmSimpleProcess1dMesher} truncation.
     * @param schemeDesc   finite-difference scheme descriptor.
     */
    public FdHullWhiteSwaptionEngine(final HullWhite model, final int tGrid, final int xGrid, final int dampingSteps,
            final double invEps, final FdmSchemeDesc schemeDesc) {
        super();
        QL.require(model != null, "no model specified");
        this.model_ = model;
        this.tGrid_ = tGrid;
        this.xGrid_ = xGrid;
        this.dampingSteps_ = dampingSteps;
        this.invEps_ = invEps;
        this.schemeDesc_ = schemeDesc;
        this.model_.addObserver(this);
    }

    public FdHullWhiteSwaptionEngine(final HullWhite model, final int tGrid) {
        this(model, tGrid, 100, 0, 1.0e-5, FdmSchemeDesc.Douglas());
    }

    public FdHullWhiteSwaptionEngine(final HullWhite model, final int tGrid, final int xGrid, final int dampingSteps,
            final double invEps) {
        this(model, tGrid, xGrid, dampingSteps, invEps, FdmSchemeDesc.Douglas());
    }

    public HullWhite model() {
        return model_;
    }

    //
    // implements PricingEngine
    //

    @Override
    public void calculate() /* @ReadOnly */ {
        final Swaption.ArgumentsImpl args = (Swaption.ArgumentsImpl) arguments_;
        final Swaption.ResultsImpl results = (Swaption.ResultsImpl) results_;

        // 1. Term structure
        final Handle< YieldTermStructure > ts = model_.termStructure();
        QL.require(ts != null && !ts.empty(), "Hull-White model has no term structure");

        final DayCounter dc = ts.currentLink().dayCounter();
        final Date referenceDate = ts.currentLink().referenceDate();
        final double maturity = dc.yearFraction(referenceDate, args.exercise.lastDate());

        // 2. Mesher — 1-D OU mesher in x = r - phi(t).
        final OrnsteinUhlenbeckProcess process = new OrnsteinUhlenbeckProcess(model_.a(), model_.sigma());
        final FdmSimpleProcess1dMesher shortRateMesher = new FdmSimpleProcess1dMesher(xGrid_, process, maturity, 1,
                invEps_, Constants.NULL_REAL);
        final FdmMesherComposite mesher = new FdmMesherComposite(shortRateMesher);

        // 3. Inner-value calculator: build t -> exerciseDate map, then a
        //    swap-NPV calculator that prices the swap at each (t, x) on the
        //    mesh using the affine discountBond formula.
        final List< Date > exerciseDates = args.exercise.dates();
        final Map< Double, Date > t2d = new HashMap<>();
        for ( final Date exerciseDate : exerciseDates ) {
            final double t = dc.yearFraction(referenceDate, exerciseDate);
            QL.require(t >= 0, "exercise dates must not contain past date");
            t2d.put(t, exerciseDate);
        }

        final Handle< YieldTermStructure > fwdTs = (args.ois != null
                ? args.ois.overnightIndex() : args.swap.iborIndex()).termStructure();
        QL.require(!fwdTs.empty(), "empty Handle cannot be dereferenced");
        QL.require(fwdTs.currentLink().dayCounter().equals(dc), "day counter of forward and discount curve must match");
        QL.require(fwdTs.currentLink().referenceDate().eq(referenceDate),
                "reference date of forward and discount curve must match");

        final HullWhite fwdModel = new HullWhite(fwdTs, model_.a(), model_.sigma());
        final FdmInnerValueCalculator calculator = FdmAffineModelSwapInnerValue.of(model_, fwdModel, args, t2d, mesher,
                0);

        // 4. Step conditions (European with no dividends -> empty composite,
        //    matching C++ behaviour).
        final FdmStepConditionComposite conditions = FdmStepConditionComposite.vanillaComposite(new DividendSchedule(),
                args.exercise, mesher, calculator, referenceDate, dc);

        // 5. Boundary conditions — C++ uses an empty FdmBoundaryConditionSet.
        final FdmBoundaryConditionSet boundaries = new FdmBoundaryConditionSet();

        // 6. Solver
        final FdmSolverDesc solverDesc = new FdmSolverDesc(mesher, boundaries, conditions, calculator, maturity, tGrid_,
                dampingSteps_);

        final FdmHullWhiteSolver solver = new FdmHullWhiteSolver(new Handle< HullWhite >(model_), solverDesc,
                schemeDesc_);

        // C++: results_.value = solver.valueAt(0.0)
        // The 1-D mesh state variable is x = r - phi(t); at t = 0 the OU
        // process starts at x0 = 0, so we sample the solution at r = 0.
        results.value = solver.valueAt(0.0);
    }
}
