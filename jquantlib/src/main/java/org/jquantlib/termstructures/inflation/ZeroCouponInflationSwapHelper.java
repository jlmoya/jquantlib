/*
 Copyright (C) 2026 JQuantLib migration contributors.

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
 */
/*
 Copyright (C) 2007, 2009 Chris Kenyon
 Copyright (C) 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.instruments.ZeroCouponInflationSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RelativeDateBootstrapHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.Pair;

/**
 * Zero-coupon inflation-swap bootstrap helper. Its implied quote is the fair rate of a real
 * {@link ZeroCouponInflationSwap}.
 * <p>
 * Without a start date the swap starts on the evaluation date and follows it.
 *
 * @see PiecewiseZeroInflationCurve
 */
public class ZeroCouponInflationSwapHelper extends RelativeDateBootstrapHelper< ZeroInflationTermStructure > {

    protected final Period swapObsLag;
    /** Empty if the swap starts on the evaluation date. */
    protected final Date startDate;
    protected final Date maturity;
    protected final Calendar calendar;
    protected final BusinessDayConvention paymentConvention;
    protected final DayCounter dayCounter;
    /** Copy of the given index that forecasts on the curve being bootstrapped. */
    protected final ZeroInflationIndex zii;
    protected final CPI.InterpolationType observationInterpolation;
    protected final Pillar.Choice pillarChoice;
    protected ZeroCouponInflationSwap zciis;
    protected final Handle< YieldTermStructure > nominalTermStructure;
    protected final RelinkableHandle< ZeroInflationTermStructure > termStructureHandle = new RelinkableHandle<>();

    //
    // public constructors
    //

