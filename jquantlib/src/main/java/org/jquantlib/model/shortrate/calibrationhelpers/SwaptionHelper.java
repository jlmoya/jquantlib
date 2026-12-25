/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2007 StatPro Italia srl
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.model.shortrate.calibrationhelpers;

import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BachelierSwaptionEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.pricingengines.swaption.DiscretizedSwaption;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.time.*;
import org.jquantlib.time.calendars.NullCalendar;

import java.util.List;

/**
 * Swaption calibration helper.
 * <p>
 * Port of C++ v1.42.1 {@code ql/models/shortrate/calibrationhelpers/swaptionhelper.{hpp,cpp}}.
 * <p>
 * With an overnight index the underlying is an overnight-indexed swap; engines that are based on a model treat it as a
 * vanilla swap, which is at best a decent proxy.
 */
public class SwaptionHelper extends BlackCalibrationHelper {

    private final Period maturity_;
    private final Period length_;
    private final Period fixedLegTenor_;
    private final IborIndex index_;
    private final Handle< YieldTermStructure > termStructure_;
    private final DayCounter fixedLegDayCounter_;
    private final DayCounter floatingLegDayCounter_;
    private final double strike_;
    private final double nominal_;
    private final Date exerciseDate_;
    private final Date endDate_;
    private final int settlementDays_;
    private final RateAveraging.Type averagingMethod_;
    private VanillaSwap swap_;
    private OvernightIndexedSwap ois_;
    private HelperSwaption swaption_;
    private double exerciseRate_;

