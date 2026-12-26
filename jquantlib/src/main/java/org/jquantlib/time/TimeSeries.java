/*
 Copyright (C) 2008 Srinivas Hasti
 Copyright (C) 2010 Ricahrd Gomes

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

package org.jquantlib.time;

import java.util.AbstractMap.SimpleImmutableEntry;
import java.util.Map;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;

/**
 * Container for historical data
 * <p>
 * This class acts as a generic repository for a set of historical data. Any single datum can be accessed through its
 * date, while sets of consecutive data can be accessed through iterators.
 * <p>
 * This class is intended to keep closest compatibility with QuantLib/C++ as possible, being nothing more than a
 * shortcut to class {@link Series}, where the first parametric type is fixed as {@link Date}.
 *
 * @author Richard Gomes
 * @see Series
 */
public class TimeSeries< V > extends Series< Date, V > {

    public TimeSeries(final Class< V > classV) {
        super(Date.class, classV);
    }

    /**
     * Constructs a {@link TimeSeries} pre-populated from an arbitrary
     * {@link Map} of date/value pairs. Mirrors C++ v1.42.1
     * {@code ql/timeseries.hpp}'s parametric custom-container constructor
     * ({@code TimeSeries<T, boost::unordered_map<Date, T>>}), which accepts
     * any map-like container of (Date, value) entries.
     * <p>
     * Entries are copied into the internal sorted {@link java.util.TreeMap}
     * delegate, so iteration order remains ascending by date regardless of
     * the input container's iteration order. Accepts any {@link Map}
     * implementation (e.g., {@link java.util.HashMap}, {@link java.util.LinkedHashMap}).
     *
     * @param classV runtime class token for the value type
     * @param data   source map of date-keyed entries; null is treated as
     *               empty
     */
    public TimeSeries(final Class< V > classV, final Map< Date, V > data) {
        super(Date.class, classV);
        if (data != null) {
            for (final Map.Entry< Date, V > e : data.entrySet()) {
                put(e.getKey(), e.getValue());
            }
        }
    }

    @Override
    public V put(final Date date, final V value) {
        return super.put(date.clone(), value);
    }

    @Override
    public void putAll(final Map< ? extends Date, ? extends V > data) {
        data.forEach(this::put);
    }

    /**
     * Returns the entry for a date, inserting {@code Null<V>()} if absent.
     * As in QuantLib v1.44.1, {@code ql/timeseries.hpp:235-242}, the key is
     * a value and the entry cannot be used to replace the datum.
     */
    public Map.Entry< Date, V > find(final Date date) {
        V value = get(date);
        if (value == null && !containsKey(date)) {
            value = missingValue();
            put(date, value);
        }
        return new SimpleImmutableEntry<>(date.clone(), value);
    }

    /** QuantLib v1.44.1, ql/utilities/null.hpp:35-46. */
    private V missingValue() {
        if (classV == Double.class) {
            return classV.cast(Constants.NULL_REAL);
        }
        if (classV == Float.class) {
            return classV.cast(Float.MAX_VALUE);
        }
        if (classV == Integer.class) {
            return classV.cast(Constants.NULL_INTEGER);
        }
        if (classV == Long.class) {
            return classV.cast((long) Constants.NULL_INTEGER);
        }
        try {
            return classV.getConstructor().newInstance();
        } catch (final ReflectiveOperationException e) {
            throw new LibraryException("cannot construct a missing value for " + classV.getName(), e);
        }
    }

    /** The first date with a value. */
    public Date firstDate() {
        QL.require(!isEmpty(), "empty timeseries");
        return firstKey().clone();
    }

    /** The last date with a value. */
    public Date lastDate() {
        QL.require(!isEmpty(), "empty timeseries");
        return lastKey().clone();
    }

}
