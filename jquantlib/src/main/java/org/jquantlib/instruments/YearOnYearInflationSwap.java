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
 Copyright (C) 2009 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.cashflow.*;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.time.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Year-on-year inflation-indexed swap.
 *
 * <p>Quoted as a fixed rate {@code K}. At start:
 * <pre>
 *   sum_{i=1..M} P_n(0,t_i) N K =
 *   sum_{i=1..M} P_n(0,t_i) N (I(t_i)/I(t_{i-1}) - 1)
 * </pre>
 * where {@code t_M} is the maturity time, {@code P_n(0,t)} is the nominal discount factor at time {@code t}, {@code N}
 * is the notional and {@code I(t)} is the inflation index value at time {@code t}.
 *
 * <p>Mirrors C++ v1.42.1 {@code QuantLib::YearOnYearInflationSwap}
 * ({@code ql/instruments/yearonyearinflationswap.{hpp,cpp}}).
 *
 * <p>Type {@code Payer} / {@code Receiver} refers to the YoY (inflation) leg
 * — same convention as {@link ZeroCouponInflationSwap}.
 *
 * <p>The Java port omits the C++ {@code arguments}/{@code results} subclass
 * mechanism: the swap prices through {@link Swap.ResultsImpl} (NPV + legNPV/legBPS) returned by the standard
 * {@code DiscountingSwapEngine}, with {@code fairRate} computed from the engine's results inline (mirrors the C++
 * {@code fetchResults} fallback path when the engine is a generic Swap engine).
 *
 * @author JQuantLib migration team (Phase 2q B)
 */
public class YearOnYearInflationSwap extends Swap {

    //
    // public inner enums
    //

    private final Type type;

    //
    // private final fields
    //
    private final double nominal;
    private final Schedule fixedSchedule;
    private final double fixedRate;
    private final DayCounter fixedDayCount;
    private final Schedule yoySchedule;
    private final YoYInflationIndex yoyIndex;
    private final Period observationLag;
    private final CPI.InterpolationType interpolation;
    private final double spread;
    private final DayCounter yoyDayCount;
    private final Calendar paymentCalendar;
    private final BusinessDayConvention paymentConvention;

    // results
    private double fairRate;
    private double fairSpread;

