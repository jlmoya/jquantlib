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
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2006, 2007 StatPro Italia srl
 Copyright (C) 2007 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.instruments;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

/**
 * Fixed-rate vs floating-rate swap.
 *
 * <p>The fixed leg is built here; the floating leg must be built by the constructor of the extending class, see
 * {@link #setFloatingLeg(Leg)}.
 *
 * <p>If no payment convention is passed, the convention of the floating-rate schedule is used.
 *
 * <p>Warning: if {@code Settings.includeReferenceDateCashFlows()} is {@code true}, payments occurring at the settlement
 * date of the swap might be included in the NPV and therefore affect the fair-rate and fair-spread calculation. This
 * might not be what you want.
 *
 * @author JQuantLib migration team
 */
public abstract class FixedVsFloatingSwap extends Swap {

    private static final /*@Spread*/ double BASIS_POINT = 1.0e-4;

    private final VanillaSwap.Type type_;
    private final double[] fixedNominals_;
    private final Schedule fixedSchedule_;
    private final /*@Rate*/ double fixedRate_;
    private final DayCounter fixedDayCount_;
    private final double[] floatingNominals_;
    private final Schedule floatingSchedule_;
    private final IborIndex iborIndex_;
    private final /*@Spread*/ double spread_;
    private final DayCounter floatingDayCount_;
    private final BusinessDayConvention paymentConvention_;
    private final int paymentLag_;
    private final Calendar paymentCalendar_;

    // results
    private /*@Rate*/ double fairRate_ = Constants.NULL_REAL;
    private /*@Spread*/ double fairSpread_ = Constants.NULL_REAL;

    private final boolean constantNominals_;
    private final boolean sameNominals_;

    //
    // protected constructors
    //