    public ZeroCouponInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date maturity,
            final Calendar calendar, final BusinessDayConvention paymentConvention, final DayCounter dayCounter,
            final ZeroInflationIndex zii, final CPI.InterpolationType observationInterpolation) {
        this(quote, swapObsLag, maturity, calendar, paymentConvention, dayCounter, zii, observationInterpolation,
                Pillar.Choice.LastRelevantDate, new Date());
    }

    public ZeroCouponInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date maturity,
            final Calendar calendar, final BusinessDayConvention paymentConvention, final DayCounter dayCounter,
            final ZeroInflationIndex zii, final CPI.InterpolationType observationInterpolation,
            final Pillar.Choice pillar, final Date customPillarDate) {
        this(quote, swapObsLag, new Date(), maturity, calendar, paymentConvention, dayCounter, zii,
                observationInterpolation, pillar, customPillarDate);
    }

    public ZeroCouponInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date startDate,
            final Date endDate, final Calendar calendar, final BusinessDayConvention paymentConvention,
            final DayCounter dayCounter, final ZeroInflationIndex zii,
            final CPI.InterpolationType observationInterpolation) {
        this(quote, swapObsLag, startDate, endDate, calendar, paymentConvention, dayCounter, zii,
                observationInterpolation, Pillar.Choice.LastRelevantDate, new Date());
    }

    /**
     * @param quote                    fixed rate of the swap
     * @param swapObsLag               observation lag of the swap
     * @param startDate                start of the swap, or an empty date to follow the evaluation date
     * @param endDate                  maturity of the swap
     * @param calendar                 calendar of the payments
     * @param paymentConvention        adjustment of the payment dates
     * @param dayCounter               day counter of the fixed rate
     * @param zii                      index whose growth is paid
     * @param observationInterpolation interpolation of the index
     * @param pillar                   date of the curve node; only matters if the index is interpolated
     * @param customPillarDate         the date for {@link Pillar.Choice#CustomDate}
     */
    public ZeroCouponInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date startDate,
            final Date endDate, final Calendar calendar, final BusinessDayConvention paymentConvention,
            final DayCounter dayCounter, final ZeroInflationIndex zii,
            final CPI.InterpolationType observationInterpolation, final Pillar.Choice pillar,
            final Date customPillarDate) {
        // any nominal curve gives the same fair rate: both legs pay on the same day, so the discount cancels out
        this(quote, swapObsLag, startDate, endDate, calendar, paymentConvention, dayCounter, zii,
                observationInterpolation,
                new Handle< YieldTermStructure >(new FlatForward(0, new NullCalendar(), 0.0, dayCounter)), pillar,
                customPillarDate);
    }

    /**
     * @deprecated Use the overload that does not take a nominal curve.
     */
    @Deprecated
    public ZeroCouponInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date maturity,
            final Calendar calendar, final BusinessDayConvention paymentConvention, final DayCounter dayCounter,
            final ZeroInflationIndex zii, final CPI.InterpolationType observationInterpolation,
            final Handle< YieldTermStructure > nominalTermStructure) {
        this(quote, swapObsLag, new Date(), maturity, calendar, paymentConvention, dayCounter, zii,
                observationInterpolation, nominalTermStructure, Pillar.Choice.LastRelevantDate, new Date());
    }

    //
    // private constructor
    //

    private ZeroCouponInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date startDate,
            final Date endDate, final Calendar calendar, final BusinessDayConvention paymentConvention,
            final DayCounter dayCounter, final ZeroInflationIndex zii,
            final CPI.InterpolationType observationInterpolation,
            final Handle< YieldTermStructure > nominalTermStructure, final Pillar.Choice pillar,
            final Date customPillarDate) {
        super(quote, startDate.isNull());
        this.swapObsLag = swapObsLag;
        this.startDate = startDate.clone();
        this.maturity = endDate.clone();
        this.calendar = calendar;
        this.paymentConvention = paymentConvention;
        this.dayCounter = dayCounter;
        this.observationInterpolation = observationInterpolation;
        this.pillarChoice = pillar;
        this.nominalTermStructure = nominalTermStructure;
        this.zii = zii.clone(termStructureHandle);
        // changes of fixings matter, but those of the curve would interfere with its bootstrap
        termStructureHandle.deleteObserver(this.zii);

        final Pair< Date, Date > fixingPeriod = InflationTermStructure.inflationPeriod(maturity.sub(swapObsLag),
                this.zii.frequency());
        this.earliestDate = fixingPeriod.first();
        if ( observationInterpolation == CPI.InterpolationType.Linear ) {
            this.latestDate = fixingPeriod.second().add(1);
            switch ( pillarChoice ) {
            case MaturityDate:
                this.pillarDate = latestDate;
                break;
            case LastRelevantDate: {
                // the start date decides, so that all helpers that share it take the same side
                final Date weightDate = this.startDate.isNull() ? maturity : this.startDate;
                final Pair< Date, Date > weightPeriod = InflationTermStructure.inflationPeriod(weightDate,
                        this.zii.frequency());
                final double dp = weightPeriod.second().add(1).sub(weightPeriod.first());
                final double dt = weightDate.sub(weightPeriod.first());
                if ( dt / dp <= 0.5 ) {
                    this.pillarDate = fixingPeriod.first();
                }
                break;
            }
            case CustomDate:
                this.pillarDate = customPillarDate.clone();
                QL.require(pillarDate.ge(earliestDate), "pillar date (" + pillarDate
                        + ") must be later than or equal to the instrument's earliest date (" + earliestDate + ")");
                QL.require(pillarDate.le(latestDate), "pillar date (" + pillarDate
                        + ") must be before or equal to the instrument's latest relevant date (" + latestDate + ")");
                break;
            default:
                throw new LibraryException("unknown Pillar::Choice(" + pillarChoice + ")");
            }
            final Period pShift = new Period(this.zii.frequency());
            QL.require(swapObsLag.sub(pShift).ge(this.zii.availabilityLag()),
                    "inconsistency between swap observation lag " + swapObsLag + ", index period " + pShift
                            + " and index availability " + this.zii.availabilityLag()
                            + ": need (obsLag-index period) >= availLag");
        } else {
            // only the left node matters
            this.latestDate = fixingPeriod.first();
        }

        this.zii.addObserver(this);
        this.nominalTermStructure.addObserver(this);
        initializeDates();
    }

    //
    // implements BootstrapHelper
    //

    @Override
    public double impliedQuote() {
        // the bootstrap changes the curve without telling anybody
        zciis.update();
        return zciis.fairRate();
    }

    @Override
    protected void initializeDates() {
        zciis = new ZeroCouponInflationSwap(ZeroCouponInflationSwap.Type.Payer, 1.0,
                updateDates ? evaluationDate : startDate, maturity, calendar, paymentConvention, dayCounter, 0.0,
                zii, swapObsLag, observationInterpolation);
        zciis.setPricingEngine(new DiscountingSwapEngine(nominalTermStructure));
    }

    @Override
    public void setTermStructure(final ZeroInflationTermStructure z) {
        // the handle does not observe the curve: the swap is recalculated when needed
        termStructureHandle.linkTo(z, false);
        super.setTermStructure(z);
    }

    //
    // inspectors
    //

    public ZeroCouponInflationSwap swap() {
        return zciis;
    }
}
