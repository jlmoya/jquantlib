/*
 Copyright (C) 2009 Ueli Hofstetter
 Copyright (C) 2009 John Nichol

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
 Copyright (C) 2006 Mario Pucci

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

package org.jquantlib.termstructures.volatilities;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.time.Date;
import org.jquantlib.util.DefaultObservable;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;

import java.util.List;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Smile section base class
 *
 * @author Ueli Hofstetter
 * @author John Nichol
 */
public abstract class SmileSection implements Observer, Observable {

    private final DayCounter dc_;
    private final boolean isFloating_;
    /** Mirrors C++ {@code volatilityType_}; defaults to ShiftedLognormal. */
    private final VolatilityType volatilityType_;
    /** Mirrors C++ {@code shift_}; defaults to 0.0. */
    private final double shift_;
    /**
     * Implements multiple inheritance via delegate pattern to an inner class
     *
     * @see Observable
     * @see DefaultObservable
     */
    // Phase 2x A.4: WeakReferenceObservable to break cumulative
    // observer-list bleed across tests.
    private final DefaultObservable delegatedObservable = new org.jquantlib.util.WeakReferenceObservable(this);
    protected double exerciseTime_;
    private Date exerciseDate_ = new Date();

    //
    // public constructors
    //
    private Date reference_ = new Date();

    public SmileSection(final Date d, final DayCounter dc, final Date referenceDate) {
        this(d, dc, referenceDate, VolatilityType.ShiftedLognormal, 0.0);
    }

    public SmileSection(final Date d, final DayCounter dc, final Date referenceDate, final VolatilityType type,
            final double shift) {
        exerciseDate_ = d;
        dc_ = dc;
        volatilityType_ = type;
        shift_ = shift;
        isFloating_ = referenceDate.isNull();
        if ( isFloating_ ) {
            final Settings settings = new Settings();
            settings.evaluationDate().addObserver(this);
            reference_ = settings.evaluationDate().clone();
        } else
            reference_ = referenceDate;
        initializeExerciseTime();
    }

    public SmileSection(final /* @Time */ double exerciseTime, final DayCounter dc) {
        this(exerciseTime, dc, VolatilityType.ShiftedLognormal, 0.0);
    }

    //
    // abstract methods
    //

    public SmileSection(final /* @Time */ double exerciseTime, final DayCounter dc, final VolatilityType type,
            final double shift) {
        isFloating_ = false;
        dc_ = dc;
        volatilityType_ = type;
        shift_ = shift;
        exerciseTime_ = exerciseTime;
        if ( !(exerciseTime_ >= 0.0) ) {
            throw new LibraryException("expiry time must be positive: " + number(exerciseTime_) + " not allowed");
        }
    }

    public abstract double minStrike();

    public abstract double maxStrike();

    public abstract double atmLevel();

    //
    // public methods
    //

    protected abstract /* @Real */ double volatilityImpl(/* @Rate */ double strike);

    public double variance() {
        return variance(atmLevel());
    }

    public double volatility() {
        return volatility(atmLevel());
    }

    public void initializeExerciseTime() {
        QL.require(exerciseDate_.ge(reference_),
                "expiry date (" + exerciseDate_ + ") must be greater than reference date (" + reference_ + ")");
        exerciseTime_ = dc_.yearFraction(reference_, exerciseDate_);

    }

    public double variance(final double strike) {
        return varianceImpl(strike);
    }

    public double volatility(final double strike) {
        return volatilityImpl(strike);
    }

    /** The volatility of another type that gives the option the same price; no shift. */
    public double volatility(final double strike, final VolatilityType type) {
        return volatility(strike, type, 0.0);
    }

