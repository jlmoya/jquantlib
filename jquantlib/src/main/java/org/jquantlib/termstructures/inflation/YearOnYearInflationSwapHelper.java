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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
/*
 Copyright (C) 2007, 2009 Chris Kenyon
 Copyright (C) 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.instruments.YearOnYearInflationSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RelativeDateBootstrapHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Pair;

/**
 * Year-on-year inflation-swap bootstrap helper. Its implied quote is the fair rate of a real
 * {@link YearOnYearInflationSwap}, discounted on the given nominal curve.
 * <p>
 * Without a start date the swap starts on the evaluation date and follows it.
 *
 * @see PiecewiseYoYInflationCurve
 */
public class YearOnYearInflationSwapHelper extends RelativeDateBootstrapHelper< YoYInflationTermStructure > {

    protected final Period swapObsLag;
    /** Empty if the swap starts on the evaluation date. */
    protected final Date startDate;
    protected final Date maturity;
    protected final Calendar calendar;
    protected final BusinessDayConvention paymentConvention;
    protected final DayCounter dayCounter;
    /** Copy of the given index that forecasts on the curve being bootstrapped. */
    protected final YoYInflationIndex yii;
    protected final CPI.InterpolationType interpolation;
    protected final Pillar.Choice pillarChoice;
    protected YearOnYearInflationSwap yyiis;
    protected final Handle< YieldTermStructure > nominalTermStructure;
    protected final RelinkableHandle< YoYInflationTermStructure > termStructureHandle = new RelinkableHandle<>();

    //
    // public constructors
    //