    // from the maturity and the length

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, CalibrationErrorType.RelativePriceError);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, Constants.NULL_REAL);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, 1.0);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, VolatilityType.ShiftedLognormal);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal,
            final VolatilityType type) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, 0.0);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, Constants.NULL_NATURAL);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift, final int settlementDays) {
        this(maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, settlementDays, RateAveraging.Type.Compound);
    }

    public SwaptionHelper(final Period maturity, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift, final int settlementDays, final RateAveraging.Type averagingMethod) {
        this(null, null, maturity, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, settlementDays, averagingMethod);
    }

    // from the exercise date and the length

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, CalibrationErrorType.RelativePriceError);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, Constants.NULL_REAL);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, 1.0);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, VolatilityType.ShiftedLognormal);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal,
            final VolatilityType type) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, 0.0);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, Constants.NULL_NATURAL);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift, final int settlementDays) {
        this(exerciseDate, length, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, settlementDays, RateAveraging.Type.Compound);
    }

    public SwaptionHelper(final Date exerciseDate, final Period length, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift, final int settlementDays, final RateAveraging.Type averagingMethod) {
        this(exerciseDate, null, new Period(0, TimeUnit.Days), length, volatility, index, fixedLegTenor,
                fixedLegDayCounter, floatingLegDayCounter, termStructure, errorType, strike, nominal, type, shift,
                settlementDays, averagingMethod);
    }

    // from the exercise date and the end date

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, CalibrationErrorType.RelativePriceError);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, Constants.NULL_REAL);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, 1.0);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, VolatilityType.ShiftedLognormal);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal,
            final VolatilityType type) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, 0.0);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, Constants.NULL_NATURAL);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift, final int settlementDays) {
        this(exerciseDate, endDate, volatility, index, fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter,
                termStructure, errorType, strike, nominal, type, shift, settlementDays, RateAveraging.Type.Compound);
    }

    public SwaptionHelper(final Date exerciseDate, final Date endDate, final Handle< Quote > volatility,
            final IborIndex index, final Period fixedLegTenor, final DayCounter fixedLegDayCounter,
            final DayCounter floatingLegDayCounter, final Handle< YieldTermStructure > termStructure,
            final CalibrationErrorType errorType, final double strike, final double nominal, final VolatilityType type,
            final double shift, final int settlementDays, final RateAveraging.Type averagingMethod) {
        this(exerciseDate, endDate, new Period(0, TimeUnit.Days), new Period(0, TimeUnit.Days), volatility, index,
                fixedLegTenor, fixedLegDayCounter, floatingLegDayCounter, termStructure, errorType, strike, nominal,
                type, shift, settlementDays, averagingMethod);
    }

    private SwaptionHelper(final Date exerciseDate, final Date endDate, final Period maturity, final Period length,
            final Handle< Quote > volatility, final IborIndex index, final Period fixedLegTenor,
            final DayCounter fixedLegDayCounter, final DayCounter floatingLegDayCounter,
            final Handle< YieldTermStructure > termStructure, final CalibrationErrorType errorType, final double strike,
            final double nominal, final VolatilityType type, final double shift, final int settlementDays,
            final RateAveraging.Type averagingMethod) {
        super(volatility, errorType, type, shift);
        this.exerciseDate_ = exerciseDate;
        this.endDate_ = endDate;
        this.maturity_ = maturity;
        this.length_ = length;
        this.fixedLegTenor_ = fixedLegTenor;
        this.index_ = index;
        this.termStructure_ = termStructure;
        this.fixedLegDayCounter_ = fixedLegDayCounter;
        this.floatingLegDayCounter_ = floatingLegDayCounter;
        this.strike_ = strike;
        this.nominal_ = nominal;
        this.settlementDays_ = settlementDays;
        this.averagingMethod_ = averagingMethod;
        this.index_.addObserver(this);
        this.termStructure_.addObserver(this);
    }

    //
    // public inspectors
    //

    /** The underlying swap; null for an overnight index. */
    public VanillaSwap underlying() {
        calculate();
        return swap_;
    }

    /** The underlying swap of an overnight index; null otherwise. */
    public OvernightIndexedSwap underlyingOis() {
        calculate();
        return ois_;
    }

    public Swaption swaption() {
        calculate();
        return swaption_;
    }

    //
    // overrides BlackCalibrationHelper / LazyObject
    //

    @Override
    protected void performCalculations() {
        final Calendar calendar = index_.fixingCalendar();
        Date exerciseDate = exerciseDate_;
        if ( exerciseDate == null || exerciseDate.isNull() ) {
            exerciseDate = calendar.advance(termStructure_.currentLink().referenceDate(), maturity_,
                    index_.businessDayConvention());
        }
        final Date startDate;
        if ( settlementDays_ == Constants.NULL_NATURAL ) {
            startDate = index_.valueDate(calendar.adjust(exerciseDate, BusinessDayConvention.Following));
        } else {
            startDate = calendar.advance(exerciseDate, new Period(index_.fixingDays(), TimeUnit.Days),
                    index_.businessDayConvention());
        }
        Date endDate = endDate_;
        if ( endDate == null || endDate.isNull() ) {
            endDate = calendar.advance(startDate, length_, index_.businessDayConvention());
        }
        final Schedule fixedSchedule = new Schedule(startDate, endDate, fixedLegTenor_, calendar,
                index_.businessDayConvention(), index_.businessDayConvention(), DateGeneration.Rule.Forward, false);
        final Schedule floatSchedule = new Schedule(startDate, endDate, index_.tenor(), calendar,
                index_.businessDayConvention(), index_.businessDayConvention(), DateGeneration.Rule.Forward, false);

        final DiscountingSwapEngine swapEngine = new DiscountingSwapEngine(termStructure_, false);
        final Exercise exercise = new EuropeanExercise(exerciseDate);
        makeSwap(fixedSchedule, floatSchedule, 0.0, VanillaSwap.Type.Receiver, swapEngine);
        final double forward = ois_ != null ? ois_.fairRate() : swap_.fairRate();
        VanillaSwap.Type type = VanillaSwap.Type.Receiver;
        if ( strike_ == Constants.NULL_REAL ) {
            exerciseRate_ = forward;
        } else {
            exerciseRate_ = strike_;
            type = strike_ <= forward ? VanillaSwap.Type.Receiver : VanillaSwap.Type.Payer;
        }
        makeSwap(fixedSchedule, floatSchedule, exerciseRate_, type, swapEngine);
        swaption_ = ois_ != null ? new HelperSwaption(ois_, exercise) : new HelperSwaption(swap_, exercise);
        super.performCalculations();
    }

    /** Adds the times that a tree needs for the swaption. */
    @Override
    public void addTimesTo(final List< Double > times) {
        calculate();
        final YieldTermStructure curve = termStructure_.currentLink();
        times.addAll(new DiscretizedSwaption(swaption_.arguments(), curve.referenceDate(),
                curve.dayCounter()).mandatoryTimes());
    }

    @Override
    public double modelValue() {
        calculate();
        swaption_.setPricingEngine(engine_);
        return swaption_.NPV();
    }

    @Override
    public double blackPrice(final double sigma) {
        calculate();
        final Handle< Quote > vol = new Handle< Quote >(new SimpleQuote(sigma));
        final Handle< SwaptionVolatilityStructure > surface = new Handle< SwaptionVolatilityStructure >(
                new ConstantSwaptionVolatility(0, new NullCalendar(), BusinessDayConvention.Following, vol,
                        new Actual365Fixed(), volatilityType_,
                        volatilityType_ == VolatilityType.ShiftedLognormal ? shift_ : 0.0));
        final PricingEngine engine = switch (volatilityType_) {
            case ShiftedLognormal -> new BlackSwaptionEngine(termStructure_, surface);
            case Normal -> new BachelierSwaptionEngine(termStructure_, surface);
        };
        swaption_.setPricingEngine(engine);
        final double value = swaption_.NPV();
        swaption_.setPricingEngine(engine_);
        return value;
    }

    private void makeSwap(final Schedule fixedSchedule, final Schedule floatSchedule, final double exerciseRate,
            final VanillaSwap.Type type, final PricingEngine engine) {
        if ( index_ instanceof final OvernightIndex onIndex ) {
            ois_ = new OvernightIndexedSwap(type, nominal_, fixedSchedule, exerciseRate, fixedLegDayCounter_,
                    floatSchedule, onIndex, 0.0, 0, BusinessDayConvention.Following, null, true, averagingMethod_);
            ois_.setPricingEngine(engine);
        } else {
            swap_ = new VanillaSwap(type, nominal_, fixedSchedule, exerciseRate, fixedLegDayCounter_, floatSchedule,
                    index_, 0.0, floatingLegDayCounter_);
            swap_.setPricingEngine(engine);
        }
    }

    /** A swaption that gives its arguments to the helper. */
    private static final class HelperSwaption extends Swaption {

        private HelperSwaption(final VanillaSwap swap, final Exercise exercise) {
            super(swap, exercise);
        }

        private HelperSwaption(final OvernightIndexedSwap swap, final Exercise exercise) {
            super(swap, exercise);
        }

        private Swaption.ArgumentsImpl arguments() {
            final Swaption.ArgumentsImpl arguments = new Swaption.ArgumentsImpl();
            setupArguments(arguments);
            return arguments;
        }
    }
}
