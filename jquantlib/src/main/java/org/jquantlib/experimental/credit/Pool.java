/*
 Copyright (C) 2026 JQuantLib migration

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
 Copyright (C) 2008 Roland Lichters
*/

package org.jquantlib.experimental.credit;

import org.jquantlib.QL;
import org.jquantlib.currencies.Currency;
import org.jquantlib.time.Period;

import java.util.*;

/**
 * Pool of issuers.
 *
 * <p>Java port of QuantLib {@code QuantLib::Pool}
 * ({@code ql/experimental/credit/pool.{hpp,cpp}}).
 *
 * <p>Each entry holds an {@link Issuer}, a default-prob {@link DefaultProbKey}
 * (the seniority/currency under which this name enters the basket), and a scalar simulation time. Insertion preserves
 * order via a parallel name vector for stable iteration matching the C++ {@code names_} field.
 *
 */
public class Pool {

    private final Map< String, Issuer > data = new HashMap<>();
    private final Map< String, Double > time = new HashMap<>();
    private final List< String > names = new ArrayList<>();
    // QuantLib v1.44.1 pool.hpp:55 and pool.cpp:77-82 iterate keys in name order.
    private final Map< String, DefaultProbKey > defaultKeys = new TreeMap<>(Pool::compareUtf8Names);

    // UTF-8 byte order is code point order. Comparing UTF-16 units would put
    // supplementary characters before U+E000 through U+FFFF.
    private static int compareUtf8Names(final String left, final String right) {
        final int end = Math.min(left.length(), right.length());
        for ( int i = 0; i < end; ) {
            final int a = left.codePointAt(i);
            final int b = right.codePointAt(i);
            if ( a != b ) {
                return Integer.compare(a, b);
            }
            i += Character.charCount(a);
        }
        return Integer.compare(left.length(), right.length());
    }

    public Pool() {
        clear();
    }

    public int size() {
        return names.size();
    }

    public final void clear() {
        data.clear();
        time.clear();
        names.clear();
        // QuantLib v1.44.1 pool.cpp:34-38 retains keys until add replaces them by name.
    }

    public boolean has(final String name) {
        return data.containsKey(name);
    }

    /** Default contract trigger: NA-Corp default key with empty currency, SeniorSec, zero grace, $1 amount. */
    public void add(final String name, final Issuer issuer) {
        add(name, issuer, new NorthAmericaCorpDefaultKey(new Currency(), Seniority.SeniorSec, new Period(), 1.0));
    }

    public void add(final String name, final Issuer issuer, final DefaultProbKey contractTrigger) {
        if ( !has(name) ) {
            data.put(name, issuer);
            time.put(name, 0.0);
            names.add(name);
            defaultKeys.put(name, contractTrigger);
        }
    }

    public Issuer get(final String name) {
        QL.require(has(name), name + " not found");
        return data.get(name);
    }

    public DefaultProbKey defaultKey(final String name) {
        QL.require(has(name), name + " not found");
        return defaultKeys.get(name);
    }

    public double getTime(final String name) {
        QL.require(has(name), name + " not found");
        return time.get(name);
    }

    public void setTime(final String name, final double t) {
        time.put(name, t);
    }

    public List< String > names() {
        return Collections.unmodifiableList(names);
    }

    public List< DefaultProbKey > defaultKeys() {
        final List< DefaultProbKey > result = new ArrayList<>(defaultKeys.size());
        result.addAll(defaultKeys.values());
        return result;
    }
}
