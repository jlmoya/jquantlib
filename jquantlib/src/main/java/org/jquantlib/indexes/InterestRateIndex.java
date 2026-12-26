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

package org.jquantlib.indexes;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observer;

/**
 *
 * @author Srinivas Hasti
 * @author Zahid Hussain
 *
 */
public abstract class InterestRateIndex extends Index implements Observer {

    private final String name;
    protected String familyName;
    protected Period tenor;
    protected /*Natural*/ int fixingDays;
    protected Calendar fixingCalendar;
    protected Currency currency;
    protected DayCounter dayCounter;

    public InterestRateIndex(final String familyName, final Period tenor, final int fixingDays, final Currency currency,
            final Calendar fixingCalendar, final DayCounter dayCounter) {
        this.familyName = familyName;
        this.fixingDays = fixingDays;
        this.fixingCalendar = fixingCalendar;
        this.currency = currency;
        this.dayCounter = dayCounter;

        // QuantLib v1.44.1, ql/indexes/interestrateindex.cpp:35-40 explicitly avoids
        // Period::normalize() ("does too much; we want to leave days alone")
        // and only collapses 12N*Months -> N*Years. Match that behavior.
        if ( tenor.units() == TimeUnit.Months && tenor.length() % 12 == 0 ) {
            this.tenor = new Period(tenor.length() / 12, TimeUnit.Years);
        } else {
            this.tenor = new Period(tenor.length(), tenor.units());
        }
        this.name = indexName();

        new Settings().evaluationDate().addObserver(this);
        IndexManager.getInstance().notifier(name).addObserver(this);
    }

    @Override
    public String name() {
        return name;
    }

    private String indexName() {
        final StringBuilder builder = new StringBuilder(familyName);
        if ( tenor.equals(new Period(1, TimeUnit.Days)) ) {
            if ( fixingDays == 0 ) {
                builder.append("ON");
            } else if ( fixingDays == 1 ) {
                builder.append("TN");
            } else if ( fixingDays == 2 ) {
                builder.append("SN");
            } else {
                builder.append(tenor.getShortFormat());
            }
        } else {
            builder.append(tenor.getShortFormat());
        }
        builder.append(' ').append(dayCounter.name());
        return builder.toString();
    }

    @Override
    public Calendar fixingCalendar() {
        return fixingCalendar;
    }

    @Override
    public boolean isValidFixingDate(final Date fixingDate) {
        return fixingCalendar.isBusinessDay(fixingDate);
    }

    public String familyName() {
        return familyName;
    }

    public Period tenor() {
        return new Period(tenor.length(), tenor.units());
    }

    public int fixingDays() {
        return fixingDays;
    }

    public Currency currency() {
        return currency;
    }

    public DayCounter dayCounter() {
        return dayCounter;
    }

    //
    // protected abstract methods
    //

    protected abstract double forecastFixing(Date fixingDate);

    //
    // public abstract methods
    //

    public abstract Handle< YieldTermStructure > termStructure();

    public abstract Date maturityDate(Date valueDate);

    //
    // public methods
    //
    @Override
    public double fixing(final Date fixingDate, final boolean forecastTodaysFixing) {
        if ( !isValidFixingDate(fixingDate) ) {
            throw new LibraryException("Fixing date " + fixingDate + " is not valid");
        }
        final Date today = new Settings().evaluationDate();

        if ( fixingDate.gt(today) || (fixingDate.equals(today) && forecastTodaysFixing) ) {
            return forecastFixing(fixingDate);
        }

        if ( fixingDate.lt(today) || new Settings().isEnforcesTodaysHistoricFixings() ) {
            final double result = pastFixing(fixingDate);
            QL.require(result != Constants.NULL_REAL, "Missing " + name() + " fixing for " + fixingDate);
            return result;
        }

        try {
            final double result = pastFixing(fixingDate);
            if ( result != Constants.NULL_REAL ) {
                return result;
            }
        } catch ( final LibraryException ignored ) {
            // Today's history is optional (QuantLib v1.44.1, interestrateindex.cpp:84-95).
        }
        return forecastFixing(fixingDate);
    }

    @Override
    public double fixing(final Date fixingDate) {
        return fixing(fixingDate, false);
    }

    public Date fixingDate(final Date valueDate) {
        return fixingCalendar().advance(valueDate, -fixingDays, TimeUnit.Days);
    }

    public Date valueDate(final Date fixingDate) {
        if ( !isValidFixingDate(fixingDate) ) {
            throw new LibraryException(fixingDate + " is not a valid fixing date");
        }
        return fixingCalendar().advance(fixingDate, fixingDays, TimeUnit.Days);
    }

    //
    // implements Observer
    //

    @Override
    public void update() {
        notifyObservers();
    }

}
