/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2005, 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.TermStructureConsistentModel;
import org.jquantlib.pricingengines.LatticeShortRateModelEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeGrid;

import java.util.ArrayList;
import java.util.List;

/**
 * Numerical lattice engine for swaptions. Mirrors
 * {@code ql/pricingengines/swaption/treeswaptionengine.{hpp,cpp}}.
 * <p>
 * The term structure is only needed when the short-rate model cannot provide one itself.
 * <p>
 * <strong>Warning</strong>: as in C++, this engine is not guaranteed to work if the underlying swap has a start date in
 * the past.
 */
public class TreeSwaptionEngine extends LatticeShortRateModelEngine< Swaption.Arguments, Swaption.Results > {

    private final Handle< YieldTermStructure > termStructure_;

    public TreeSwaptionEngine(final ShortRateModel model, final int timeSteps) {
        this(model, timeSteps, new Handle< YieldTermStructure >());
    }

    public TreeSwaptionEngine(final ShortRateModel model, final int timeSteps,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeSteps, new Swaption.ArgumentsImpl(), new Swaption.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    public TreeSwaptionEngine(final Handle< ShortRateModel > model, final int timeSteps) {
        this(model, timeSteps, new Handle< YieldTermStructure >());
    }

    public TreeSwaptionEngine(final Handle< ShortRateModel > model, final int timeSteps,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeSteps, new Swaption.ArgumentsImpl(), new Swaption.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    public TreeSwaptionEngine(final ShortRateModel model, final TimeGrid timeGrid) {
        this(model, timeGrid, new Handle< YieldTermStructure >());
    }

    public TreeSwaptionEngine(final ShortRateModel model, final TimeGrid timeGrid,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeGrid, new Swaption.ArgumentsImpl(), new Swaption.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        final Swaption.ArgumentsImpl args = (Swaption.ArgumentsImpl) arguments_;
        final Swaption.ResultsImpl results = (Swaption.ResultsImpl) results_;

        QL.require(args.settlementMethod != Settlement.Method.ParYieldCurve,
                "cash settled (ParYieldCurve) swaptions not priced with TreeSwaptionEngine");
        QL.require(!model_.empty(), "no model specified");

        final Date referenceDate;
        final DayCounter dayCounter;
        if (model() instanceof TermStructureConsistentModel tsm) {
            referenceDate = tsm.termStructure().currentLink().referenceDate();
            dayCounter = tsm.termStructure().currentLink().dayCounter();
        } else {
            referenceDate = termStructure_.currentLink().referenceDate();
            dayCounter = termStructure_.currentLink().dayCounter();
        }

        final DiscretizedSwaption swaption = new DiscretizedSwaption(args, referenceDate, dayCounter);

        final Lattice lattice;
        if ( lattice_ != null ) {
            lattice = lattice_;
        } else {
            final List< Double > mandatory = swaption.mandatoryTimes();
            final TimeGrid grid = new TimeGrid(mandatory, timeSteps_);
            lattice = model().tree(grid);
        }

        final List< Double > stoppingTimes = new ArrayList<>(args.exercise.dates().size());
        for ( int i = 0; i < args.exercise.dates().size(); i++ ) {
            stoppingTimes.add(dayCounter.yearFraction(referenceDate, args.exercise.date(i)));
        }

        final double last = stoppingTimes.get(stoppingTimes.size() - 1);
        swaption.initialize(lattice, last);

        // First non-negative stopping time — mirrors C++ find_if(t >= 0.0).
        double nextExercise = stoppingTimes.get(0);
        for ( final double t : stoppingTimes ) {
            if ( t >= 0.0 ) {
                nextExercise = t;
                break;
            }
        }
        swaption.rollback(nextExercise);

        results.value = swaption.presentValue();
    }
}
