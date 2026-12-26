/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2008 Allen Kuo
 Copyright (C) 2021 Ralf Konrad Eckel

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.experimental.callablebonds;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.callablebonds.CallableBond.CallableBondArgumentsImpl;
import org.jquantlib.experimental.callablebonds.CallableBond.CallableBondResultsImpl;
import org.jquantlib.instruments.Bond;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorModel;
import org.jquantlib.model.shortrate.onefactormodels.TermStructureConsistentModel;
import org.jquantlib.pricingengines.LatticeShortRateModelEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeGrid;

import java.util.List;

/**
 * Numerical lattice engine for callable fixed-rate bonds. A term structure is only needed when the short-rate model
 * cannot provide one itself. Port of {@code ql/experimental/callablebonds/treecallablebondengine.{hpp,cpp}}.
 */
public class TreeCallableFixedRateBondEngine
        extends LatticeShortRateModelEngine< CallableBond.Arguments, CallableBond.Results > implements Bond.Engine {

    private final Handle< YieldTermStructure > termStructure_;

    public TreeCallableFixedRateBondEngine(final ShortRateModel model, final int timeSteps) {
        this(model, timeSteps, new Handle<YieldTermStructure>());
    }

    public TreeCallableFixedRateBondEngine(final ShortRateModel model, final int timeSteps,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeSteps, new CallableBondArgumentsImpl(), new CallableBondResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    public TreeCallableFixedRateBondEngine(final ShortRateModel model, final TimeGrid grid) {
        this(model, grid, new Handle<YieldTermStructure>());
    }

    public TreeCallableFixedRateBondEngine(final ShortRateModel model, final TimeGrid grid,
            final Handle< YieldTermStructure > termStructure) {
        super(model, grid, new CallableBondArgumentsImpl(), new CallableBondResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    @Override
    public void calculate() {
        calculateWithSpread(((CallableBondArgumentsImpl) arguments_).spread);
    }

    private void calculateWithSpread(final double s) {
        QL.require(!model_.empty(), "no model specified");

        final Handle< YieldTermStructure > discountCurve =
                model() instanceof TermStructureConsistentModel tscm ? tscm.termStructure() : termStructure_;

        final CallableBondArgumentsImpl args = (CallableBondArgumentsImpl) arguments_;
        final CallableBondResultsImpl results = (CallableBondResultsImpl) results_;

        final DiscretizedCallableFixedRateBond callableBond = new DiscretizedCallableFixedRateBond(args, discountCurve);

        final Lattice lattice;
        if ( lattice_ != null ) {
            lattice = lattice_;
        } else {
            final List< Double > times = callableBond.mandatoryTimes();
            final TimeGrid grid = new TimeGrid(times, timeSteps_);
            lattice = model().tree(grid);
        }

        if ( s != 0.0 ) {
            QL.require(lattice instanceof OneFactorModel.ShortRateTree,
                    "Spread is not supported for trees other than OneFactorModel");
            ((OneFactorModel.ShortRateTree) lattice).setSpread(s);
        }

        final Date referenceDate = discountCurve.currentLink().referenceDate();
        final DayCounter dayCounter = discountCurve.currentLink().dayCounter();
        final double redemptionTime = dayCounter.yearFraction(referenceDate, args.redemptionDate);

        callableBond.initialize(lattice, redemptionTime);
        callableBond.rollback(0.0);

        results.value = callableBond.presentValue();

        final double d = discountCurve.currentLink().discount(args.settlementDate);
        results.settlementValue = results.value / d;
    }
}
