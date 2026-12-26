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

package org.jquantlib.termstructures.credit;

import org.jquantlib.Settings;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.time.Date;

/**
 * Bootstrap helper for default probabilities with dates relative to the evaluation date: they are built again whenever
 * that date changes.
 */
public abstract class RelativeDateDefaultProbabilityHelper extends DefaultProbabilityHelper {

    /** Copy of the evaluation date the helper was last built on; not set if it does not follow that date. */
    protected Date evaluationDate_;
    protected final boolean updateDates_;

    public RelativeDateDefaultProbabilityHelper(final Handle< Quote > quote) {
        this(quote, true);
    }

    public RelativeDateDefaultProbabilityHelper(final double quote) {
        this(quote, true);
    }

    /**
     * @param updateDates false for a helper with given dates, which has nothing to do with the evaluation date
     */
    public RelativeDateDefaultProbabilityHelper(final Handle< Quote > quote, final boolean updateDates) {
        super(quote);
        this.updateDates_ = updateDates;
        followEvaluationDate();
    }

    public RelativeDateDefaultProbabilityHelper(final double quote, final boolean updateDates) {
        super(quote);
        this.updateDates_ = updateDates;
        followEvaluationDate();
    }

    private void followEvaluationDate() {
        if ( updateDates_ ) {
            final Date today = new Settings().evaluationDate();
            today.addObserver(this);
            this.evaluationDate_ = today.clone();
        }
    }

    /** Sets the dates and whatever else depends on {@link #evaluationDate_}. */
    protected abstract void initializeDates();

    @Override
    public void update() {
        if ( !isUnderConstruction() && updateDates_ ) {
            final Date today = new Settings().evaluationDate();
            if ( !today.eq(evaluationDate_) ) {
                evaluationDate_ = today.clone();
                initializeDates();
            }
        }
        super.update();
    }
}
