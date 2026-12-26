/*
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2009, 2014 Jose Aparicio
 Copyright (C) 2026 JQuantLib migration contributors.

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
package org.jquantlib.experimental.credit;

/**
 * A default in a path of {@link RandomLM}: which name and when. The events are ordered by time.
 *
 * <p>Port of {@code simEvent<RandomDefaultLM<copulaPolicy, USNG> >} in
 * {@code ql/experimental/credit/randomdefaultlatentmodel.hpp}.
 */
public class DefaultSimEvent implements Comparable< DefaultSimEvent > {

    /** Index of the defaulting name within the basket's pool ordering. */
    public final int nameIdx;
    /** Days from the curve reference date to the simulated default date. */
    public final int dayFromRef;

    public DefaultSimEvent(final int nameIdx, final int dayFromRef) {
        // QuantLib v1.44.1 randomdefaultlatentmodel.hpp:793-796 packs both unsigned fields.
        this.nameIdx = nameIdx & 0xFFFF;
        this.dayFromRef = dayFromRef & 0xFFFF;
    }

    @Override
    public int compareTo(final DefaultSimEvent other) {
        return Integer.compare(this.dayFromRef, other.dayFromRef);
    }

    @Override
    public String toString() {
        return "DefaultSimEvent[name=" + nameIdx + ", day=" + dayFromRef + "]";
    }
}