    public YearOnYearInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date maturity,
            final Calendar calendar, final BusinessDayConvention paymentConvention, final DayCounter dayCounter,
            final YoYInflationIndex yii, final CPI.InterpolationType interpolation,
            final Handle< YieldTermStructure > nominalTermStructure) {
        this(quote, swapObsLag, maturity, calendar, paymentConvention, dayCounter, yii, interpolation,
                nominalTermStructure, Pillar.Choice.LastRelevantDate, new Date());
    }

    public YearOnYearInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date maturity,
            final Calendar calendar, final BusinessDayConvention paymentConvention, final DayCounter dayCounter,
            final YoYInflationIndex yii, final CPI.InterpolationType interpolation,
            final Handle< YieldTermStructure > nominalTermStructure, final Pillar.Choice pillar,
            final Date customPillarDate) {
        this(quote, swapObsLag, new Date(), maturity, calendar, paymentConvention, dayCounter, yii, interpolation,
                nominalTermStructure, pillar, customPillarDate);
    }

    public YearOnYearInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date startDate,
            final Date endDate, final Calendar calendar, final BusinessDayConvention paymentConvention,
            final DayCounter dayCounter, final YoYInflationIndex yii, final CPI.InterpolationType interpolation,
            final Handle< YieldTermStructure > nominalTermStructure) {
        this(quote, swapObsLag, startDate, endDate, calendar, paymentConvention, dayCounter, yii, interpolation,
                nominalTermStructure, Pillar.Choice.LastRelevantDate, new Date());
    }

    /**
     * @param quote                fixed rate of the swap
     * @param swapObsLag           observation lag of the swap
     * @param startDate            start of the swap, or an empty date to follow the evaluation date
     * @param endDate              maturity of the swap
     * @param calendar             calendar of the schedule and of the payments
     * @param paymentConvention    adjustment of the payment dates
     * @param dayCounter           day counter of both legs
     * @param yii                  index whose rates are paid
     * @param interpolation        interpolation of the index
     * @param nominalTermStructure curve that discounts the swap
     * @param pillar               date of the curve node; only matters if the index is interpolated
     * @param customPillarDate     the date for {@link Pillar.Choice#CustomDate}
     */
    public YearOnYearInflationSwapHelper(final Handle< Quote > quote, final Period swapObsLag, final Date startDate,
            final Date endDate, final Calendar calendar, final BusinessDayConvention paymentConvention,
            final DayCounter dayCounter, final YoYInflationIndex yii, final CPI.InterpolationType interpolation,
            final Handle< YieldTermStructure > nominalTermStructure, final Pillar.Choice pillar,
            final Date customPillarDate) {
        super(quote, startDate.isNull());
        try ( final var construction = new HelperConstruction() ) {
            // The cloned index also observes the date. Let it deliver the roll first, as in
            // the v1.44.1 YYEUHICP case. Only the first update rebuilds the schedule
            // (bootstraphelper.hpp:145-150), so this preserves the nested failure path.
            if ( updateDates ) {
                new Settings().evaluationDate().deleteObserver(this);
            }
            this.swapObsLag = swapObsLag;
            this.startDate = startDate.clone();
            this.maturity = endDate.clone();
            this.calendar = calendar;
            this.paymentConvention = paymentConvention;
            this.dayCounter = dayCounter;
            this.interpolation = interpolation;
            this.pillarChoice = pillar;
            this.nominalTermStructure = nominalTermStructure;
            this.yii = yii.clone(termStructureHandle);
            construction.trackIndex(this.yii, yii, termStructureHandle);
            // changes of fixings matter, but those of the curve would interfere with its bootstrap
            termStructureHandle.deleteObserver(this.yii);

            final Pair< Date, Date > fixingPeriod = InflationTermStructure.inflationPeriod(maturity.sub(swapObsLag),
                    this.yii.frequency());
            this.earliestDate = fixingPeriod.first();
            final boolean interpolated = interpolation == CPI.InterpolationType.Linear
                    || interpolation == CPI.InterpolationType.AsIndex && this.yii.interpolated();
            if ( interpolated ) {
                this.latestDate = fixingPeriod.second().add(1);
                switch ( pillarChoice ) {
                case MaturityDate:
                    this.pillarDate = latestDate;
                    break;
                case LastRelevantDate: {
                    // the start date decides, so that all helpers that share it take the same side
                    final Date weightDate = this.startDate.isNull() ? maturity : this.startDate;
                    final Pair< Date, Date > weightPeriod = InflationTermStructure.inflationPeriod(weightDate,
                            this.yii.frequency());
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
                final Period pShift = new Period(this.yii.frequency());
                QL.require(swapObsLag.sub(pShift).ge(this.yii.availabilityLag()),
                        "inconsistency between swap observation lag " + swapObsLag + ", index period " + pShift
                                + " and index availability " + this.yii.availabilityLag()
                                + ": need (obsLag-index period) >= availLag");
            } else {
                // only the left node matters
                this.latestDate = fixingPeriod.first();
            }

            this.yii.addObserver(this);
            this.nominalTermStructure.addObserver(this);
            initializeDates();
            if ( updateDates ) {
                new Settings().evaluationDate().addObserver(this);
            }
            construction.complete();
        }
    }

    //
    // implements BootstrapHelper
    //

    @Override
    public double impliedQuote() {
        yyiis.deepUpdate();
        return yyiis.fairRate();
    }

    @Override
    protected void initializeDates() {
        final Schedule schedule = new MakeSchedule().from(updateDates ? evaluationDate : startDate).to(maturity)
                .withTenor(new Period(1, TimeUnit.Years)).withConvention(BusinessDayConvention.Unadjusted)
                .withCalendar(calendar).backwards().schedule();
        yyiis = new YearOnYearInflationSwap(YearOnYearInflationSwap.Type.Payer, 1.0, schedule, 0.0, dayCounter,
                schedule, yii, swapObsLag, interpolation, 0.0, dayCounter, calendar, paymentConvention);
        yyiis.setPricingEngine(new DiscountingSwapEngine(nominalTermStructure));
    }

    @Override
    public void setTermStructure(final YoYInflationTermStructure y) {
        // the handle does not observe the curve: the swap is recalculated when needed
        termStructureHandle.linkTo(y, false);
        super.setTermStructure(y);
    }

    //
    // inspectors
    //

    public YearOnYearInflationSwap swap() {
        return yyiis;
    }
}
