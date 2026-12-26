/*
 Copyright (C) 2008 Richard Gomes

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
 Copyright (C) 2004, 2005, 2006 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.termstructures;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.DefaultExtrapolator;
import org.jquantlib.math.interpolations.Extrapolator;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.DataFormatters;
import org.jquantlib.util.DefaultObservable;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;

import java.util.List;

/**
 * Basic term-structure functionality.
 *
 * <p><b>More Details about constructors:</b>
 * <p>There are three ways in which a term structure can keep
 * track of its reference date:
 * <li>such date is fixed;</li>
 * <li>such date is determined by advancing the current date of a given number of business days;</li>
 * <li>such date is based on the reference date of some other structure.</li>
 *
 * <p>Case 1: The constructor taking a date is to be used.
 * The default implementation of {@link TermStructure#referenceDate()} will then return such date.
 *
 * <p>Case 2: The constructor taking a number of days and a calendar is to be used
 * so that {@link TermStructure#referenceDate()} will return a date calculated based on the current evaluation date and
 * the term structure and observers will be notified when the evaluation date changes.
 *
 * <p>Case 3: The {@link TermStructure#referenceDate()} method must
 * be overridden in derived classes so that it fetches and return the appropriate date.
 *
 * @author Richard Gomes
 */
public abstract class AbstractTermStructure implements TermStructure {

    static private final String THIS_METHOD_MUST_BE_OVERRIDDEN = "This method must be overridden";

    //
    // private fields
    //
    /**
     * Beware that this variable must always be accessed via {@link #dayCounter()} method. Extended classes have the
     * option to redefine semantics of a day counter by keeping their own private dayCounter variable and providing
     * their own version of {@link #dayCounter()} method. When extended classes fail to provide their version of
     * {@link #dayCounter()} method, <i><b>this</b>.getDayCounter</i> must throw an {@link IllegalStateException}
     * because the private variable dayCounter was never initialised.
     *
     * @see #getDayCounter
     */
    private final DayCounter dayCounter;
    private final int settlementDays;
    /**
     * This variable must be <i>true</i> when Case 2; <i>false</i> otherwise
     */
    private final boolean moving;
    /**
     * Implements multiple inheritance via delegate pattern to a inner class
     *
     * @see Extrapolator
     */
    private final DefaultExtrapolator delegatedExtrapolator = new DefaultExtrapolator();

    //
    // private final fields
    //
    /**
     * Implements multiple inheritance via delegate pattern to an inner class.
     *
     * <p>Phase 2x A.4: switched to {@link
     * org.jquantlib.util.WeakReferenceObservable} — engines / coupons / other observers from completed tests would
     * otherwise pile up on the term structure's observer list (strong refs) and cascade on every
     * {@code Settings.setEvaluationDate} call.
     *
     * @see Observable
     * @see DefaultObservable
     */
    private final Observable delegatedObservable = new org.jquantlib.util.WeakReferenceObservable(this);
    /**
     * Beware that this variable must always be accessed via {@link #calendar()} method. Extended classes have the
     * option to redefine semantics of a calendar by keeping their own private calendar variable and providing their own
     * version of {@link #calendar()} method. When extended classes fail to provide their version of {@link #calendar()}
     * method, <i><b>this</b>.getCalendar</i> must throw an {@link IllegalStateException} because the private variable
     * calendar was never initialised.
     *
     * @see #calendar
     */
    protected Calendar calendar;

    //
    // protected fields
    //
    /**
     * <p>Case 1: The constructor taking a date is to be used.
     * The default implementation of {@link TermStructure#referenceDate()} will then return such date.
     *
     * <p>Case 2: The constructor taking a number of days and a calendar is to be used
     * so that {@link TermStructure#referenceDate()} will return a date calculated based on the current evaluation date
     * and the term structure and observers will be notified when the evaluation date changes.
     *
     * <p>Case 3: The {@link TermStructure#referenceDate()} method must
     * be overridden in derived classes so that it fetches and return the appropriate date.
     */
    private Date referenceDate;

