/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2007 Giorgio Facchinetti

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;

/**
 * Helper class for instantiating standard market swaptions.
 * <p>
 * Port of C++ QuantLib v1.42.1 {@code ql/instruments/makeswaption.{hpp,cpp}}.
 * <p>
 * An {@link OvernightIndexedSwapIndex} gives a swaption on an {@link OvernightIndexedSwap}, any other index one on a
 * {@link VanillaSwap}.
 */
public class MakeSwaption {

    //
    // private fields
    //

    private final SwapIndex swapIndex_;
    private Settlement.Type delivery_;
    private Settlement.Method settlementMethod_;

    private Period optionTenor_;
    private BusinessDayConvention optionConvention_;
    private Date fixingDate_;
    private Date exerciseDate_;
    private Calendar exerciseCalendar_;

    private final double strike_;          // Constants.NULL_REAL → ATM
    private VanillaSwap.Type underlyingType_;
    private double nominal_;
    private Boolean useIndexedCoupons_;   // null → not set (Java boxed boolean)

    private PricingEngine engine_;

    //
    // public constructors
    //

    /**
     * Build a swaption using a SwapIndex and an option tenor (period from today). Strike defaults to ATM-on-curves
     * ({@link Constants#NULL_REAL} sentinel).
     */
    public MakeSwaption(final SwapIndex swapIndex, final Period optionTenor) {
        this(swapIndex, optionTenor, Constants.NULL_REAL);
    }

    public MakeSwaption(final SwapIndex swapIndex, final Period optionTenor, final double strike) {
        QL.require(swapIndex != null, "swap index required");
        QL.require(optionTenor != null, "option tenor required");
        this.swapIndex_ = swapIndex;
        this.delivery_ = Settlement.Type.Physical;
        this.settlementMethod_ = Settlement.Method.PhysicalOTC;
        this.optionTenor_ = optionTenor;
        this.optionConvention_ = BusinessDayConvention.ModifiedFollowing;
        this.strike_ = strike;
        this.underlyingType_ = VanillaSwap.Type.Payer;
        this.nominal_ = 1.0;
    }

    /** Build a swaption using a SwapIndex and a fixed fixing-date. */
    public MakeSwaption(final SwapIndex swapIndex, final Date fixingDate) {
        this(swapIndex, fixingDate, Constants.NULL_REAL);
    }

    public MakeSwaption(final SwapIndex swapIndex, final Date fixingDate, final double strike) {
        QL.require(swapIndex != null, "swap index required");
        QL.require(fixingDate != null, "fixing date required");
        this.swapIndex_ = swapIndex;
        this.delivery_ = Settlement.Type.Physical;
        this.settlementMethod_ = Settlement.Method.PhysicalOTC;
        this.optionConvention_ = BusinessDayConvention.ModifiedFollowing;
        this.fixingDate_ = fixingDate.clone();
        this.strike_ = strike;
        this.underlyingType_ = VanillaSwap.Type.Payer;
        this.nominal_ = 1.0;
    }

    //
    // builder setters (chainable)
    //

    public MakeSwaption withNominal(final double n) {
        this.nominal_ = n;
        return this;
    }

    public MakeSwaption withSettlementType(final Settlement.Type delivery) {
        this.delivery_ = delivery;
        return this;
    }

    public MakeSwaption withSettlementMethod(final Settlement.Method settlementMethod) {
        this.settlementMethod_ = settlementMethod;
        return this;
    }

    public MakeSwaption withOptionConvention(final BusinessDayConvention bdc) {
        this.optionConvention_ = bdc;
        return this;
    }

    public MakeSwaption withExerciseDate(final Date d) {
        this.exerciseDate_ = d.clone();
        return this;
    }

    public MakeSwaption withExerciseCalendar(final Calendar cal) {
        this.exerciseCalendar_ = cal;
        return this;
    }

    /**
     * Alias for {@link #withExerciseCalendar(Calendar)}. The C++ MakeSwaption only exposes
     * {@code withExerciseCalendar}; this alias is supplied for callers using the more explicit name and is a no-op over
     * {@link #withExerciseCalendar(Calendar)}.
     */
    public MakeSwaption withExerciseDateCalendar(final Calendar cal) {
        return withExerciseCalendar(cal);
    }

    public MakeSwaption withUnderlyingType(final VanillaSwap.Type type) {
        this.underlyingType_ = type;
        return this;
    }

