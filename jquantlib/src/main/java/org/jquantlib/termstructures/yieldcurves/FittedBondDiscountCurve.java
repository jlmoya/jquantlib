/*
 Copyright (C) 2026 JQuantLib migration contributors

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

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.DataFormatters;

/**
 * Discount curve fitted to a set of bonds, or evaluated from parameters that are already known. C++
 * {@code ql/termstructures/yield/fittedbonddiscountcurve.hpp}.
 * <p>
 * The {@link FittingMethod} gives the discount factors for a set of parameters. The fit minimizes the weighted
 * squared differences between the quoted and the implied prices of the bonds; by default the weights are the
 * normalized inverse durations. When a quote, a bond or the evaluation date changes, the curve is fitted again
 * from the last solution.
 */
public class FittedBondDiscountCurve extends AbstractYieldTermStructure {

    // -- target accuracy / iteration controls ---------------------------------

    private final double accuracy_;
    private final int maxEvaluations_;
    private final double simplexLambda_;
    private final int maxStationaryStateIterations_;
    // -- fitting method (clone, owned by the curve) ---------------------------
    private final FittingMethod fittingMethod_;
    private final BondHelper[] bondHelpers_;
    private Array guessSolution_;
    private Date maxDate_ = new Date();
    private boolean calculated_ = false;

    //
    // public constructors
    //

    /** Reference date based on current evaluation date. */
    public FittedBondDiscountCurve(final int settlementDays, final Calendar calendar, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod, final double accuracy,
            final int maxEvaluations, final Array guess, final double simplexLambda,
            final int maxStationaryStateIterations) {
        super(settlementDays, calendar, dayCounter);
        this.accuracy_ = accuracy;
        this.maxEvaluations_ = maxEvaluations;
        this.simplexLambda_ = simplexLambda;
        this.maxStationaryStateIterations_ = maxStationaryStateIterations;
        this.guessSolution_ = guess.clone();
        this.bondHelpers_ = bondHelpers.clone();
        this.fittingMethod_ = fittingMethod.clone();
        setup();
    }

    public FittedBondDiscountCurve(final int settlementDays, final Calendar calendar, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod, final double accuracy,
            final int maxEvaluations, final Array guess) {
        this(settlementDays, calendar, bondHelpers, dayCounter, fittingMethod, accuracy, maxEvaluations, guess, 1.0,
                100);
    }

    public FittedBondDiscountCurve(final int settlementDays, final Calendar calendar, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod, final double accuracy,
            final int maxEvaluations) {
        this(settlementDays, calendar, bondHelpers, dayCounter, fittingMethod, accuracy, maxEvaluations,
                new Array(0));
    }

    public FittedBondDiscountCurve(final int settlementDays, final Calendar calendar, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod) {
        this(settlementDays, calendar, bondHelpers, dayCounter, fittingMethod, 1.0e-10, 10000);
    }

    /** Curve reference date fixed for life of curve. */
    public FittedBondDiscountCurve(final Date referenceDate, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod, final double accuracy,
            final int maxEvaluations, final Array guess, final double simplexLambda,
            final int maxStationaryStateIterations) {
        super(referenceDate, new Calendar(), dayCounter);
        this.accuracy_ = accuracy;
        this.maxEvaluations_ = maxEvaluations;
        this.simplexLambda_ = simplexLambda;
        this.maxStationaryStateIterations_ = maxStationaryStateIterations;
        this.guessSolution_ = guess.clone();
        this.bondHelpers_ = bondHelpers.clone();
        this.fittingMethod_ = fittingMethod.clone();
        setup();
    }

    public FittedBondDiscountCurve(final Date referenceDate, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod, final double accuracy,
            final int maxEvaluations, final Array guess) {
        this(referenceDate, bondHelpers, dayCounter, fittingMethod, accuracy, maxEvaluations, guess, 1.0, 100);
    }

    public FittedBondDiscountCurve(final Date referenceDate, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod, final double accuracy,
            final int maxEvaluations) {
        this(referenceDate, bondHelpers, dayCounter, fittingMethod, accuracy, maxEvaluations, new Array(0));
    }

    public FittedBondDiscountCurve(final Date referenceDate, final BondHelper[] bondHelpers,
            final DayCounter dayCounter, final FittingMethod fittingMethod) {
        this(referenceDate, bondHelpers, dayCounter, fittingMethod, 1.0e-10, 10000);
    }

