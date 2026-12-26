/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.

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
package org.jquantlib.experimental.inflation;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.time.*;

/**
 * What {@link YoYOptionletStripper} and {@link KInterpolatedYoYOptionletVolatilitySurface} ask of a surface of
 * year-on-year cap and floor prices. {@link YoYCapFloorTermPriceSurface} is such a surface.
 *
 * @author JQuantLib migration team
 */
public interface YoYCapFloorTermPriceSurfaceLike {

    /** Reference date of the surface (cf. {@code TermStructure::referenceDate()}). */
    Date referenceDate();

    /** Day counter used to compute year fractions. */
    DayCounter dayCounter();

    /** Calendar (cf. {@code TermStructure::calendar()}). */
    Calendar calendar();

    /** Time-from-reference for a given date (cf. {@code TermStructure::timeFromReference()}). */
    double timeFromReference(Date d);

    /** Business-day convention used for date adjustments. */
    BusinessDayConvention businessDayConvention();

    /** YoY index this surface is linked to. */
    YoYInflationIndex yoyIndex();

    /** Implied YoY term structure (extracted from cap/floor data + nominal curve). */
    YoYInflationTermStructure yoyTS();

    /** Observation lag for the YoY rate (typically 2-3 months). */
    Period observationLag();

    /** Sampling frequency of the underlying YoY rate. */
    Frequency frequency();

    /** Whether the underlying index is point-in-time interpolated. */
    boolean indexIsInterpolated();

    /** Number of fixing days for the YoY index. */
    int fixingDays();

    /** Surface base date (typically baseDate of the YoY index). */
    Date baseDate();

    /** Cap strikes (sorted ascending). */
    double[] capStrikes();

    /** Floor strikes (sorted ascending). */
    double[] floorStrikes();

    /** All strikes (caps and floors merged + sorted). */
    double[] strikes();

    /** Available cap/floor maturities (tenors). */
    Period[] maturities();

    /** The date of the first maturity. */
    Date minMaturity();

    /** Convert a tenor to a YoY option date. */
    Date yoyOptionDateFromTenor(Period p);

    /** Cap price for a given (tenor, strike). */
    double capPrice(Period d, double strike);

    /** Floor price for a given (tenor, strike). */
    double floorPrice(Period d, double strike);

    /** Cap price for a given (date, strike). */
    double capPrice(Date d, double strike);

    /** Floor price for a given (date, strike). */
    double floorPrice(Date d, double strike);
}
