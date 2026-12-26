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
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.util.Observable;
import org.jquantlib.util.ObservableValue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Predicate;

import static org.jquantlib.util.DataFormatters.number;

public class IndexManager {

    private static final long serialVersionUID = -9204254124065694863L;

    private static volatile IndexManager instance;

    private final Map< String, TimeSeries< Double > > data = new ConcurrentSkipListMap<>(new CaseInsensitiveCompare());
    private final Map< String, Observable > notifiers = new ConcurrentHashMap<>();

    private IndexManager() {
        // singleton
    }

    public static IndexManager getInstance() {
        if ( instance == null ) {
            synchronized ( IndexManager.class ) {
                if ( instance == null ) {
                    instance = new IndexManager();
                }
            }
        }
        return instance;
    }

    /** The names of the indexes for which fixings were stored. */
    public List< String > histories() {
        return new ArrayList<>(data.keySet());
    }

    public boolean hasHistory(final String name) {
        return data.containsKey(name);
    }

    /** The history of an index, which is empty for an index without fixings. */
    public TimeSeries< Double > getHistory(final String name) {
        return data.computeIfAbsent(name, n -> new TimeSeries< Double >(Double.class));
    }

    public void setHistory(final String name, final TimeSeries< Double > history) {
        tellObservers(name);
        data.put(name, history);
    }

    public void clearHistory(final String name) {
        tellObservers(name);
        data.remove(name);
    }

    public void clearHistories() {
        data.keySet().forEach(this::tellObservers);
        data.clear();
    }

    /**
     * An object that nobody uses any more stays registered until it is garbage-collected, and it must not keep the
     * history from changing. C++ throws.
     */
    private void tellObservers(final String name) {
        try {
            notifier(name).notifyObservers();
        } catch ( final LibraryException e ) {
            QL.warn(e.getMessage());
        }
    }

    /**
     * Stores the valid fixings, except those for which there is already another value, and complains about the last one
     * left out.
     */
    public void addFixings(final String name, final Iterator< Date > dates, final Iterator< Double > values,
            final boolean forceOverwrite, final Predicate< Date > isValidFixingDate) {
        final TimeSeries< Double > history = getHistory(name);
        String invalid = null;
        Date duplicatedDate = null;
        double duplicatedValue = Constants.NULL_REAL;
        while ( dates.hasNext() ) {
            final Date date = dates.next();
            final double value = values.next();
            final double currentValue = valueOf(history, date);
            if ( !isValidFixingDate.test(date) ) {
                // QuantLib v1.44.1, indexmanager.hpp:82-86: even a rejected date is looked up with non-const [].
                history.find(date);
                invalid = date.weekday() + " " + date + ", " + number(value);
            } else if ( forceOverwrite || currentValue == Constants.NULL_REAL ) {
                history.put(date, value);
            } else if ( !Closeness.isClose(currentValue, value) ) {
                duplicatedDate = date;
                duplicatedValue = value;
            }
        }
        notifier(name).notifyObservers();
        QL.require(invalid == null, "At least one invalid fixing provided: " + invalid);
        if ( duplicatedDate != null ) {
            throw new LibraryException("At least one duplicated fixing provided: " + duplicatedDate + ", "
                    + number(duplicatedValue) + " while " + number(valueOf(history, duplicatedDate))
                    + " value is already present");
        }
    }

    public boolean hasHistoricalFixing(final String name, final Date fixingDate) {
        final TimeSeries< Double > history = data.get(name);
        return history != null && valueOf(history, fixingDate) != Constants.NULL_REAL;
    }

    private static double valueOf(final TimeSeries< Double > history, final Date date) {
        final Double value = history.get(date);
        return value == null ? Constants.NULL_REAL : value;
    }

    /** The object that tells the observers of all indexes with this name about new fixings. */
    public Observable notifier(final String name) {
        return notifiers.computeIfAbsent(name, n -> new ObservableValue< String >(n));
    }

}
