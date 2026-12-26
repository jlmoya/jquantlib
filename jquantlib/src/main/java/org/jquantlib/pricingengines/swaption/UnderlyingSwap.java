/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

import java.util.Arrays;

/**
 * The swap of a swaption with the names of C++ {@code FixedVsFloatingSwap}. The two kinds of swap that a swaption can
 * have share only {@link Swap} as a base class here.
 */
public final class UnderlyingSwap {

    private final VanillaSwap vanilla_;
    private final OvernightIndexedSwap overnight_;
    private final Swap swap_;

    public UnderlyingSwap(final Swaption.ArgumentsImpl args) {
        this.vanilla_ = args.swap;
        this.overnight_ = args.ois;
        this.swap_ = vanilla_ != null ? vanilla_ : overnight_;
    }

    public VanillaSwap.Type type() {
        return vanilla_ != null ? vanilla_.type() : overnight_.type();
    }

    /** The nominal of all coupons, which must be the same. */
    public double nominal() {
        return vanilla_ != null ? vanilla_.nominal() : overnight_.nominal();
    }

    /** The nominal of all coupons, or {@link Constants#NULL_REAL} if they are not the same. */
    public double constantNominal() {
        if ( vanilla_ != null ) {
            return vanilla_.nominal();
        }
        final double[] nominals = overnight_.fixedNominals();
        return Arrays.equals(nominals, overnight_.overnightNominals())
                && Arrays.stream(nominals).allMatch(n -> n == nominals[0]) ? nominals[0] : Constants.NULL_REAL;
    }

    public Schedule fixedSchedule() {
        return vanilla_ != null ? vanilla_.fixedSchedule() : overnight_.fixedSchedule();
    }

    public double fixedRate() {
        return vanilla_ != null ? vanilla_.fixedRate() : overnight_.fixedRate();
    }

    public DayCounter fixedDayCount() {
        return vanilla_ != null ? vanilla_.fixedDayCount() : overnight_.fixedDayCount();
    }

    public Schedule floatingSchedule() {
        return vanilla_ != null ? vanilla_.floatingSchedule() : overnight_.overnightSchedule();
    }

    public IborIndex iborIndex() {
        return vanilla_ != null ? vanilla_.iborIndex() : overnight_.overnightIndex();
    }

    public double spread() {
        return vanilla_ != null ? vanilla_.spread() : overnight_.spread();
    }

    /** Empty for an overnight swap, whose coupons take the day counter of the index. */
    public DayCounter floatingDayCount() {
        return vanilla_ != null ? vanilla_.floatingDayCount() : new DayCounter();
    }

    public BusinessDayConvention paymentConvention() {
        return vanilla_ != null ? vanilla_.paymentConvention() : overnight_.paymentConvention();
    }

    public Leg fixedLeg() {
        return swap_.leg(0);
    }

    public Leg floatingLeg() {
        return swap_.leg(1);
    }

    //
    // results
    //

    public double fairRate() {
        return vanilla_ != null ? vanilla_.fairRate() : overnight_.fairRate();
    }

    public double fixedLegBPS() {
        return swap_.legBPS(0);
    }

    public double floatingLegBPS() {
        return swap_.legBPS(1);
    }

    public Date valuationDate() {
        return swap_.valuationDate();
    }

    public void setPricingEngine(final PricingEngine engine) {
        swap_.setPricingEngine(engine);
    }
}