    //
    // public constructors
    //
    /**
     * This variable must be <i>false</i> when Case 2; <i>true</i> otherwise
     */
    private boolean updated;
    /**
     * Re-entrancy guard for {@link #update()} — mirrors C++ LazyObject {@code updating_} flag
     * (ql/patterns/lazyobject.hpp).
     *
     * <p>Set {@code true} during {@link #update()} execution to break
     * observer-cycles that would otherwise cause a {@link StackOverflowError}. Most notably, inflation curve bootstrap
     * creates: {@code pZITS → hz.Link → ii → helpers → pZITS} — without this guard the recursive notification chain
     * never terminates.
     */
    private boolean updating_ = false;

    /**
     * <p>This constructor requires an override of method {@link TermStructure#referenceDate()} in
     * derived classes so that it fetches and return the appropriate reference date. This is the <i>Case 3</i> described
     * on the top of this class.
     *
     * @see TermStructure documentation for more details about constructors.
     */
    public AbstractTermStructure() {
        this(new DayCounter());
    }

    /**
     * <p>This constructor requires an override of method {@link TermStructure#referenceDate()} in
     * derived classes so that it fetches and return the appropriate reference date. This is the <i>Case 3</i> described
     * on the top of this class.
     *
     * @see TermStructure documentation for more details about constructors.
     */
    public AbstractTermStructure(final DayCounter dc) {
        QL.require(dc != null, "day counter must be informed");
        this.calendar = new Calendar();
        this.settlementDays = Constants.NULL_NATURAL;
        this.dayCounter = dc;

        // When Case 1 or Case 3
        this.moving = false;
        this.updated = true;

        this.referenceDate = new Date();
    }

    /**
     * Initialize with a fixed reference date
     *
     * <p>This constructor takes a date to be used.
     * The default implementation of {@link TermStructure#referenceDate()} will then return such date. This is the
     * <i>Case 1</i> described on the top of this class.
     *
     * @see TermStructure documentation for more details about constructors.
     */
    public AbstractTermStructure(final Date referenceDate, final Calendar calendar) {
        this(referenceDate, calendar, new DayCounter());
    }

    /**
     * Initialize with a fixed reference date
     *
     * <p>This constructor takes a date to be used.
     * The default implementation of {@link TermStructure#referenceDate()} will then return such date. This is the
     * <i>Case 1</i> described on the top of this class.
     *
     * @see TermStructure documentation for more details about constructors.
     */
    public AbstractTermStructure(final Date referenceDate, final Calendar calendar, final DayCounter dc) {
        QL.require(referenceDate != null, "reference date must be informed");
        QL.require(calendar != null, "calendar must be informed");
        QL.require(dc != null, "day counter must be informed");

        this.settlementDays = Constants.NULL_NATURAL;
        this.calendar = calendar;
        this.dayCounter = dc;

        // When Case 1 or Case 3
        this.moving = false;
        this.updated = true;

        // initialize reference date with this class as observer
        this.referenceDate = referenceDate.clone();
    }

    //
    // protected methods
    //

    /**
     * Calculate the reference date based on the global evaluation date
     *
     * <p>This constructor takes a number of days and a calendar to be used
     * so that {@link TermStructure#referenceDate()} will return a date calculated based on the current evaluation date
     * and the term structure. This class will be notified when the evaluation date changes. This is the <i>Case 2</i>
     * described on the top of this class.
     *
     * @see TermStructure documentation for more details about constructors.
     */
    public AbstractTermStructure(final int settlementDays, final Calendar calendar) {
        this(settlementDays, calendar, new DayCounter());
    }

    /**
     * Calculate the reference date based on the global evaluation date
     *
     * <p>This constructor takes a number of days and a calendar to be used
     * so that {@link TermStructure#referenceDate()} will return a date calculated based on the current evaluation date
     * and the term structure. This class will be notified when the evaluation date changes. This is the <i>Case 2</i>
     * described on the top of this class.
     *
     * @see TermStructure documentation for more details about constructors.
     */
    public AbstractTermStructure(final int settlementDays, final Calendar calendar, final DayCounter dc) {
        this(settlementDays, calendar, dc, true);
    }