    public MakeSwaption withIndexedCoupons(final Boolean b) {
        this.useIndexedCoupons_ = b;
        return this;
    }

    public MakeSwaption withIndexedCoupons() {
        return withIndexedCoupons(true);
    }

    public MakeSwaption withAtParCoupons(final boolean b) {
        this.useIndexedCoupons_ = !b;
        return this;
    }

    public MakeSwaption withAtParCoupons() {
        return withAtParCoupons(true);
    }

    public MakeSwaption withPricingEngine(final PricingEngine engine) {
        this.engine_ = engine;
        return this;
    }

    //
    // build
    //

    /**
     * Build the {@link Swaption}, mirroring C++ {@code operator Swaption()} /
     * {@code operator ext::shared_ptr<Swaption>()}.
     */
    public Swaption value() {
        final Calendar calendar = exerciseCalendar_ == null || exerciseCalendar_.empty()
                ? swapIndex_.fixingCalendar() : exerciseCalendar_;
        final Date refDate = calendar.adjust(new Settings().evaluationDate());

        if ( fixingDate_ == null || fixingDate_.isNull() ) {
            fixingDate_ = calendar.advance(refDate, optionTenor_, optionConvention_);
        }

        final Exercise exercise;
        if ( exerciseDate_ == null || exerciseDate_.isNull() ) {
            exercise = new EuropeanExercise(fixingDate_);
        } else {
            QL.require(exerciseDate_.le(fixingDate_),
                    "exercise date (" + exerciseDate_ + ") must be less " + "than or equal to fixing date ("
                            + fixingDate_ + ")");
            exercise = new EuropeanExercise(exerciseDate_);
        }

        final OvernightIndexedSwapIndex overnight = swapIndex_ instanceof final OvernightIndexedSwapIndex o ? o : null;
        double usedStrike = strike_;
        if ( strike_ == Constants.NULL_REAL ) {
            // at the money on the curves of the index
            QL.require(!swapIndex_.forwardingTermStructure().empty(),
                    "null term structure set to this instance of " + swapIndex_.name());
            final PricingEngine engine = new DiscountingSwapEngine(swapIndex_.exogenousDiscount()
                    ? swapIndex_.discountingTermStructure() : swapIndex_.forwardingTermStructure(), false);
            if ( overnight != null ) {
                final OvernightIndexedSwap temp = overnight.underlyingOvernightIndexedSwap(fixingDate_);
                temp.setPricingEngine(engine);
                usedStrike = temp.fairRate();
            } else {
                final VanillaSwap temp = swapIndex_.underlyingSwap(fixingDate_);
                temp.setPricingEngine(engine);
                usedStrike = temp.fairRate();
            }
        }

        final BusinessDayConvention bdc = swapIndex_.fixedLegConvention();
        final Swaption swaption;
        if ( overnight != null ) {
            final OvernightIndexedSwap swap = new MakeOIS(swapIndex_.tenor(), overnight.overnightIndex(), usedStrike)
                    .withEffectiveDate(swapIndex_.valueDate(fixingDate_))
                    .withPaymentCalendar(swapIndex_.fixingCalendar()).withFixedLegDayCount(swapIndex_.dayCounter())
                    .withPaymentAdjustment(bdc).withFixedLegConvention(bdc)
                    .withFixedLegTerminationDateConvention(bdc).withType(underlyingType_).withNominal(nominal_).value();
            swaption = new Swaption(swap, exercise, delivery_, settlementMethod_);
        } else {
            final VanillaSwap swap = new MakeVanillaSwap(swapIndex_.tenor(), swapIndex_.iborIndex(), usedStrike)
                    .withEffectiveDate(swapIndex_.valueDate(fixingDate_))
                    .withFixedLegCalendar(swapIndex_.fixingCalendar()).withFixedLegDayCount(swapIndex_.dayCounter())
                    .withFixedLegTenor(swapIndex_.fixedLegTenor()).withFixedLegConvention(bdc)
                    .withFixedLegTerminationDateConvention(bdc).withType(underlyingType_).withNominal(nominal_)
                    .withIndexedCoupons(useIndexedCoupons_).value();
            swaption = new Swaption(swap, exercise, delivery_, settlementMethod_);
        }
        if ( engine_ != null ) {
            swaption.setPricingEngine(engine_);
        }
        return swaption;
    }
}