    /**
     * Default-overload constructor — uses {@link BusinessDayConvention#ModifiedFollowing}.
     */
    public YearOnYearInflationSwap(final Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule yoySchedule,
            final YoYInflationIndex yoyIndex, final Period observationLag, final CPI.InterpolationType interpolation,
            final double spread, final DayCounter yoyDayCount, final Calendar paymentCalendar) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, yoySchedule, yoyIndex, observationLag,
                interpolation, spread, yoyDayCount, paymentCalendar, BusinessDayConvention.ModifiedFollowing);
    }

    //
    // public constructors
    //

    public YearOnYearInflationSwap(final Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDayCount, final Schedule yoySchedule,
            final YoYInflationIndex yoyIndex, final Period observationLag, final CPI.InterpolationType interpolation,
            final double spread, final DayCounter yoyDayCount, final Calendar paymentCalendar,
            final BusinessDayConvention paymentConvention) {
        super(2);
        this.type = type;
        this.nominal = nominal;
        this.fixedSchedule = fixedSchedule;
        this.fixedRate = fixedRate;
        this.fixedDayCount = fixedDayCount;
        this.yoySchedule = yoySchedule;
        this.yoyIndex = yoyIndex;
        this.observationLag = observationLag;
        this.interpolation = interpolation;
        this.spread = spread;
        this.yoyDayCount = yoyDayCount;
        this.paymentCalendar = paymentCalendar;
        this.paymentConvention = paymentConvention;

        // Fixed leg uses simple compounding by default (matches C++ default
        // FixedRateLeg behavior). Note FixedRateLeg in JQuantLib is built via
        // .Leg() rather than C++ implicit operator Leg().
        final Leg fixedLeg = new FixedRateLeg(fixedSchedule, fixedDayCount).withNotionals(nominal)
                .withCouponRates(fixedRate).withPaymentAdjustment(paymentConvention).Leg();

        final Leg yoyLeg = new YoYInflationLeg(yoySchedule, paymentCalendar, yoyIndex, observationLag, interpolation)
                .withNotionals(nominal).withPaymentDayCounter(yoyDayCount).withPaymentAdjustment(paymentConvention)
                .withSpreads(spread).leg();

        // Register coupons as observers (matches C++ registerWith loop).
        for ( final CashFlow cf : yoyLeg ) {
            cf.addObserver(this);
        }

        legs.add(fixedLeg);
        legs.add(yoyLeg);

        switch ( type ) {
        case Payer:
            this.payer[0] = -1.0;
            this.payer[1] = +1.0;
            break;
        case Receiver:
            this.payer[0] = +1.0;
            this.payer[1] = -1.0;
            break;
        default:
            throw new LibraryException("unknown YoY-inflation-swap type");
        }
    }

    /**
     * Build a default 1-year-tenor schedule using the package convention — convenience helper used by both
     * {@link YearOnYearInflationSwapHelper} and tests when both legs share a single backwards-rolled annual schedule.
     *
     * <p>Mirrors the C++ helper {@code initializeDates()} exactly:
     * {@code MakeSchedule().from(start).to(end).withTenor(1Y)
     * .withConvention(Unadjusted).withCalendar(cal).backwards()} — the termination-date convention defaults to the main
     * convention (Unadjusted), NOT to {@code paymentConvention}. Payment-date adjustment (per
     * {@code paymentConvention}) is applied later by the coupon-leg builder.
     *
     * @param startDate  effective date
     * @param endDate    termination date (kept Unadjusted)
     * @param calendar   calendar used for payment-date arithmetic
     * @param convention payment convention — accepted for back-compat but ignored; schedule uses Unadjusted everywhere
     *                   to match the C++ helper
     */
    public static Schedule makeDefaultSchedule(final Date startDate, final Date endDate, final Calendar calendar,
            final BusinessDayConvention convention) {
        return new org.jquantlib.time.MakeSchedule(startDate, endDate, new Period(1, TimeUnit.Years), calendar,
                org.jquantlib.time.BusinessDayConvention.Unadjusted).withTerminationDateConvention(
                org.jquantlib.time.BusinessDayConvention.Unadjusted).backwards().schedule();
    }

    //
    // inspectors
    //

    public Type type() {
        return type;
    }

    public double nominal() {
        return nominal;
    }

    public Schedule fixedSchedule() {
        return fixedSchedule;
    }

    public double fixedRate() {
        return fixedRate;
    }

    public DayCounter fixedDayCount() {
        return fixedDayCount;
    }

    public Schedule yoySchedule() {
        return yoySchedule;
    }

    public YoYInflationIndex yoyInflationIndex() {
        return yoyIndex;
    }

    public Period observationLag() {
        return observationLag;
    }

    public CPI.InterpolationType interpolation() {
        return interpolation;
    }

    public double spread() {
        return spread;
    }

    public DayCounter yoyDayCount() {
        return yoyDayCount;
    }

    public Calendar paymentCalendar() {
        return paymentCalendar;
    }

    public BusinessDayConvention paymentConvention() {
        return paymentConvention;
    }

    public final Leg fixedLeg() {
        return legs.get(0);
    }

    public final Leg yoyLeg() {
        return legs.get(1);
    }

    //
    // result accessors — TIGHT closed-form fallbacks (mirror C++ fetchResults)
    //

    public double fixedLegNPV() {
        calculate();
        QL.require(legNPV[0] != Constants.NULL_REAL, "result not available");
        return legNPV[0];
    }

    public double yoyLegNPV() {
        calculate();
        QL.require(legNPV[1] != Constants.NULL_REAL, "result not available");
        return legNPV[1];
    }

    public double fairRate() {
        calculate();
        QL.require(fairRate != Constants.NULL_REAL, "result not available");
        return fairRate;
    }

    public double fairSpread() {
        calculate();
        QL.require(fairSpread != Constants.NULL_REAL, "result not available");
        return fairSpread;
    }

    //
    // The fixed-leg coupons & yoy-leg coupons can be examined directly via
    // fixedLeg() / yoyLeg().
    //

    @Override
    protected void setupExpired() {
        super.setupExpired();
        fairRate = Constants.NULL_REAL;
        fairSpread = Constants.NULL_REAL;
    }

    @Override
    public void setupArguments(final PricingEngine.Arguments args) /* @ReadOnly */ {
        super.setupArguments(args);
        if ( !(args instanceof final YearOnYearInflationSwap.ArgumentsImpl a) ) {
            return; // it's a swap engine...
        }

        a.type = type;
        a.nominal = nominal;

        a.fixedResetDates = new ArrayList<>();
        a.fixedPayDates = new ArrayList<>();
        a.fixedCoupons = new ArrayList<>();
        for ( final CashFlow cashFlow : fixedLeg() ) {
            final FixedRateCoupon coupon = (FixedRateCoupon) cashFlow;
            a.fixedPayDates.add(coupon.date());
            a.fixedResetDates.add(coupon.accrualStartDate());
            a.fixedCoupons.add(coupon.amount());
        }

        a.yoyResetDates = new ArrayList<>();
        a.yoyPayDates = new ArrayList<>();
        a.yoyFixingDates = new ArrayList<>();
        a.yoyAccrualTimes = new ArrayList<>();
        a.yoySpreads = new ArrayList<>();
        a.yoyCoupons = new ArrayList<>();
        for ( final CashFlow cashFlow : yoyLeg() ) {
            final YoYInflationCoupon coupon = (YoYInflationCoupon) cashFlow;
            a.yoyResetDates.add(coupon.accrualStartDate());
            a.yoyPayDates.add(coupon.date());
            a.yoyFixingDates.add(coupon.fixingDate());
            a.yoyAccrualTimes.add(coupon.accrualPeriod());
            a.yoySpreads.add(coupon.spread());
            double amount;
            try {
                amount = coupon.amount();
            } catch ( final LibraryException e ) {
                amount = Constants.NULL_REAL;
            }
            a.yoyCoupons.add(amount);
        }
    }

    @Override
    public void fetchResults(final PricingEngine.Results r) {
        final double basisPoint = 1.0e-4;
        super.fetchResults(r);
        if ( r instanceof final YearOnYearInflationSwap.ResultsImpl results ) {
            fairRate = results.fairRate;
            fairSpread = results.fairSpread;
        } else { // it's a swap engine...
            fairRate = Constants.NULL_REAL;
            fairSpread = Constants.NULL_REAL;
        }
        if ( fairRate == Constants.NULL_REAL && legBPS[0] != Constants.NULL_REAL && legBPS[0] != 0.0 ) {
            fairRate = fixedRate - NPV / (legBPS[0] / basisPoint);
        }
        if ( fairSpread == Constants.NULL_REAL && legBPS[1] != Constants.NULL_REAL && legBPS[1] != 0.0 ) {
            fairSpread = spread - NPV / (legBPS[1] / basisPoint);
        }
    }

    /**
     * Convenience: list all fixed-leg coupons. Returns a list view; mutation of the list does not affect the underlying
     * leg.
     */
    public List< FixedRateCoupon > fixedCoupons() {
        final List< FixedRateCoupon > out = new ArrayList<>();
        for ( final CashFlow cf : fixedLeg() ) {
            if ( cf instanceof FixedRateCoupon )
                out.add((FixedRateCoupon) cf);
        }
        return out;
    }

    /**
     * Convenience: list all YoY-leg coupons. Returns a list view; mutation of the list does not affect the underlying
     * leg.
     */
    public List< YoYInflationCoupon > yoyCoupons() {
        final List< YoYInflationCoupon > out = new ArrayList<>();
        for ( final CashFlow cf : yoyLeg() ) {
            if ( cf instanceof YoYInflationCoupon )
                out.add((YoYInflationCoupon) cf);
        }
        return out;
    }

    /** Payer/Receiver type. Same shape as {@link ZeroCouponInflationSwap.Type}. */
    public enum Type {
        Receiver(-1), Payer(1);

        private final int value;

        Type(final int value) {
            this.value = value;
        }

        public static Type valueOf(final int v) {
            return switch (v) {
                case -1 -> Receiver;
                case 1 -> Payer;
                default -> throw new LibraryException("value must be -1 (Receiver) or 1 (Payer)");
            };
        }

        public int toInteger() {
            return value;
        }
    }

    public interface Arguments extends Swap.Arguments { /* marking interface */
    }

    public interface Results extends Swap.Results { /* marking interface */
    }

    /** What the swap gives to its engine. */
    public static class ArgumentsImpl extends Swap.ArgumentsImpl implements YearOnYearInflationSwap.Arguments {

        public Type type = Type.Receiver;
        public double nominal = Constants.NULL_REAL;

        public List< Date > fixedResetDates = new ArrayList<>();
        public List< Date > fixedPayDates = new ArrayList<>();
        public List< Double > yoyAccrualTimes = new ArrayList<>();
        public List< Date > yoyResetDates = new ArrayList<>();
        public List< Date > yoyFixingDates = new ArrayList<>();
        public List< Date > yoyPayDates = new ArrayList<>();

        public List< Double > fixedCoupons = new ArrayList<>();
        public List< Double > yoySpreads = new ArrayList<>();
        public List< Double > yoyCoupons = new ArrayList<>();

        @Override
        public void validate() /* @ReadOnly */ {
            super.validate();
            QL.require(nominal != Constants.NULL_REAL, "nominal null or not set");
            QL.require(fixedResetDates.size() == fixedPayDates.size(),
                    "number of fixed start dates different from number of fixed payment dates");
            QL.require(fixedPayDates.size() == fixedCoupons.size(),
                    "number of fixed payment dates different from number of fixed coupon amounts");
            QL.require(yoyResetDates.size() == yoyPayDates.size(),
                    "number of yoy start dates different from number of yoy payment dates");
            QL.require(yoyFixingDates.size() == yoyPayDates.size(),
                    "number of yoy fixing dates different from number of yoy payment dates");
            QL.require(yoyAccrualTimes.size() == yoyPayDates.size(),
                    "number of yoy accrual Times different from number of yoy payment dates");
            QL.require(yoySpreads.size() == yoyPayDates.size(),
                    "number of yoy spreads different from number of yoy payment dates");
            QL.require(yoyPayDates.size() == yoyCoupons.size(),
                    "number of yoy payment dates different from number of yoy coupon amounts");
        }
    }

    /** What the swap reads from its engine; an engine may leave the fair rate and spread to the swap. */
    public static class ResultsImpl extends Swap.ResultsImpl implements YearOnYearInflationSwap.Results {

        public double fairRate = Constants.NULL_REAL;
        public double fairSpread = Constants.NULL_REAL;

        @Override
        public void reset() {
            super.reset();
            fairRate = Constants.NULL_REAL;
            fairSpread = Constants.NULL_REAL;
        }
    }

    public abstract static class Engine
            extends GenericEngine< YearOnYearInflationSwap.Arguments, YearOnYearInflationSwap.Results > {

        protected Engine() {
            super(new ArgumentsImpl(), new ResultsImpl());
        }
    }
}