    /** Don't fit, use precalculated parameters. */
    public FittedBondDiscountCurve(final int settlementDays, final Calendar calendar, final FittingMethod fittingMethod,
            final Array parameters, final Date maxDate, final DayCounter dayCounter) {
        this(settlementDays, calendar, new BondHelper[0], dayCounter, fittingMethod, 1.0e-10, 0, parameters);
        this.maxDate_ = maxDate.clone();
    }

    /** Don't fit, use precalculated parameters. */
    public FittedBondDiscountCurve(final Date referenceDate, final FittingMethod fittingMethod, final Array parameters,
            final Date maxDate, final DayCounter dayCounter) {
        this(referenceDate, new BondHelper[0], dayCounter, fittingMethod, 1.0e-10, 0, parameters);
        this.maxDate_ = maxDate.clone();
    }

    private void setup() {
        fittingMethod_.curve_ = this;
        for ( final BondHelper helper : bondHelpers_ ) {
            helper.addObserver(this);
        }
    }

    //
    // public inspectors
    //

    @Override
    public Date maxDate() {
        calculate();
        return Dates.copy(maxDate_);
    }

    /** Class holding the results of the fit. */
    public FittingMethod fitResults() {
        calculate();
        return fittingMethod_;
    }

    /** Allow trying multiple guesses to avoid local minima. */
    public void resetGuess(final Array guess) {
        QL.require(guess.size() == 0 || guess.size() == fittingMethod_.size(), "guess is of wrong size");
        guessSolution_ = guess.clone();
        update();
    }

    @Override
    public void update() {
        calculated_ = false;
        super.update();
    }

    //
    // package-private accessors used by FittingMethod
    //

    int maxEvaluations() {
        return maxEvaluations_;
    }

    double accuracy() {
        return accuracy_;
    }

    double simplexLambda() {
        return simplexLambda_;
    }

    int maxStationaryStateIterations() {
        return maxStationaryStateIterations_;
    }

    Array guessSolution() {
        return guessSolution_;
    }

    void setGuessSolution(final Array a) {
        this.guessSolution_ = a;
    }

    //
    // package-private accessors used by FittingMethod (bond-helper branch)
    //

    BondHelper[] bondHelpers() {
        return bondHelpers_;
    }

    /** Mirrors C++ {@code numberOfBonds()}. */
    public int numberOfBonds() {
        return bondHelpers_.length;
    }

    //
    // discount implementation
    //

    @Override
    protected double discountImpl(final double t) {
        calculate();
        return fittingMethod_.discount(fittingMethod_.solution_, t);
    }

    /** As C++ {@code LazyObject::calculate}: during the fit the bonds are priced with the curve as it is. */
    private void calculate() {
        if ( calculated_ ) {
            return;
        }
        calculated_ = true;
        try {
            performCalculations();
        } catch ( final RuntimeException e ) {
            calculated_ = false;
            throw e;
        }
    }

    private void performCalculations() {
        if ( maxEvaluations_ != 0 ) {
            // we need to fit, so we require helpers
            QL.require(bondHelpers_.length > 0, "no bond helpers given");
        } else {
            // no fit, but we need either an explicit max date or helpers from which to deduce it
            QL.require(!maxDate_.isNull() || bondHelpers_.length > 0, "no bond helpers or max date given");
        }

        if ( bondHelpers_.length > 0 ) {
            maxDate_ = Date.minDate();
            final Date refDate = referenceDate();

            // double check bond quotes still valid and/or instruments not expired
            for ( int i = 0; i < bondHelpers_.length; ++i ) {
                final String nth = DataFormatters.ordinal(i + 1);
                final Bond bond = bondHelpers_[i].bond();
                QL.require(bondHelpers_[i].quoteIsValid(),
                        nth + " bond (maturity: " + bond.maturityDate() + ") has an invalid price quote");
                final Date bondSettlement = bond.settlementDate();
                QL.require(bondSettlement.ge(refDate), nth + " bond settlemente date (" + bondSettlement
                        + ") before curve reference date (" + refDate + ")");
                QL.require(BondFunctions.isTradable(bond, bondSettlement), nth + " bond non tradable at "
                        + bondSettlement + " settlement date (maturity being " + bond.maturityDate() + ")");
                maxDate_ = Date.max(maxDate_, bondHelpers_[i].pillarDate());
                bondHelpers_[i].setTermStructure(this);
            }
        }

        fittingMethod_.init();
        fittingMethod_.calculate();
    }
}
