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

package org.jquantlib.indexes;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Currency;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Pair;

// CPI is in the same package (org.jquantlib.indexes); no explicit import needed.

/**
 * Base class for year-on-year inflation indices.
 *
 * <p>These may be genuine indices published on, say, Bloomberg, or
 * "fake" indices that are defined as the ratio of an index at different time points.
 *
 * <p>Mirrors C++ v1.42.1 {@code QuantLib::YoYInflationIndex}
 * ({@code ql/indexes/inflationindex.{hpp,cpp}}). C++ exposes the class as concrete; the Java port follows suit (Phase
 * 2q L0 A.1) so that {@link #clone(Handle)} can return a new YoYInflationIndex with the supplied curve handle without
 * requiring a concrete subclass.
 *
 * @author Tim Blackler
 *
 */
public class YoYInflationIndex extends InflationIndex {

    private final Handle< YoYInflationTermStructure > yoyInflation;
    private final boolean ratio;

    /** Whose past fixings are divided; {@code null} for a quoted index. */
    private final ZeroInflationIndex underlyingIndex;

    /**
     * @deprecated Indexes no longer interpolate, coupons do.
     */
    @Deprecated
    protected boolean interpolated = false;

    /**
     * An index whose past fixings, which are year-on-year rates, are stored by {@link #addFixing} or
     * {@link #addFixings}.
     */
    public YoYInflationIndex(final String familyName, final Region region, final boolean revised,
            final Frequency frequency, final Period availabilityLag, final Currency currency) {
        this(familyName, region, revised, frequency, availabilityLag, currency,
                new Handle< YoYInflationTermStructure >());
    }

    /**
     * An index whose past fixings, which are year-on-year rates, are stored by {@link #addFixing} or
     * {@link #addFixings}.
     */
    public YoYInflationIndex(final String familyName, final Region region, final boolean revised,
            final Frequency frequency, final Period availabilityLag, final Currency currency,
            final Handle< YoYInflationTermStructure > yoyInflation) {
        super(familyName, region, revised, frequency, availabilityLag, currency);
        this.ratio = false;
        this.underlyingIndex = null;
        this.yoyInflation = yoyInflation;
        this.yoyInflation.addObserver(this);
    }

    /**
     * @deprecated Indexes no longer interpolate, coupons do; an index is a ratio if it has an underlying index.
     *         {@code interpolated} and {@code ratio} have no effect.
     */
    @Deprecated
    public YoYInflationIndex(final String familyName, final Region region, final boolean revised,
            final boolean interpolated, final boolean ratio, final Frequency frequency, final Period availabilityLag,
            final Currency currency, final Handle< YoYInflationTermStructure > yoyInflation) {
        this(familyName, region, revised, frequency, availabilityLag, currency, yoyInflation);
    }

    /**
     * An index which stores no past fixings of its own: they are the ratio of the past fixings of the underlying
     * index.
     */
    public YoYInflationIndex(final ZeroInflationIndex underlying) {
        this(underlying, new Handle< YoYInflationTermStructure >());
    }

    /**
     * An index which stores no past fixings of its own: they are the ratio of the past fixings of the underlying
     * index.
     */
    public YoYInflationIndex(final ZeroInflationIndex underlying, final Handle< YoYInflationTermStructure > ts) {
        super("YYR_" + underlying.familyName(), underlying.region(), underlying.revised(), underlying.frequency(),
                underlying.availabilityLag(), underlying.currency());
        this.ratio = true;
        this.underlyingIndex = underlying;
        this.yoyInflation = ts;
        this.underlyingIndex.addObserver(this);
        this.yoyInflation.addObserver(this);
    }

    /**
     * @deprecated Indexes no longer interpolate, coupons do.
     */
    @Deprecated
    public boolean interpolated() {
        return interpolated;
    }

    /** The same index on another curve. */
    public YoYInflationIndex clone(final Handle< YoYInflationTermStructure > h) {
        if ( ratio ) {
            return new YoYInflationIndex(underlyingIndex, h);
        }
        return new YoYInflationIndex(familyName, region, revised, frequency, availabilityLag, currency, h);
    }

    /**
     * Whether a forecast term-structure is needed to produce the fixing for {@code fixingDate}.
     *
     * <p>Mirrors C++ v1.42.1 {@code YoYInflationIndex::needsForecast(const Date&)}
     * ({@code ql/indexes/inflationindex.cpp:298-329}).
     *
     * <p>For ratio-style indices ({@code ratio=true}), the check is delegated
     * to the underlying {@link ZeroInflationIndex}: the latest needed date is {@code inflationPeriod(fixingDate).first}
     * for non-interpolated indices or when {@code fixingDate == periodStart}, else
     * {@code inflationPeriod(fixingDate).second + 1}.
     *
     * <p>For quoted YoY indices ({@code ratio=false}), the availability lag of
     * this index determines the latest possible historical period.
     *
     * @param fixingDate the date for which the fixing is needed
     * @return {@code true} if a forecast term-structure is required
     */
    public boolean needsForecast(final Date fixingDate) {
        final Pair< Date, Date > fixingPeriod = InflationTermStructure.inflationPeriod(fixingDate, frequency);
        final Date latestNeededDate;
        if ( !interpolated || fixingDate.eq(fixingPeriod.first()) ) {
            latestNeededDate = fixingPeriod.first();
        } else {
            latestNeededDate = fixingPeriod.second().inc();
        }
        if ( ratio ) {
            return underlyingIndex.needsForecast(latestNeededDate);
        } else {
            final Date today = new Settings().evaluationDate();
            final Date todayMinusLag = today.sub(availabilityLag);
            final Pair< Date, Date > latestPossible = InflationTermStructure.inflationPeriod(todayMinusLag, frequency);
            if ( latestNeededDate.lt(latestPossible.first()) ) {
                return false;
            } else if ( latestNeededDate.gt(latestPossible.second()) ) {
                return true;
            } else {
                final Double f = timeSeries().get(latestNeededDate);
                return f == null || f == Constants.NULL_REAL;
            }
        }
    }

