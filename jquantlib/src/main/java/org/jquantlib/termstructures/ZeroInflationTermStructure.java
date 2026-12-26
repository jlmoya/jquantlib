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
import org.jquantlib.math.Constants;
import org.jquantlib.termstructures.inflation.Seasonality;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Pair;

/**
 *
 * zero-coupon inflation rate Essentially the fair rate for a zero-coupon inflation swap (by definition), i.e. the zero
 * term structure uses yearly compounding, which is assumed for ZCIIS instrument quotes.
 *
 * @author Tim Blackler
 *
 */

public abstract class ZeroInflationTermStructure extends InflationTermStructure {

    protected ZeroInflationTermStructure(final Date baseDate, final Frequency frequency, final DayCounter dayCounter) {
        this(baseDate, frequency, dayCounter, null);
    }

    protected ZeroInflationTermStructure(final Date baseDate, final Frequency frequency, final DayCounter dayCounter,
            final Seasonality seasonality) {
        super(baseDate, frequency, dayCounter, seasonality, Constants.NULL_REAL);
    }

    protected ZeroInflationTermStructure(final Date referenceDate, final Date baseDate, final Frequency frequency,
            final DayCounter dayCounter) {
        this(referenceDate, baseDate, frequency, dayCounter, null);
    }

    protected ZeroInflationTermStructure(final Date referenceDate, final Date baseDate, final Frequency frequency,
            final DayCounter dayCounter, final Seasonality seasonality) {
        super(referenceDate, baseDate, frequency, dayCounter, seasonality, Constants.NULL_REAL);
    }

    protected ZeroInflationTermStructure(final int settlementDays, final Calendar calendar, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter) {
        this(settlementDays, calendar, baseDate, frequency, dayCounter, null);
    }

    protected ZeroInflationTermStructure(final int settlementDays, final Calendar calendar, final Date baseDate,
            final Frequency frequency, final DayCounter dayCounter, final Seasonality seasonality) {
        super(settlementDays, calendar, baseDate, frequency, dayCounter, seasonality, Constants.NULL_REAL);
    }

    public /*@Rate*/ double zeroRate(final Date date) {
        return this.zeroRate(date, false);
    }

    /** The rate of the inflation period that contains the date, with the seasonality if there is one. */
    public /*@Rate*/ double zeroRate(final Date date, final boolean extrapolate) {
        return this.zeroRate(date, new Period(0, TimeUnit.Days), false, extrapolate);
    }

    /** @deprecated use the method without a lag */
    @Deprecated
    public /*@Rate*/ double zeroRate(final Date date, final Period instObsLag) {
        return this.zeroRate(date, instObsLag, false, false);
    }

    /** @deprecated use the method without a lag */
    @Deprecated
    public /*@Rate*/ double zeroRate(final Date date, final Period instObsLag, final boolean forceLinearInterpolation) {
        return this.zeroRate(date, instObsLag, forceLinearInterpolation, false);
    }

    /**
     * The rate of the inflation period that contains the date less the lag, or one interpolated between that period and
     * the next. A lag of -1 day is taken as none.
     *
     * @deprecated use the method without a lag
     */
    @Deprecated
    public /*@Rate*/ double zeroRate(final Date date, final Period instObsLag, final boolean forceLinearInterpolation,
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
            final double z1 = this.zeroRateImpl(timeFromReference(start));
            final double z2 = this.zeroRateImpl(timeFromReference(next));
            rate = z1 + (z2 - z1) * ((double) date.sub(start) / next.sub(start));
        } else {
            this.checkRange(start, extrapolate);
            rate = this.zeroRateImpl(timeFromReference(start));
        }
        return hasSeasonality() ? seasonality().correctZeroRate(lagged, rate, this) : rate;
    }

    public /*@Rate*/ double zeroRate(final @Time double time) {
        return this.zeroRate(time, false);
    }

    public /*@Rate*/ double zeroRate(final @Time double time, final boolean extrapolate) {
        this.checkRange(time, extrapolate);
        return this.zeroRateImpl(time);
    }

    protected abstract /*@Rate*/ double zeroRateImpl(@Time double time);
}
