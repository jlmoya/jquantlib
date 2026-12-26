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
package org.jquantlib.pricingengines.swap;

import java.util.Collections;
import java.util.List;
import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.TermStructureConsistentModel;
import org.jquantlib.pricingengines.LatticeShortRateModelEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeGrid;

/**
 * Numerical lattice engine for simple swaps. Mirrors {@code ql/pricingengines/swap/treeswapengine.{hpp,cpp}}.
 * <p>
 * The term structure is only needed when the short-rate model cannot provide one itself.
 */
public class TreeVanillaSwapEngine extends LatticeShortRateModelEngine< Swap.Arguments, Swap.Results > {

    private final Handle< YieldTermStructure > termStructure_;

    public TreeVanillaSwapEngine(final ShortRateModel model, final int timeSteps) {
        this(model, timeSteps, new Handle< YieldTermStructure >());
    }

    public TreeVanillaSwapEngine(final ShortRateModel model, final int timeSteps,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeSteps, new VanillaSwap.ArgumentsImpl(), new VanillaSwap.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    public TreeVanillaSwapEngine(final ShortRateModel model, final TimeGrid timeGrid) {
        this(model, timeGrid, new Handle< YieldTermStructure >());
    }

    public TreeVanillaSwapEngine(final ShortRateModel model, final TimeGrid timeGrid,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeGrid, new VanillaSwap.ArgumentsImpl(), new VanillaSwap.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        QL.require(!model_.empty(), "no model specified");

        final YieldTermStructure curve = model() instanceof final TermStructureConsistentModel consistent
                ? consistent.termStructure().currentLink()
                : termStructure_.currentLink();
        final Date referenceDate = curve.referenceDate();
        final DayCounter dayCounter = curve.dayCounter();

        final DiscretizedSwap swap =
                new DiscretizedSwap((VanillaSwap.ArgumentsImpl) arguments_, referenceDate, dayCounter);
        final List< Double > times = swap.mandatoryTimes();
        final Lattice lattice = lattice_ != null ? lattice_ : model().tree(new TimeGrid(times, timeSteps_));

        swap.initialize(lattice, Collections.max(times));
        swap.rollback(0.0);

        ((VanillaSwap.ResultsImpl) results_).value = swap.presentValue();
    }
}
