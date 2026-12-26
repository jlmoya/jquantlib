/*
 Copyright (C) 2011 Tim Blackler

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
 Copyright (C) 2004, 2005, 2006, 2007 Ferdinando Ametrano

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

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.annotation.Rate;
import org.jquantlib.lang.annotation.Time;
import org.jquantlib.termstructures.inflation.Seasonality;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Pair;

/**
 *
 * Base class for year-on-year inflation term structures.
 *
 * @author Tim Blackler
 *
 */

public abstract class YoYInflationTermStructure extends InflationTermStructure {

    protected YoYInflationTermStructure(final Date baseDate, final double baseYoYRate, final Frequency frequency,
            final DayCounter dayCounter) {
        this(baseDate, baseYoYRate, frequency, dayCounter, null);
    }

    protected YoYInflationTermStructure(final Date baseDate, final double baseYoYRate, final Frequency frequency,
            final DayCounter dayCounter, final Seasonality seasonality) {
        super(baseDate, frequency, dayCounter, seasonality, baseYoYRate);
    }

    protected YoYInflationTermStructure(final Date referenceDate, final Date baseDate, final double baseYoYRate,
            final Frequency frequency, final DayCounter dayCounter) {
        this(referenceDate, baseDate, baseYoYRate, frequency, dayCounter, null);
    }

    protected YoYInflationTermStructure(final Date referenceDate, final Date baseDate, final double baseYoYRate,
            final Frequency frequency, final DayCounter dayCounter, final Seasonality seasonality) {
        super(referenceDate, baseDate, frequency, dayCounter, seasonality, baseYoYRate);
    }

    protected YoYInflationTermStructure(final int settlementDays, final Calendar calendar, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter) {
        this(settlementDays, calendar, baseDate, baseYoYRate, frequency, dayCounter, null);
    }

    protected YoYInflationTermStructure(final int settlementDays, final Calendar calendar, final Date baseDate,
            final double baseYoYRate, final Frequency frequency, final DayCounter dayCounter,
            final Seasonality seasonality) {
        super(settlementDays, calendar, baseDate, frequency, dayCounter, seasonality, baseYoYRate);
    }

    public /*@Rate*/ double yoyRate(final Date date) {
        return this.yoyRate(date, false);
    }

    /** The rate of the inflation period that contains the date, with the seasonality if there is one. */
    public /*@Rate*/ double yoyRate(final Date date, final boolean extrapolate) {
        return this.yoyRate(date, new Period(0, TimeUnit.Days), false, extrapolate);
    }

    /** @deprecated use the method without a lag */
    @Deprecated
    public /*@Rate*/ double yoyRate(final Date date, final Period instObsLag) {
        return this.yoyRate(date, instObsLag, false, false);
    }

    /** @deprecated use the method without a lag */
    @Deprecated
    public /*@Rate*/ double yoyRate(final Date date, final Period instObsLag, final boolean forceLinearInterpolation) {
        return this.yoyRate(date, instObsLag, forceLinearInterpolation, false);
    }

    /**
     * The rate of the inflation period that contains the date less the lag, or one interpolated between that period and
     * the next. A lag of -1 day is taken as none.
     *
     * @deprecated use the method without a lag
     */
    @Deprecated
    public /*@Rate*/ double yoyRate(final Date date, final Period instObsLag, final boolean forceLinearInterpolation,
            final boolean extrapolate) {
        final Period useLag = instObsLag.eq(new Period(-1, TimeUnit.Days)) ? new Period(0, TimeUnit.Days) : instObsLag;
        final Date lagged = date.sub(useLag);
        final Pair< Date, Date > period = inflationPeriod(lagged, frequency());
        final Date start = period.first();
        final double rate;
        if ( forceLinearInterpolation ) {
            final Date next = period.second().add(1);
            // only the date itself is checked, so that the end of the curve can be used
            this.checkRange(date, extrapolate);
            final double y1 = this.yoyRateImpl(timeFromReference(start));
            final double y2 = this.yoyRateImpl(timeFromReference(next));
            rate = y1 + (y2 - y1) * ((double) lagged.sub(start) / next.sub(start));
        } else {
            this.checkRange(start, extrapolate);
            rate = this.yoyRateImpl(timeFromReference(start));
        }
        return hasSeasonality() ? seasonality().correctYoYRate(lagged, rate, this) : rate;
    }

    public /*@Rate*/ double yoyRate(final @Time double time) {
        return this.yoyRate(time, false);
    }

    public /*@Rate*/ double yoyRate(final @Time double time, final boolean extrapolate) {
        this.checkRange(time, extrapolate);
        return this.yoyRateImpl(time);
    }

    protected abstract /*@Rate*/ double yoyRateImpl(@Time double time);
}
