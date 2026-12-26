/*
 Copyright (C) 2009 Daniel Kong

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
package org.jquantlib.instruments.bonds;

import org.jquantlib.QL;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.Schedule;
import org.jquantlib.util.DataFormatters;

import java.util.ArrayList;
import java.util.List;

/**
 * Base class for convertible bonds.
 *
 * @author Zahid Hussain
 * @author Richard Gomes
 */
public class ConvertibleBond extends Bond {

    private final Exercise exercise_;
    private final double conversionRatio_;
    private final CallabilitySchedule callability_;
    private final double redemption_;

    protected ConvertibleBond(final Exercise exercise, final double conversionRatio,
            final CallabilitySchedule callability, final Date issueDate, final int settlementDays,
            final Schedule schedule, final double redemption) {
        super(settlementDays, schedule.calendar(), issueDate);
        this.exercise_ = exercise;
        this.conversionRatio_ = conversionRatio;
        this.callability_ = (CallabilitySchedule) callability.clone();
        this.redemption_ = redemption;
        this.maturityDate_ = schedule.endDate().clone();

        if ( !callability.isEmpty() && callability.last().date().gt(maturityDate_) ) {
            throw new LibraryException("last callability date (" + callability.last().date() + ") later than maturity ("
                    + maturityDate_ + ")");
        }
    }

    public double conversionRatio() {
        return conversionRatio_;
    }

    public CallabilitySchedule callability() {
        return callability_;
    }

    @Override
    protected void setupArguments(final PricingEngine.Arguments arguments) {
        QL.require(arguments instanceof ConvertibleBond.ArgumentsImpl, "wrong argument type");
        final ConvertibleBond.ArgumentsImpl args = (ConvertibleBond.ArgumentsImpl) arguments;

        args.exercise = exercise_;
        args.conversionRatio = conversionRatio_;

        final Date settlement = settlementDate();
        args.callabilityDates.clear();
        args.callabilityTypes.clear();
        args.callabilityPrices.clear();
        args.callabilityTriggers.clear();
        for ( final Callability callability : callability_ ) {
            if ( callability.hasOccurred(settlement, false) ) {
                continue;
            }
            args.callabilityTypes.add(callability.type());
            args.callabilityDates.add(callability.date());
            double price = callability.price().amount();
            if ( callability.price().type() == Callability.Price.Type.Clean ) {
                price += accruedAmount(callability.date());
            }
            args.callabilityPrices.add(price);
            args.callabilityTriggers.add(
                    callability instanceof final SoftCallability soft ? soft.trigger() : Constants.NULL_REAL);
        }

        args.cashflows = cashflows();
        args.issueDate = Dates.copy(issueDate_);
        args.settlementDate = settlement;
        args.settlementDays = settlementDays_;
        args.redemption = redemption_;
    }

    public static class ArgumentsImpl implements Instrument.Arguments {

        public Exercise exercise;
        public double conversionRatio = Constants.NULL_REAL;
        public final List< Date > callabilityDates = new ArrayList<>();
        public final List< Callability.Type > callabilityTypes = new ArrayList<>();
        /** Dirty prices. */
        public final List< Double > callabilityPrices = new ArrayList<>();
        public final List< Double > callabilityTriggers = new ArrayList<>();
        public Leg cashflows = new Leg();
        public Date issueDate = new Date();
        public Date settlementDate = new Date();
        public int settlementDays = Constants.NULL_NATURAL;
        public double redemption = Constants.NULL_REAL;

        @Override
        public void validate() {
            QL.require(exercise != null, "no exercise given");
            QL.require(conversionRatio != Constants.NULL_REAL, "null conversion ratio");
            if ( !(conversionRatio > 0.0) ) {
                throw new LibraryException("positive conversion ratio required: "
                        + DataFormatters.number(conversionRatio) + " not allowed");
            }
            QL.require(redemption != Constants.NULL_REAL, "null redemption");
            if ( !(redemption >= 0.0) ) {
                throw new LibraryException(
                        "positive redemption required: " + DataFormatters.number(redemption) + " not allowed");
            }
            QL.require(!settlementDate.isNull(), "null settlement date");
            QL.require(settlementDays != Constants.NULL_NATURAL, "null settlement days");
            QL.require(callabilityDates.size() == callabilityTypes.size(),
                    "different number of callability dates and types");
            QL.require(callabilityDates.size() == callabilityPrices.size(),
                    "different number of callability dates and prices");
            QL.require(callabilityDates.size() == callabilityTriggers.size(),
                    "different number of callability dates and triggers");
            QL.require(!cashflows.isEmpty(), "no cashflows given");
        }
    }

    /** Base class of the engines for convertible bonds. */
    public abstract static class Engine extends GenericEngine< ConvertibleBond.ArgumentsImpl, Bond.ResultsImpl > {

        protected Engine() {
            super(new ConvertibleBond.ArgumentsImpl(), new Bond.ResultsImpl());
        }
    }
}