    /**
     * Return the underlying {@link ZeroInflationIndex} for ratio-style indices, or {@code null} for quoted YoY
     * indices.
     *
     * <p>Mirrors C++ v1.42.1 {@code YoYInflationIndex::underlyingIndex()}
     * ({@code ql/indexes/inflationindex.hpp:329-330}).
     */
    public ZeroInflationIndex underlyingIndex() {
        return underlyingIndex;
    }

    @Override
    public double fixing(Date fixingDate) {
        return this.fixing(fixingDate, false);
    }

    /**
     * Year-on-year fixing for {@code fixingDate}.
     *
     * <p>Mirrors C++ v1.42.1 {@code YoYInflationIndex::fixing} exactly
     * ({@code inflationindex.cpp:290-297}): dispatches on {@link #needsForecast} to choose between the past-fixing
     * branch ({@link #pastFixing}) and the forecast branch ({@link #forecastFixing}).
     *
     * <p>Phase 2z alignment: previously the ratio_ branch reimplemented its own
     * threshold inline using this index's {@code availabilityLag}, which caused NPEs when the requested date crossed
     * the lag boundary and the code tried to read this index's (empty) IndexManager history.  C++ instead delegates to
     * {@code underlyingIndex_->needsForecast(latestNeededDate)} which reads the underlying ZII's history, so we now do
     * the same by simply calling {@link #needsForecast}.
     */
    @Override
    public double fixing(Date fixingDate, boolean forecastTodaysFixing) {
        if ( needsForecast(fixingDate) ) {
            return forecastFixing(fixingDate);
        } else {
            return pastFixing(fixingDate);
        }
    }

    /**
     * The past fixing, or the ratio of the past fixings of the underlying index. It is refused if it is missing.
     */
    @Override
    public /* @Rate */ double pastFixing(final Date fixingDate) {
        if ( ratio ) {
            final CPI.InterpolationType type =
                    interpolated ? CPI.InterpolationType.Linear : CPI.InterpolationType.Flat;
            final Period none = new Period(0, TimeUnit.Months);
            final double current = CPI.laggedFixing(underlyingIndex, fixingDate, none, type);
            final double previous = CPI.laggedFixing(underlyingIndex, fixingDate.sub(new Period(1, TimeUnit.Years)),
                    none, type);
            return current / previous - 1.0;
        } else {
            final Pair< Date, Date > period = InflationTermStructure.inflationPeriod(fixingDate, frequency);
            final Date periodStart = period.first();
            final double YY0 = storedFixing(periodStart);
            if ( !interpolated || fixingDate.eq(periodStart) ) {
                return YY0;
            }
            final Date nextStart = period.second().add(1);
            final double YY1 = storedFixing(nextStart);
            return YY0 + (YY1 - YY0) * fixingDate.sub(periodStart) / nextStart.sub(periodStart);
        }
    }

    private double storedFixing(final Date date) {
        final Double fixing = timeSeries().get(date);
        QL.require(fixing != null && fixing != Constants.NULL_REAL, "Missing " + name() + " fixing for " + date);
        return fixing;
    }

    /** First day of the period of the last fixing stored, by the underlying index for a ratio. */
    public Date lastFixingDate() {
        if ( ratio ) {
            return underlyingIndex.lastFixingDate();
        }
        final org.jquantlib.time.TimeSeries< Double > fixings = timeSeries();
        QL.require(!fixings.isEmpty(), "no fixings stored for " + name());
        // attribute fixing to first day of the underlying inflation period
        return InflationTermStructure.inflationPeriod(fixings.lastKey(), frequency).first();
    }

    public Handle< YoYInflationTermStructure > yoyInflationTermStructure() {
        return yoyInflation;
    }

    public boolean ratio() {
        return ratio;
    }

    private /* @Rate */ double forecastFixing(final Date fixingDate) {
        QL.require(!yoyInflation.empty(), "empty Handle cannot be dereferenced");
        // without interpolation the rate of the start of the period holds for all of it
        return yoyInflation.currentLink().yoyRate(interpolated
                ? fixingDate
                : InflationTermStructure.inflationPeriod(fixingDate, frequency).first());
    }

}
