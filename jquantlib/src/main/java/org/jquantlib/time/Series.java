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

import org.jquantlib.QL;

import java.util.*;
import java.util.function.UnaryOperator;

/**
 * Container for historical data
 * <p>
 * This class acts as a generic repository for a set of historical data. Any single datum can be accessed through its
 * date, while sets of consecutive data can be accessed through iterators.
 *
 * @author Srinivas Hasti
 * @author Richard Gomes
 * @see TimeSeriesDouble
 */
public class Series< K, V > implements NavigableMap< K, V > {

    private static final String UNSUPPORTED_KEY_OBJECT = "only Long and Date are acceptable as key objects";
    private static final String UNSUPPORTED_VALUE_OBJECT = "only Double and IntervalPrice are acceptable as value objects";

    //
    // private fields
    //

    private final NavigableMap< K, V > delegate;

    private final Class< K > classK;
    final Class< V > classV;

    //
    // public constructors
    //

    public Series(final Class< K > classK, final Class< V > classV) {
        this(classK, classV, new TreeMap<>());
    }

    private Series(final Class< K > classK, final Class< V > classV, final NavigableMap< K, V > delegate) {
        QL.require(classK != null, "Generic type <K> is null");
        QL.require(classV != null, "Generic type <V> is null");

        this.classK = classK;
        this.classV = classV;

        this.delegate = delegate;
    }

    // QuantLib v1.44.1, ql/timeseries.hpp:102-110,245-251. Map keys are copied on insertion
    // and cannot be changed through an iterator. Keep the Java views backed by the same map.
    private K copyKey(final K key) {
        return classK == Date.class && key != null ? classK.cast(((Date) key).clone()) : key;
    }

    // QuantLib v1.44.1 timeseries.hpp:96-110,235-242,253-259. A date stored
    // as a datum is a value too, including when read through a map view.
    private V copyValue(final V value) {
        return classK == Date.class && classV == Date.class && value != null
                ? classV.cast(((Date) value).clone()) : value;
    }

    private NavigableMap< K, V > view(final NavigableMap< K, V > map) {
        return classK == Date.class ? new Series<>(classK, classV, map) : map;
    }

    private Entry< K, V > copyEntry(final Entry< K, V > entry) {
        return classK == Date.class && entry != null
                ? new AbstractMap.SimpleImmutableEntry<>(copyKey(entry.getKey()), copyValue(entry.getValue())) : entry;
    }

    //
    // implements NavigableMap<K,V>
    //

    @Override
    public java.util.Map.Entry< K, V > ceilingEntry(final K key) {
        return copyEntry(delegate.ceilingEntry(key));
    }

    @Override
    public K ceilingKey(final K key) {
        return copyKey(delegate.ceilingKey(key));
    }

    @Override
    public void clear() {
        delegate.clear();
    }

    @Override
    public Comparator< ? super K > comparator() {
        return delegate.comparator();
    }

    @Override
    public boolean containsKey(final Object key) {
        return delegate.containsKey(key);
    }

    @Override
    public boolean containsValue(final Object value) {
        return delegate.containsValue(value);
    }

    @Override
    public NavigableSet< K > descendingKeySet() {
        return keys(delegate.descendingKeySet());
    }

    @Override
    public NavigableMap< K, V > descendingMap() {
        return view(delegate.descendingMap());
    }

    @Override
    public Set< java.util.Map.Entry< K, V > > entrySet() {
        final Set< Entry< K, V > > entries = delegate.entrySet();
        if ( classK != Date.class ) {
            return entries;
        }
        return new AbstractSet<>() {
            @Override public int size() { return entries.size(); }
            @Override public boolean contains(final Object o) { return entries.contains(o); }
            @Override public boolean remove(final Object o) { return entries.remove(o); }
            @Override public void clear() { entries.clear(); }

            @Override
            public Iterator< Entry< K, V > > iterator() {
                return mapIterator(entries.iterator(), LiveEntry::new);
            }
        };
    }

    @Override
    public boolean equals(final Object o) {
        return delegate.equals(o);
    }

    @Override
    public java.util.Map.Entry< K, V > firstEntry() {
        return copyEntry(delegate.firstEntry());
    }

    @Override
    public K firstKey() {
        return copyKey(delegate.firstKey());
    }

    @Override
    public java.util.Map.Entry< K, V > floorEntry(final K key) {
        return copyEntry(delegate.floorEntry(key));
    }

    @Override
    public K floorKey(final K key) {
        return copyKey(delegate.floorKey(key));
    }

    @Override
    public V get(final Object key) {
        return copyValue(delegate.get(key));
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }

    @Override
    public NavigableMap< K, V > headMap(final K toKey, final boolean inclusive) {
        return view(delegate.headMap(copyKey(toKey), inclusive));
    }

    @Override
    public SortedMap< K, V > headMap(final K toKey) {
        return headMap(toKey, false);
    }

    @Override
    public java.util.Map.Entry< K, V > higherEntry(final K key) {
        return copyEntry(delegate.higherEntry(key));
    }

    @Override
    public K higherKey(final K key) {
        return copyKey(delegate.higherKey(key));
    }

    @Override
    public boolean isEmpty() {
        return delegate.isEmpty();
    }

    @Override
    public Set< K > keySet() {
        return navigableKeySet();
    }

    @Override
    public java.util.Map.Entry< K, V > lastEntry() {
        return copyEntry(delegate.lastEntry());
    }

    @Override
    public K lastKey() {
        return copyKey(delegate.lastKey());
    }

    @Override
    public java.util.Map.Entry< K, V > lowerEntry(final K key) {
        return copyEntry(delegate.lowerEntry(key));
    }

    @Override
    public K lowerKey(final K key) {
        return copyKey(delegate.lowerKey(key));
    }