    /** The volatility of another type or shift that gives the option the same price. */
    public double volatility(final double strike, final VolatilityType type, final double shift) {
        if ( type == volatilityType_ && Closeness.isClose(shift, shift()) ) {
            return volatility(strike);
        }
        final double atm = atmLevel();
        QL.require(atm != Constants.NULL_REAL,
                "smile section must provide atm level to compute converted volatilties");
        final Option.Type option = strike >= atm ? Option.Type.Call : Option.Type.Put;
        final double premium = optionPrice(strike, option);
        final double premiumAtm = optionPrice(atm, option);
        if ( type != VolatilityType.ShiftedLognormal ) {
            return BlackFormula.bachelierBlackFormulaImpliedVol(option, strike, atm, exerciseTime(), premium);
        }
        double stdDev;
        try {
            stdDev = BlackFormula.blackFormulaImpliedStdDev(option, strike, atm, premium, 1.0, Double.NaN, 1.0e-6,
                    shift);
        } catch ( final RuntimeException e ) {
            stdDev = BlackFormula.blackFormulaImpliedStdDevChambers(option, strike, atm, premium, premiumAtm, 1.0,
                    shift);
        }
        return stdDev / Math.sqrt(exerciseTime());
    }

    public Date exerciseDate() {
        return exerciseDate_;
    }

    public Date referenceDate() {
        QL.require(!reference_.isNull(), "referenceDate not available for this instance");
        return reference_;
    }

    public double exerciseTime() {
        return exerciseTime_;
    }

    public DayCounter dayCounter() {
        return dc_;
    }

    /**
     * Volatility type (ShiftedLognormal or Normal). Mirrors C++ {@code SmileSection::volatilityType()}.
     */
    public VolatilityType volatilityType() {
        return volatilityType_;
    }

    /**
     * Displacement shift (zero for unshifted lognormal / normal). Mirrors C++ {@code SmileSection::shift()}.
     */
    public double shift() {
        return shift_;
    }

    /**
     * Call or put option price using this smile section. Mirrors C++ {@code SmileSection::optionPrice}.
     *
     * <p>For ShiftedLognormal: uses Black formula. For Normal: uses Bachelier formula.
     * Discount defaults to 1.0 (undiscounted).
     */
    public double optionPrice(final double strike, final Option.Type type, final double discount) {
        final double atm = atmLevel();
        QL.require(atm != Constants.NULL_REAL, "smile section must provide atm level to compute option price");
        if ( volatilityType_ == VolatilityType.ShiftedLognormal ) {
            // Mirror C++: if strike == -shift (at lower barrier) use default stddev=0.2
            final double stddev = Math.abs(strike + shift_) < Constants.QL_EPSILON ? 0.2 : Math.sqrt(variance(strike));
            // When strike+shift == 0 (at-barrier), replicate C++ blackFormula inline:
            // strike_shifted = 0 → formula returns fwd*discount for Call, 0 for Put.
            if ( Math.abs(strike + shift_) < Constants.QL_EPSILON ) {
                final double fwd = atm + shift_;
                return type == Option.Type.Call ? fwd * discount : 0.0;
            }
            return BlackFormula.blackFormula(type, strike, atm, stddev, discount, shift_);
        } else {
            return BlackFormula.bachelierBlackFormula(type, strike, atm, Math.sqrt(variance(strike)), discount);
        }
    }

    /**
     * Convenience overload: undiscounted option price (discount=1.0).
     */
    public double optionPrice(final double strike, final Option.Type type) {
        return optionPrice(strike, type, 1.0);
    }

    /**
     * Digital call/put option price computed via a centred finite difference on the call price function, mirroring C++
     * {@code SmileSection::digitalOptionPrice}:
     * <pre>
     *   m  = (volatilityType == ShiftedLognormal ? -shift() : -infinity)
     *   kl = max(strike - gap/2, m)
     *   kr = kl + gap
     *   D  = sign(type) * (P(kl, type) - P(kr, type)) / gap
     * </pre>
     * where {@code P(strike, type)} is {@link #optionPrice(double, Option.Type, double)}.
     *
     * @param strike   strike rate
     * @param type     {@link Option.Type#Call} or {@link Option.Type#Put}
     * @param discount discount factor applied to the call/put leg
     * @param gap      finite-difference gap (e.g. 1e-5)
     * @return digital option price
     */
    public double digitalOptionPrice(final double strike, final Option.Type type, final double discount,
            final double gap) {
        final double m = (volatilityType_ == VolatilityType.ShiftedLognormal) ? -shift_ : -Double.MAX_VALUE;
        final double kl = Math.max(strike - 0.5 * gap, m);
        final double kr = kl + gap;
        final double sign = (type == Option.Type.Call) ? 1.0 : -1.0;
        return sign * (optionPrice(kl, type, discount) - optionPrice(kr, type, discount)) / gap;
    }

