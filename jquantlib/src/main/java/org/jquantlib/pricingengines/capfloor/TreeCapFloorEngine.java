/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
*/

package org.jquantlib.pricingengines.capfloor;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.TermStructureConsistentModel;
import org.jquantlib.pricingengines.LatticeShortRateModelEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeGrid;

import java.util.List;

/**
 * Numerical lattice engine for cap/floors. Mirrors {@code ql/pricingengines/capfloor/treecapfloorengine.{hpp,cpp}}.
 *
 * <p>The term structure is only needed when the short-rate model cannot provide one itself.
 */
public class TreeCapFloorEngine extends LatticeShortRateModelEngine< CapFloor.Arguments, CapFloor.Results > {

    private final Handle< YieldTermStructure > termStructure_;

    public TreeCapFloorEngine(final ShortRateModel model, final int timeSteps) {
        this(model, timeSteps, new Handle< YieldTermStructure >());
    }

    public TreeCapFloorEngine(final ShortRateModel model, final int timeSteps,
            final Handle< YieldTermStructure > termStructure) {
        super(model, timeSteps, new CapFloor.ArgumentsImpl(), new CapFloor.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    public TreeCapFloorEngine(final ShortRateModel model, final TimeGrid grid) {
        this(model, grid, new Handle< YieldTermStructure >());
    }

    public TreeCapFloorEngine(final ShortRateModel model, final TimeGrid grid,
            final Handle< YieldTermStructure > termStructure) {
        super(model, grid, new CapFloor.ArgumentsImpl(), new CapFloor.ResultsImpl());
        this.termStructure_ = termStructure;
        this.termStructure_.addObserver(this);
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        QL.require(!model_.empty(), "no model specified");

        final CapFloor.ArgumentsImpl args = (CapFloor.ArgumentsImpl) arguments_;
        final CapFloor.ResultsImpl results = (CapFloor.ResultsImpl) results_;

        final Date referenceDate;
        final DayCounter dayCounter;
        if ( model() instanceof TermStructureConsistentModel tsm ) {
            referenceDate = tsm.termStructure().currentLink().referenceDate();
            dayCounter = tsm.termStructure().currentLink().dayCounter();
        } else {
            referenceDate = termStructure_.currentLink().referenceDate();
            dayCounter = termStructure_.currentLink().dayCounter();
        }

        final DiscretizedCapFloor capfloor = new DiscretizedCapFloor(args, referenceDate, dayCounter);

        final Lattice lattice;
        if ( lattice_ != null ) {
            lattice = lattice_;
        } else {
            final List< Double > mandatory = capfloor.mandatoryTimes();
            final TimeGrid grid = new TimeGrid(mandatory, timeSteps_);
            lattice = model().tree(grid);
        }

        final double firstTime = dayCounter.yearFraction(referenceDate, args.startDates[0]);
        final double lastTime = dayCounter.yearFraction(referenceDate, args.endDates[args.endDates.length - 1]);

        capfloor.initialize(lattice, lastTime);
        capfloor.rollback(firstTime);

        results.value = capfloor.presentValue();
    }
}