    @Override
    public NavigableSet< K > navigableKeySet() {
        return keys(delegate.navigableKeySet());
    }

    @Override
    public java.util.Map.Entry< K, V > pollFirstEntry() {
        return delegate.pollFirstEntry();
    }

    @Override
    public java.util.Map.Entry< K, V > pollLastEntry() {
        return delegate.pollLastEntry();
    }

    @Override
    public V put(final K key, final V value) {
        return delegate.put(copyKey(key), copyValue(value));
    }

    @Override
    public void putAll(final Map< ? extends K, ? extends V > m) {
        if ( classK == Date.class ) {
            m.forEach(this::put);
        } else {
            delegate.putAll(m);
        }
    }

    @Override
    public V remove(final Object key) {
        return delegate.remove(key);
    }

    @Override
    public int size() {
        return delegate.size();
    }

    @Override
    public NavigableMap< K, V > subMap(final K fromKey, final boolean fromInclusive, final K toKey,
            final boolean toInclusive) {
        return view(delegate.subMap(copyKey(fromKey), fromInclusive, copyKey(toKey), toInclusive));
    }

    @Override
    public SortedMap< K, V > subMap(final K fromKey, final K toKey) {
        return subMap(fromKey, true, toKey, false);
    }

    @Override
    public NavigableMap< K, V > tailMap(final K fromKey, final boolean inclusive) {
        return view(delegate.tailMap(copyKey(fromKey), inclusive));
    }

    @Override
    public SortedMap< K, V > tailMap(final K fromKey) {
        return tailMap(fromKey, true);
    }

    @Override
    public Collection< V > values() {
        final Collection< V > values = delegate.values();
        if ( classK != Date.class || classV != Date.class ) {
            return values;
        }
        return new AbstractCollection<>() {
            @Override public int size() { return values.size(); }
            @Override public boolean contains(final Object o) { return values.contains(o); }
            @Override public void clear() { values.clear(); }

            @Override
            public Iterator< V > iterator() {
                return mapIterator(values.iterator(), Series.this::copyValue);
            }
        };
    }

    private static < T > Iterator< T > mapIterator(final Iterator< T > iterator,
            final UnaryOperator< T > copy) {
        return new Iterator<>() {
            @Override public boolean hasNext() { return iterator.hasNext(); }
            @Override public T next() { return copy.apply(iterator.next()); }
            @Override public void remove() { iterator.remove(); }
        };
    }

    // Unlike the entries from firstEntry and floorEntry, these allow setValue.
    private final class LiveEntry implements Entry< K, V > {
        private final Entry< K, V > entry;

        private LiveEntry(final Entry< K, V > entry) {
            this.entry = entry;
        }

        @Override public K getKey() { return copyKey(entry.getKey()); }
        @Override public V getValue() { return copyValue(entry.getValue()); }
        @Override public V setValue(final V value) { return entry.setValue(copyValue(value)); }
        @Override public boolean equals(final Object o) { return entry.equals(o); }
        @Override public int hashCode() { return entry.hashCode(); }
        @Override public String toString() { return entry.toString(); }
    }

    private NavigableSet< K > keys(final NavigableSet< K > keys) {
        return classK == Date.class ? new KeyView<>(keys, this::copyKey) : keys;
    }

    static final class KeyView< K > extends AbstractSet< K > implements NavigableSet< K > {
        private final NavigableSet< K > set;
        private final UnaryOperator< K > copy;

        KeyView(final NavigableSet< K > set, final UnaryOperator< K > copy) {
            this.set = set;
            this.copy = copy;
        }

        private NavigableSet< K > keys(final NavigableSet< K > subset) {
            return new KeyView<>(subset, copy);
        }

        @Override public int size() { return set.size(); }
        @Override public boolean contains(final Object o) { return set.contains(o); }
        @Override public boolean remove(final Object o) { return set.remove(o); }
        @Override public void clear() { set.clear(); }
        @Override public Comparator< ? super K > comparator() { return set.comparator(); }
        @Override public K first() { return copy.apply(set.first()); }
        @Override public K last() { return copy.apply(set.last()); }
        @Override public K ceiling(final K k) { return copy.apply(set.ceiling(k)); }
        @Override public K floor(final K k) { return copy.apply(set.floor(k)); }
        @Override public K higher(final K k) { return copy.apply(set.higher(k)); }
        @Override public K lower(final K k) { return copy.apply(set.lower(k)); }
        @Override public K pollFirst() { return set.pollFirst(); }
        @Override public K pollLast() { return set.pollLast(); }
        @Override public NavigableSet< K > descendingSet() { return keys(set.descendingSet()); }
        @Override public SortedSet< K > headSet(final K to) { return headSet(to, false); }
        @Override public SortedSet< K > tailSet(final K from) { return tailSet(from, true); }
        @Override public SortedSet< K > subSet(final K from, final K to) { return subSet(from, true, to, false); }

        @Override
        public Iterator< K > iterator() {
            return mapIterator(set.iterator(), copy);
        }

        @Override
        public Iterator< K > descendingIterator() {
            return mapIterator(set.descendingIterator(), copy);
        }

        @Override
        public NavigableSet< K > headSet(final K to, final boolean inclusive) {
            return keys(set.headSet(copy.apply(to), inclusive));
        }

        @Override
        public NavigableSet< K > tailSet(final K from, final boolean inclusive) {
            return keys(set.tailSet(copy.apply(from), inclusive));
        }

        @Override
        public NavigableSet< K > subSet(final K from, final boolean includeFrom, final K to, final boolean includeTo) {
            return keys(set.subSet(copy.apply(from), includeFrom, copy.apply(to), includeTo));
        }
    }
}
