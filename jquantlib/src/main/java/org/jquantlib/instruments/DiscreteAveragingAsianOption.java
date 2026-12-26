/*
 Copyright (C) 2007 Richard Gomes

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
 Copyright (C) 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2004, 2007 StatPro Italia srl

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

/*! \file asianoption.hpp
 \brief Asian option on a single asset
 */

package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.Date;
import org.jquantlib.util.DataFormatters;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Discrete-averaging Asian option
 *
 * @author <Richard Gomes>
 * @category instruments
 */
public class DiscreteAveragingAsianOption extends OneAssetOption {

    private static final String UNRECOGNISED_AVERAGE_TYPE =
            "Unrecognised average type, must be Average::Arithmetic or Average::Geometric";

    protected final AverageType averageType;
    protected final /* @Real */ double runningAccumulator;
    protected final /* @Size */ int pastFixings;
    protected final List< Date > fixingDates;

    /** All past fixings in the order of the fixing dates, or {@code null} if the running value was given instead. */
    private final double[] allPastFixings;

    /**
     * Takes the running sum or product of the past fixings, depending on the average type. The fixing dates can be only
     * the future ones.
     */
    public DiscreteAveragingAsianOption(final AverageType averageType, final /* @Real */ double runningAccumulator,
            final /* @Size */ int pastFixings, final List< Date > fixingDates, final StrikedTypePayoff payoff,
            final Exercise exercise) {
        super(payoff, exercise);
        this.averageType = averageType;
        // an option without past fixings starts from an empty sum or product, whatever it was given
        this.runningAccumulator = pastFixings == 0 ? emptyAccumulator(averageType) : runningAccumulator;
        this.pastFixings = pastFixings;
        this.fixingDates = new ArrayList<>(fixingDates);
        this.fixingDates.replaceAll(Date::clone);
        Collections.sort(this.fixingDates);
        this.allPastFixings = null;
    }

    /**
     * Takes all fixing dates, sorted, and the values fixed so far. At each calculation the dates before the evaluation
     * date are the past ones; the option uses as many values as there are such dates.
     */
    public DiscreteAveragingAsianOption(final AverageType averageType, final List< Date > fixingDates,
            final StrikedTypePayoff payoff, final Exercise exercise, final double... allPastFixings) {
        super(payoff, exercise);
        this.averageType = averageType;
        this.runningAccumulator = 0.0;
        this.pastFixings = 0;
        this.fixingDates = new ArrayList<>(fixingDates);
        this.fixingDates.replaceAll(Date::clone);
        this.allPastFixings = allPastFixings.clone();
    }

    private static double emptyAccumulator(final AverageType averageType) {
        QL.require(averageType != null, UNRECOGNISED_AVERAGE_TYPE);
        return averageType == AverageType.Geometric ? 1.0 : 0.0;
    }

    @Override
    public void setupArguments(final PricingEngine.Arguments arguments) /* @ReadOnly */ {
        super.setupArguments(arguments);
        QL.require(DiscreteAveragingAsianOption.Arguments.class.isAssignableFrom(arguments.getClass()),
                "wrong argument type");
        final DiscreteAveragingAsianOption.ArgumentsImpl a = (DiscreteAveragingAsianOption.ArgumentsImpl) arguments;
        a.averageType = averageType;
        if ( allPastFixings == null ) {
            a.runningAccumulator = runningAccumulator;
            a.pastFixings = pastFixings;
            a.fixingDates = fixingDates;
            return;
        }

        final Date today = new Settings().evaluationDate();
        final List< Date > futureFixingDates = new ArrayList<>();
        int past = 0;
        for ( final Date fixingDate : fixingDates ) {
            if ( fixingDate.lt(today) ) {
                past++;
            } else {
                futureFixingDates.add(fixingDate);
            }
        }
        QL.require(past <= allPastFixings.length,
                "Not enough past fixings have been provided for the required historical fixing dates");
        double accumulator = emptyAccumulator(averageType);
        for ( int i = 0; i < past; i++ ) {
            accumulator = averageType == AverageType.Geometric
                    ? accumulator * allPastFixings[i] : accumulator + allPastFixings[i];
        }
        a.runningAccumulator = accumulator;
        a.pastFixings = past;
        a.fixingDates = futureFixingDates;
    }

    //
    // public inner classes
    //

    /**
     * Description of the terms and conditions of a discrete average out fixed strike option.
     *
     * @author <Richard Gomes>
     */
    static public class ArgumentsImpl extends OneAssetOption.ArgumentsImpl
            implements DiscreteAveragingAsianOption.Arguments {

        public AverageType averageType;
        public /*@Real*/ double runningAccumulator;
        public /*@Size*/ int pastFixings;
        public List< Date > fixingDates;

        //
        // public constructors
        //

        public ArgumentsImpl() {
            averageType = null;
            runningAccumulator = Constants.NULL_REAL;
            pastFixings = Constants.NULL_INTEGER;
            fixingDates = new ArrayList<>();
        }

        //
        // public methods
        //

        @Override
        public void validate() /*@ReadOnly*/ {
            super.validate();
            QL.require(averageType != null, "unspecified average type");
            QL.require(pastFixings != Constants.NULL_INTEGER, "null past-fixing number");
            QL.require(runningAccumulator != Constants.NULL_REAL, "null running product");

            switch ( averageType ) {
            case Arithmetic:
                if ( !(runningAccumulator >= 0.0) ) {
                    throw new LibraryException("non negative running sum required: "
                            + DataFormatters.number(runningAccumulator) + " not allowed");
                }
                break;
            case Geometric:
                if ( !(runningAccumulator > 0.0) ) {
                    throw new LibraryException("positive running product required: "
                            + DataFormatters.number(runningAccumulator) + " not allowed");
                }
                break;
            default:
                throw new LibraryException("invalid average type");
            }
        }

    }

    static public class ResultsImpl extends OneAssetOption.ResultsImpl
            implements DiscreteAveragingAsianOption.Results { /* marking interface */
    }

    /**
     * Asian option on a single asset
     * <p>
     * Description of the terms and conditions of a discrete average out fixed strike option.
     *
     * @author <Richard Gomes>
     */
    static public abstract class EngineImpl
            extends GenericEngine< DiscreteAveragingAsianOption.Arguments, DiscreteAveragingAsianOption.Results >
            implements DiscreteAveragingAsianOption.Results {

        /**
         * Extra arguments for single-asset discrete-average Asian option
         */
        protected EngineImpl() {
            super(new DiscreteAveragingAsianOption.ArgumentsImpl(), new DiscreteAveragingAsianOption.ResultsImpl());
        }

    }

}