    AbstractTermStructure(final int settlementDays, final Calendar calendar, final DayCounter dc,
            final boolean observeImmediately) {
        this.settlementDays = settlementDays;
        this.calendar = calendar;
        this.dayCounter = dc;

        // When Case 2
        this.moving = true;
        this.updated = false;

        if ( observeImmediately ) {
            observeEvaluationDate();
        }
    }

    final void observeEvaluationDate() {
        new Settings().evaluationDate().addObserver(this);
    }

    //
    // implements TermStructure
    //

    /**
     * This method performs date-range check
     */
    protected void checkRange(final Date d, final boolean extrapolate) /* @ReadOnly */ {
        if (!d.ge(referenceDate())) {
            throw new LibraryException("date (" + d + ") before reference date (" + referenceDate() + ")");
        }
        if (!(extrapolate || allowsExtrapolation() || d.le(maxDate()))) {
            throw new LibraryException("date (" + d + ") is past max curve date (" + maxDate() + ")");
        }
    }

    /**
     * This method performs date-range check
     */
    protected void checkRange(/*@Time*/ final double t, final boolean extrapolate) /* @ReadOnly */ {
        if (!(t >= 0.0)) {
            throw new LibraryException("negative time (" + DataFormatters.number(t) + ") given");
        }
        if (!(extrapolate || allowsExtrapolation() || t <= maxTime() || Closeness.isCloseEnough(t, maxTime()))) {
            throw new LibraryException("time (" + DataFormatters.number(t) + ") is past max curve time (" + DataFormatters.number(maxTime()) + ")");
        }
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.TermStructure#calendar()
     */
    @Override
    public Calendar calendar() /* @ReadOnly */ {
        QL.require(this.calendar != null, THIS_METHOD_MUST_BE_OVERRIDDEN);
        return calendar;
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.TermStructure#settlementDays()
     */
    public /*@Natural*/ int settlementDays() /* @ReadOnly */ {
        QL.require(settlementDays != Constants.NULL_NATURAL, "settlement days not provided for this instance");
        return settlementDays;
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.TermStructure#timeFromReference(org.jquantlib.util.Date)
     */
    @Override
    public final /*@Time*/ double timeFromReference(final Date date) /* @ReadOnly */ {
        return dayCounter().yearFraction(referenceDate(), date);
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.TermStructure#dayCounter()
     */
    @Override
    public DayCounter dayCounter() /* @ReadOnly */ {
        QL.require(this.dayCounter != null, THIS_METHOD_MUST_BE_OVERRIDDEN);
        return dayCounter;
    }

    //
    // implements Extrapolator
    //

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.TermStructure#maxTime()
     */
    @Override
    public /*@Time*/ double maxTime() /* @ReadOnly */ {
        return timeFromReference(maxDate());
    }

    /* (non-Javadoc)
     * @see org.jquantlib.termstructures.TermStructure#referenceDate()
     */
    @Override
    public Date referenceDate() /* @ReadOnly */ {
        if ( !updated ) {
            final Date today = new Settings().evaluationDate();
            referenceDate = calendar().advance(today, settlementDays, TimeUnit.Days);
            updated = true;
        }
        return referenceDate.clone();
    }

    /**
     * @return
     */
    @Override
    public final boolean allowsExtrapolation() {
        return delegatedExtrapolator.allowsExtrapolation();
    }

    @Override
    public void disableExtrapolation() {
        delegatedExtrapolator.disableExtrapolation();
    }

    //
    // implements Observer
    //

    @Override
    public void enableExtrapolation() {
        delegatedExtrapolator.enableExtrapolation();
    }

    /** Whether the reference date follows the evaluation date. */
    protected final boolean isMoving() {
        return moving;
    }

    /** For a class whose own {@link #update()} notifies the observers. */
    protected final void invalidateReferenceDate() {
        if ( moving ) {
            updated = false;
        }
    }

    //
    // implements Observable
    //

    @Override
    public void update() {
        // Re-entrancy guard — mirrors C++ LazyObject::update() updating_ flag.
        // Breaks circular observer chains created during inflation bootstrap:
        //   pZITS → hz.Link → ii → helpers → pZITS
        if ( updating_ ) {
            return;
        }
        updating_ = true;
        try {
            if ( moving ) {
                updated = false;
            }
            notifyObservers();
        } finally {
            updating_ = false;
        }
    }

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