    //
    // protected methods
    //

    /**
     * Convenience overload: undiscounted ({@code discount=1.0}) digital with {@code gap=1e-5} (matches C++ default
     * {@code marketRateAccuracy_} class).
     */
    public double digitalOptionPrice(final double strike, final Option.Type type) {
        return digitalOptionPrice(strike, type, 1.0, 1.0e-5);
    }

    /** Black vega for a change of the volatility by 1%. */
    public double vega(final double strike, final double discount) {
        final double atm = atmLevel();
        QL.require(atm != Constants.NULL_REAL, "smile section must provide atm level to compute option vega");
        QL.require(volatilityType() == VolatilityType.ShiftedLognormal,
                "vega for normal smilesection not yet implemented");
        return BlackFormula.blackFormulaStdDevDerivative(strike, atm, Math.sqrt(variance(strike)), discount, shift())
                * Math.sqrt(exerciseTime()) * 0.01;
    }

    /** Undiscounted vega. */
    public double vega(final double strike) {
        return vega(strike, 1.0);
    }

    /**
     * Risk-neutral probability density at {@code strike}, by the Breeden-Litzenberger identity applied as a centred
     * finite difference of the digital price.
     * <p>
     * Mirrors C++ {@code SmileSection::density(Rate strike, Real discount = 1.0, Real gap = 1.0e-4)}
     * ({@code ql/termstructures/volatility/smilesection.cpp}). Note the default gap here (1e-4) differs from the one
     * {@link #digitalOptionPrice(double, Option.Type, double, double)} defaults to (1e-5), and that the same
     * {@code gap} is passed down to the two digital prices — a port that uses a different gap diverges in the wings.
     */
    public double density(final double strike, final double discount, final double gap) {
        final double m = (volatilityType_ == VolatilityType.ShiftedLognormal) ? -shift_ : -Double.MAX_VALUE;
        final double kl = Math.max(strike - gap / 2.0, m);
        final double kr = kl + gap;
        return (digitalOptionPrice(kl, Option.Type.Call, discount, gap)
                - digitalOptionPrice(kr, Option.Type.Call, discount, gap)) / gap;
    }

    /**
     * Convenience overload using the C++ defaults: undiscounted, {@code gap = 1e-4}.
     */
    public double density(final double strike) {
        return density(strike, 1.0, 1.0e-4);
    }

    //
    // implements Observer
    //

    protected /* @Real */ double varianceImpl(/* @Rate */ final double strike) {
        /* @Volatility */
        final double v = volatilityImpl(strike);
        return v * v * exerciseTime();

    }

    //
    // implements Observable
    //

    @Override
    public void update() {
        if ( isFloating_ ) {
            final Settings settings = new Settings();
            reference_ = settings.evaluationDate().clone();
            initializeExerciseTime();
        }

    }

    @Override
    public void addObserver(final Observer observer) {
        delegatedObservable.addObserver(observer);
    }

    @Override
    public int countObservers() {
        return delegatedObservable.countObservers();
    }

    @Override
    public void deleteObserver(final Observer observer) {
        delegatedObservable.deleteObserver(observer);
    }

    @Override
    public void notifyObservers() {
        delegatedObservable.notifyObservers();
    }

    @Override
    public void notifyObservers(final Object arg) {
        delegatedObservable.notifyObservers(arg);
    }

    @Override
    public void deleteObservers() {
        delegatedObservable.deleteObservers();
    }

    @Override
    public List< Observer > getObservers() {
        return delegatedObservable.getObservers();
    }

}
