/*
 Copyright (C) 2008 Srinivas Hasti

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.time.Date;

/**
 * Rate helper with dates relative to the evaluation date: they are built again whenever that date changes.
 *
 * @author Srinivas Hasti
 */
public abstract class RelativeDateRateHelper extends RateHelper {

    //
    // protected fields
    //

    /** Copy of the evaluation date the helper was last built on; not set if it does not follow that date. */
    protected Date evaluationDate;
    protected final boolean updateDates;

    //
    // public constructors
    //

    public RelativeDateRateHelper(/*@Real*/ final double d) {
        this(d, true);
    }

    public RelativeDateRateHelper(final Handle< Quote > quote) {
        this(quote, true);
    }

    /**
     * @param updateDates false for a helper with given dates, which has nothing to do with the evaluation date
     */
    public RelativeDateRateHelper(/*@Real*/ final double d, final boolean updateDates) {
        super(d);
        this.updateDates = updateDates;
        followEvaluationDate();
    }

    public RelativeDateRateHelper(final Handle< Quote > quote, final boolean updateDates) {
        super(quote);
        this.updateDates = updateDates;
        followEvaluationDate();
    }

    private void followEvaluationDate() {
        if ( updateDates ) {
            final Date today = new Settings().evaluationDate();
            today.addObserver(this);
            this.evaluationDate = today.clone();
        }
    }

    //
    // protected abstract methods
    //

    protected abstract void initializeDates();

    /**
     * Sets the pillar from the earliest, maturity and latest relevant dates. The date for
     * {@link Pillar.Choice#CustomDate} must already be in {@link #pillarDate}.
     */
    protected final void setPillarDate(final Pillar.Choice choice) {
        switch ( choice ) {
        case MaturityDate -> pillarDate = maturityDate;
        case LastRelevantDate -> pillarDate = latestRelevantDate;
        case CustomDate -> {
            QL.require(pillarDate != null && !pillarDate.isNull(), "a custom pillar date is needed for this pillar choice");
            QL.require(pillarDate.ge(earliestDate), "pillar date (" + pillarDate
                    + ") must be later than or equal to the instrument's earliest date (" + earliestDate + ")");
            QL.require(pillarDate.le(latestRelevantDate), "pillar date (" + pillarDate
                    + ") must be before or equal to the instrument's latest relevant date (" + latestRelevantDate + ")");
        }
        }
        latestDate = pillarDate; // backward compatibility
    }

    //
    // overrides RateHelper
    //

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
