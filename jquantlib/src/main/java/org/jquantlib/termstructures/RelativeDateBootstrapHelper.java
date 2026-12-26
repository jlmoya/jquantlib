/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2005, 2006, 2007, 2008 StatPro Italia srl
 Copyright (C) 2007, 2009, 2015 Ferdinando Ametrano
 Copyright (C) 2015 Paolo Mazzocchi

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures;

import org.jquantlib.Settings;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.time.Date;

/**
 * Bootstrap helper whose dates are relative to the evaluation date: they are built again whenever that date changes.
 *
 * @param <TS> the term structure that is bootstrapped
 */
public abstract class RelativeDateBootstrapHelper< TS extends TermStructure > extends BootstrapHelper< TS > {

    /** Copy of the evaluation date the helper was last built on; not set if it does not follow that date. */
    protected Date evaluationDate;
    protected final boolean updateDates;

    protected RelativeDateBootstrapHelper(final Handle< Quote > quote, final boolean updateDates) {
        super(quote);
        this.updateDates = updateDates;
        if ( updateDates ) {
            final Date today = new Settings().evaluationDate();
            today.addObserver(this);
            this.evaluationDate = today.clone();
        }
    }

    protected abstract void initializeDates();

    @Override
    public void update() {
        if ( !isUnderConstruction() && updateDates ) {
            final Date today = new Settings().evaluationDate();
            if ( !today.eq(evaluationDate) ) {
                evaluationDate = today.clone();
                initializeDates();
            }
        }
        super.update();
    }
}