    /**
     * @param fixedNominals     the nominals of the fixed coupons; the last one is also that of all later coupons
     * @param fixedDayCount     the day counter of the fixed leg; that of the index if it is {@code null} or empty
     * @param floatingDayCount  the day counter of the floating leg; empty if the coupons take that of the index
     * @param paymentConvention the convention for payment dates; {@code null} means the convention of the floating
     *                          schedule
     * @param paymentCalendar   the calendar of the payment dates; {@code null} or empty means those of the schedules
     */
    protected FixedVsFloatingSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount,
            final double[] floatingNominals, final Schedule floatingSchedule, final IborIndex iborIndex,
            final /*@Spread*/ double spread, final DayCounter floatingDayCount,
            final BusinessDayConvention paymentConvention, final int paymentLag, final Calendar paymentCalendar) {
        super(2);
        QL.require(iborIndex != null, "null floating index provided");
        this.type_ = type;
        this.fixedNominals_ = fixedNominals.clone();
        this.fixedSchedule_ = fixedSchedule;
        this.fixedRate_ = fixedRate;
        this.fixedDayCount_ = fixedDayCount == null || fixedDayCount.empty() ? iborIndex.dayCounter() : fixedDayCount;
        this.floatingNominals_ = floatingNominals.clone();
        this.floatingSchedule_ = floatingSchedule;
        this.iborIndex_ = iborIndex;
        this.spread_ = spread;
        this.floatingDayCount_ = floatingDayCount == null ? new DayCounter() : floatingDayCount;
        this.paymentConvention_ = paymentConvention != null
                ? paymentConvention
                : floatingSchedule.businessDayConvention();
        this.paymentLag_ = paymentLag;
        this.paymentCalendar_ = paymentCalendar == null ? new Calendar() : paymentCalendar;

        super.legs.add(new FixedRateLeg(fixedSchedule_, fixedDayCount_).withNotionals(fixedNominals_)
                .withCouponRates(fixedRate_).withPaymentAdjustment(paymentConvention_).withPaymentLag(paymentLag_)
                .withPaymentCalendar(paymentCalendar_.empty() ? fixedSchedule_.calendar() : paymentCalendar_)
                .Leg());
        super.legs.add(new Leg());

        switch ( type_ ) {
        case Payer:
            super.payer[0] = -1.0;
            super.payer[1] = +1.0;
            break;
        case Receiver:
            super.payer[0] = +1.0;
            super.payer[1] = -1.0;
            break;
        default:
            throw new LibraryException("Unknown vanilla-swap type");
        }

        // Constant nominals of a different number per leg count as different, as in C++.
        sameNominals_ = Arrays.equals(fixedNominals_, floatingNominals_);
        constantNominals_ = sameNominals_ && Arrays.stream(fixedNominals_).allMatch(x -> x == fixedNominals_[0]);
    }

    protected FixedVsFloatingSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount,
            final double[] floatingNominals, final Schedule floatingSchedule, final IborIndex iborIndex,
            final /*@Spread*/ double spread, final DayCounter floatingDayCount) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDayCount, floatingNominals, floatingSchedule,
                iborIndex, spread, floatingDayCount, null, 0, new Calendar());
    }

    protected FixedVsFloatingSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount,
            final double[] floatingNominals, final Schedule floatingSchedule, final IborIndex iborIndex,
            final /*@Spread*/ double spread, final DayCounter floatingDayCount,
            final BusinessDayConvention paymentConvention) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDayCount, floatingNominals, floatingSchedule,
                iborIndex, spread, floatingDayCount, paymentConvention, 0, new Calendar());
    }

    protected FixedVsFloatingSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount,
            final double[] floatingNominals, final Schedule floatingSchedule, final IborIndex iborIndex,
            final /*@Spread*/ double spread, final DayCounter floatingDayCount,
            final BusinessDayConvention paymentConvention, final int paymentLag) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDayCount, floatingNominals, floatingSchedule,
                iborIndex, spread, floatingDayCount, paymentConvention, paymentLag, new Calendar());
    }

    /** Sets the floating leg and observes its coupons. For the constructors of the extending classes. */
    protected final void setFloatingLeg(final Leg floatingLeg) {
        super.legs.set(1, floatingLeg);
        for ( final CashFlow item : floatingLeg ) {
            item.addObserver(this);
        }
    }

    //
    // inspectors
    //

    public VanillaSwap.Type type() /* @ReadOnly */ {
        return type_;
    }

    /** This throws if the nominal is not constant across coupons. */
    public /*@Real*/ double nominal() /* @ReadOnly */ {
        QL.require(constantNominals_, "nominal is not constant");
        return fixedNominals_[0];
    }

    /** This throws if the nominals are not the same for the two legs. */
    public double[] nominals() /* @ReadOnly */ {
        QL.require(sameNominals_, "different nominals on fixed and floating leg");
        return fixedNominals_.clone();
    }

    public double[] fixedNominals() /* @ReadOnly */ {
        return fixedNominals_.clone();
    }

    public Schedule fixedSchedule() /* @ReadOnly */ {
        return fixedSchedule_;
    }

    public /*@Rate*/ double fixedRate() /* @ReadOnly */ {
        return fixedRate_;
    }

    public DayCounter fixedDayCount() /* @ReadOnly */ {
        return fixedDayCount_;
    }

    public double[] floatingNominals() /* @ReadOnly */ {
        return floatingNominals_.clone();
    }

    public Schedule floatingSchedule() /* @ReadOnly */ {
        return floatingSchedule_;
    }

    public IborIndex iborIndex() /* @ReadOnly */ {
        return iborIndex_;
    }

    public /*@Spread*/ double spread() /* @ReadOnly */ {
        return spread_;
    }

    public DayCounter floatingDayCount() /* @ReadOnly */ {
        return floatingDayCount_;
    }

    public BusinessDayConvention paymentConvention() /* @ReadOnly */ {
        return paymentConvention_;
    }

    public int paymentLag() /* @ReadOnly */ {
        return paymentLag_;
    }

    /** The payment calendar given at construction; empty if the calendars of the schedules apply. */
    public Calendar paymentCalendar() /* @ReadOnly */ {
        return paymentCalendar_;
    }

    public Leg fixedLeg() /* @ReadOnly */ {
        return legs.get(0);
    }

    public Leg floatingLeg() /* @ReadOnly */ {
        return legs.get(1);
    }

    //
    // results
    //

    public /*@Real*/ double fixedLegBPS() /* @ReadOnly */ {
        calculate();
        QL.require(legBPS[0] != Constants.NULL_REAL, "result not available");
        return legBPS[0];
    }

    public /*@Real*/ double fixedLegNPV() /* @ReadOnly */ {
        calculate();
        QL.require(legNPV[0] != Constants.NULL_REAL, "result not available");
        return legNPV[0];
    }

    public /*@Rate*/ double fairRate() /* @ReadOnly */ {
        calculate();
        QL.require(fairRate_ != Constants.NULL_REAL, "result not available");
        return fairRate_;
    }

    public /*@Real*/ double floatingLegBPS() /* @ReadOnly */ {
        calculate();
        QL.require(legBPS[1] != Constants.NULL_REAL, "result not available");
        return legBPS[1];
    }

    public /*@Real*/ double floatingLegNPV() /* @ReadOnly */ {
        calculate();
        QL.require(legNPV[1] != Constants.NULL_REAL, "result not available");
        return legNPV[1];
    }

    public /*@Spread*/ double fairSpread() /* @ReadOnly */ {
        calculate();
        QL.require(fairSpread_ != Constants.NULL_REAL, "result not available");
        return fairSpread_;
    }

    //
    // overrides Swap
    //

    @Override
    public void setupExpired() /* @ReadOnly */ {
        super.setupExpired();
        legBPS[0] = legBPS[1] = 0.0;
        fairRate_ = Constants.NULL_REAL;
        fairSpread_ = Constants.NULL_REAL;
    }

    @Override
    public void setupArguments(final PricingEngine.Arguments args) /* @ReadOnly */ {
        super.setupArguments(args);

        if ( !(args instanceof FixedVsFloatingSwap.ArgumentsImpl arguments) ) {
            return; // it's a swap engine...
        }

        arguments.type = type_;
        arguments.nominal = constantNominals_ ? nominal() : Constants.NULL_REAL;

        final Leg fixedCoupons = fixedLeg();
        final int n = fixedCoupons.size();
        arguments.fixedResetDates = new ArrayList<>(n);
        arguments.fixedPayDates = new ArrayList<>(n);
        arguments.fixedNominals = new ArrayList<>(n);
        arguments.fixedCoupons = new ArrayList<>(n);
        for ( final CashFlow item : fixedCoupons ) {
            final FixedRateCoupon coupon = (FixedRateCoupon) item;
            arguments.fixedPayDates.add(coupon.date());
            arguments.fixedResetDates.add(coupon.accrualStartDate());
            arguments.fixedCoupons.add(coupon.amount());
            arguments.fixedNominals.add(coupon.nominal());
        }

        setupFloatingArguments(arguments);
    }

    /** Sets the arguments of the floating leg. */
    protected abstract void setupFloatingArguments(ArgumentsImpl args) /* @ReadOnly */;

    /** What {@link #setupFloatingArguments} does if all flows of the floating leg are floating-rate coupons. */
    protected final void setupFloatingCoupons(final ArgumentsImpl args) /* @ReadOnly */ {
        final Leg floatingCoupons = floatingLeg();
        final int n = floatingCoupons.size();
        args.floatingResetDates = new ArrayList<>(n);
        args.floatingPayDates = new ArrayList<>(n);
        args.floatingFixingDates = new ArrayList<>(n);
        args.floatingAccrualTimes = new ArrayList<>(n);
        args.floatingSpreads = new ArrayList<>(n);
        args.floatingCoupons = new ArrayList<>(n);
        args.floatingNominals = new ArrayList<>(n);
        for ( final CashFlow item : floatingCoupons ) {
            final FloatingRateCoupon coupon = (FloatingRateCoupon) item;
            args.floatingResetDates.add(coupon.accrualStartDate());
            args.floatingPayDates.add(coupon.date());
            args.floatingNominals.add(coupon.nominal());

            args.floatingFixingDates.add(coupon.fixingDate());
            args.floatingAccrualTimes.add(coupon.accrualPeriod());
            args.floatingSpreads.add(coupon.spread());
            double amount;
            try {
                amount = coupon.amount();
            } catch ( final LibraryException e ) {
                amount = Constants.NULL_REAL;
            }
            args.floatingCoupons.add(amount);
        }
    }

    @Override
    public void fetchResults(final PricingEngine.Results r) /* @ReadOnly */ {
        super.fetchResults(r);

        if ( r instanceof FixedVsFloatingSwap.ResultsImpl results ) { // might be a swap engine, so no error is thrown
            fairRate_ = results.fairRate;
            fairSpread_ = results.fairSpread;
        } else {
            fairRate_ = Constants.NULL_REAL;
            fairSpread_ = Constants.NULL_REAL;
        }

        if ( fairRate_ == Constants.NULL_REAL ) {
            // calculate it from other results
            if ( legBPS[0] != Constants.NULL_REAL && legBPS[0] != 0.0 ) {
                fairRate_ = fixedRate_ - NPV / (legBPS[0] / BASIS_POINT);
            }
        }
        if ( fairSpread_ == Constants.NULL_REAL ) {
            // ditto
            if ( legBPS[1] != Constants.NULL_REAL && legBPS[1] != 0.0 ) {
                fairSpread_ = spread_ - NPV / (legBPS[1] / BASIS_POINT);
            }
        }
    }

    //
    // inner interfaces
    //

    public interface Arguments extends Swap.Arguments { /* marking interface */
    }

    public interface Results extends Swap.Results { /* marking interface */
    }

    //
    // inner classes
    //

    /** Arguments for simple swap calculation */
    public static class ArgumentsImpl extends Swap.ArgumentsImpl implements FixedVsFloatingSwap.Arguments {

        public VanillaSwap.Type type = VanillaSwap.Type.Receiver;
        public /*@Real*/ double nominal = Constants.NULL_REAL;

        public List</*@Real*/ Double > fixedNominals = new ArrayList<>();
        public List< Date > fixedResetDates = new ArrayList<>();
        public List< Date > fixedPayDates = new ArrayList<>();
        public List</*@Real*/ Double > floatingNominals = new ArrayList<>();
        public List</*@Time*/ Double > floatingAccrualTimes = new ArrayList<>();
        public List< Date > floatingResetDates = new ArrayList<>();
        public List< Date > floatingFixingDates = new ArrayList<>();
        public List< Date > floatingPayDates = new ArrayList<>();

        public List</*@Real*/ Double > fixedCoupons = new ArrayList<>();
        public List</*@Spread*/ Double > floatingSpreads = new ArrayList<>();
        /** The amounts of the floating coupons; {@link Constants#NULL_REAL} for one that cannot be calculated. */
        public List</*@Real*/ Double > floatingCoupons = new ArrayList<>();

        @Override
        public void validate() /* @ReadOnly */ {
            super.validate();
            QL.require(fixedNominals.size() == fixedPayDates.size(),
                    "number of fixed nominals different from number of fixed payment dates");
            QL.require(fixedResetDates.size() == fixedPayDates.size(),
                    "number of fixed start dates different from number of fixed payment dates");
            QL.require(fixedPayDates.size() == fixedCoupons.size(),
                    "number of fixed payment dates different from number of fixed coupon amounts");
            QL.require(floatingNominals.size() == floatingPayDates.size(),
                    "number of floating nominals different from number of floating payment dates");
            QL.require(floatingResetDates.size() == floatingPayDates.size(),
                    "number of floating start dates different from number of floating payment dates");
            QL.require(floatingFixingDates.size() == floatingPayDates.size(),
                    "number of floating fixing dates different from number of floating payment dates");
            QL.require(floatingAccrualTimes.size() == floatingPayDates.size(),
                    "number of floating accrual Times different from number of floating payment dates");
            QL.require(floatingSpreads.size() == floatingPayDates.size(),
                    "number of floating spreads different from number of floating payment dates");
            QL.require(floatingPayDates.size() == floatingCoupons.size(),
                    "number of floating payment dates different from number of floating coupon amounts");
        }
    }

    /** Results from simple swap calculation */
    public static class ResultsImpl extends Swap.ResultsImpl implements FixedVsFloatingSwap.Results {

        public /*@Rate*/ double fairRate = Constants.NULL_REAL;
        public /*@Spread*/ double fairSpread = Constants.NULL_REAL;

        @Override
        public void reset() {
            super.reset();
            fairRate = Constants.NULL_REAL;
            fairSpread = Constants.NULL_REAL;
        }
    }

    public abstract static class EngineImpl
            extends GenericEngine< FixedVsFloatingSwap.Arguments, FixedVsFloatingSwap.Results > {

        protected EngineImpl() {
            super(new ArgumentsImpl(), new ResultsImpl());
        }
    }
}
