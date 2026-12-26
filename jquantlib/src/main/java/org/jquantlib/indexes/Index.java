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
import org.jquantlib.math.Constants;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;

import java.util.Iterator;
import java.util.List;

/**
 * Purely virtual base class for indexes
 *
 * @author Srinivas Hasti
 */
public abstract class Index implements Observable {

    //
    // public abstract methods
    //

    /**
     * Implements multiple inheritance via delegate pattern to an inner class.
     *
     * <p>Uses {@link
     * org.jquantlib.util.WeakReferenceObservable} — inflation/IBOR coupons from completed tests would otherwise pile up
     * on the index's observer list (strong refs) and cascade on every {@code Settings.setEvaluationDate} call.
     */
    private final Observable delegatedObservable = new org.jquantlib.util.WeakReferenceObservable(this);

    /**
     * @return name of the Index
     */
    public abstract String name();

    /**
     * @return the calendar defining valid fixing dates
     */
    public abstract Calendar fixingCalendar();

    /**
     * @return TRUE if the fixing date is a valid one
     */
    public abstract boolean isValidFixingDate(Date fixingDate);

    //
    // public methods
    //

    /**
     * @return the fixing at the given date. The date passed as arguments must be the actual calendar date of the
     * fixing; no settlement days must be used.
     */
    public abstract double fixing(Date fixingDate, boolean forecastTodaysFixing);

    /**
     * @return a copy of the fixing history
     */
    public TimeSeries< Double > timeSeries() {
        return IndexManager.getInstance().getHistory(name());
    }

    final TimeSeries< Double > storedFixings() {
        return IndexManager.getInstance().history(name());
    }

    /**
     * Stores the historical fixing at the given date
     * <p>
     * The date passed as arguments must be the actual calendar date of the fixing; no settlement days must be used.
     */
    public void addFixing(final Date date, final double value) {
        addFixing(date, value, false);
    }

    /**
     * Stores the historical fixing at the given date
     * <p>
     * The date passed as arguments must be the actual calendar date of the fixing; no settlement days must be used.
     */
    public void addFixing(final Date date, final double value, final boolean forceOverwrite) {
        checkNativeFixingsAllowed();
        addFixings(List.of(date).iterator(), List.of(value).iterator(), forceOverwrite);
    }

    /**
     * Stores historical fixings at the given dates
     * <p>
     * The dates passed as arguments must be the actual calendar dates of the fixings; no settlement days must be used.
     */
    public final void addFixings(final Iterator< Date > dates, final Iterator< Double > values,
            final boolean forceOverwrite) {
        checkNativeFixingsAllowed();
        IndexManager.getInstance().addFixings(name(), dates, values, forceOverwrite, this::isValidFixingDate);
    }

    /** Stores the fixings of a series at its dates, which must be the actual calendar dates of the fixings. */
    public final void addFixings(final TimeSeries< Double > fixings, final boolean forceOverwrite) {
        addFixings(fixings.keySet().iterator(), fixings.values().iterator(), forceOverwrite);
    }

    /** Whether fixings can be stored for this index; if not, they are those of its underlying indexes. */
    public boolean allowsNativeFixings() {
        return true;
    }

    private void checkNativeFixingsAllowed() {
        QL.require(allowsNativeFixings(),
                "native fixings not allowed for " + name() + "; refer to underlying indices instead");
    }

    /**
     * Clear the fixings stored for the index
     */
    public final void clearFixings() {
        checkNativeFixingsAllowed();
        IndexManager.getInstance().clearHistory(name());
    }

    public double fixing(final Date fixingDate) {
        return fixing(fixingDate, false);
    }

    /** Whether a fixing was stored for the given calendar date. */
    public boolean hasHistoricalFixing(final Date fixingDate) {
        return IndexManager.getInstance().hasHistoricalFixing(name(), fixingDate);
    }

    /**
     * The fixing stored for the given calendar date, or {@link Constants#NULL_REAL} if there is none; it is not
     * forecast.
     */
    public double pastFixing(final Date fixingDate) {
        QL.require(isValidFixingDate(fixingDate), fixingDate + " is not a valid fixing date");
        final Double v = storedFixings().get(fixingDate);
        return v == null ? Constants.NULL_REAL : v.doubleValue();
    }

    //
    // implements Observable
    //

    @Override
    public void addObserver(final Observer observer) {
        delegatedObservable.addObserver(observer);
    }

    @Override
    public int countObservers() {
        return delegatedObservable.countObservers();
    }

    @Override
    public void deleteObserver(final Observer observer) {
        delegatedObservable.deleteObserver(observer);
    }

    @Override
    public void notifyObservers() {
        delegatedObservable.notifyObservers();
    }

    @Override
    public void notifyObservers(final Object arg) {
        delegatedObservable.notifyObservers(arg);
    }

    @Override
    public void deleteObservers() {
        delegatedObservable.deleteObservers();
    }

    @Override
    public List< Observer > getObservers() {
        return delegatedObservable.getObservers();
    }

}
