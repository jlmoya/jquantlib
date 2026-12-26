/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

/**
 * The swap of a swaption. The arguments of a swaption hold the swap itself, see {@link Swaption.ArgumentsImpl#swap}, and
 * no engine of the library needs this class.
 */
public final class UnderlyingSwap {

    private final FixedVsFloatingSwap swap_;
    private final double constantNominal_;

    public UnderlyingSwap(final Swaption.ArgumentsImpl args) {
        this.swap_ = args.swap;
        this.constantNominal_ = args.nominal;
    }

    public VanillaSwap.Type type() {
        return swap_.type();
    }

    /** The nominal of all coupons, which must be the same. */
    public double nominal() {
        return swap_.nominal();
    }

    /** The nominal of all coupons, or {@link Constants#NULL_REAL} if they are not the same. */
    public double constantNominal() {
        return constantNominal_;
    }

    public Schedule fixedSchedule() {
        return swap_.fixedSchedule();
    }

    public double fixedRate() {
        return swap_.fixedRate();
    }

    public DayCounter fixedDayCount() {
        return swap_.fixedDayCount();
    }

    public Schedule floatingSchedule() {
        return swap_.floatingSchedule();
    }

    public IborIndex iborIndex() {
        return swap_.iborIndex();
    }

    public double spread() {
        return swap_.spread();
    }

    /** Empty for an overnight swap, whose coupons take the day counter of the index. */
    public DayCounter floatingDayCount() {
        return swap_.floatingDayCount();
    }

    public BusinessDayConvention paymentConvention() {
        return swap_.paymentConvention();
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
        return swap_.fairRate();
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
