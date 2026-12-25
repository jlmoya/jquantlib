/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2004, 2007 StatPro Italia srl
 Copyright (C) 2022 Ralf Konrad Eckel

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.swap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.DiscretizedAsset;
import org.jquantlib.instruments.DiscretizedDiscountBond;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.time.Date;

/**
 * Discretized swap for tree-based pricing engines. Mirrors {@code ql/pricingengines/swap/discretizedswap.{hpp,cpp}}.
 */
public class DiscretizedSwap extends DiscretizedAsset {

    /** Whether a coupon is added before or after an exercise at its reset time. */
    public enum CouponAdjustment {
        pre, post
    }

    private final VanillaSwap.ArgumentsImpl arguments_;
    private final double[] fixedResetTimes_;
    private final double[] fixedPayTimes_;
    private final CouponAdjustment[] fixedCouponAdjustments_;
    private final boolean[] fixedResetTimeIsInPast_;
    private final double[] floatingResetTimes_;
    private final double[] floatingPayTimes_;
    private final CouponAdjustment[] floatingCouponAdjustments_;
    private final boolean[] floatingResetTimeIsInPast_;

    public DiscretizedSwap(final VanillaSwap.ArgumentsImpl args, final Date referenceDate,
            final DayCounter dayCounter) {
        this(args, referenceDate, dayCounter, allBefore(args.fixedPayDates.size()),
                allBefore(args.floatingPayDates.size()));
    }

    public DiscretizedSwap(final VanillaSwap.ArgumentsImpl args, final Date referenceDate,
            final DayCounter dayCounter, final CouponAdjustment[] fixedCouponAdjustments,
            final CouponAdjustment[] floatingCouponAdjustments) {
        super();
        QL.require(fixedCouponAdjustments.length == args.fixedPayDates.size(),
                "The fixed coupon adjustments must have the same size as the number of fixed coupons.");
        QL.require(floatingCouponAdjustments.length == args.floatingPayDates.size(),
                "The floating coupon adjustments must have the same size as the number of floating coupons.");
        this.arguments_ = args;
        this.fixedCouponAdjustments_ = fixedCouponAdjustments.clone();
        this.floatingCouponAdjustments_ = floatingCouponAdjustments.clone();
        this.fixedResetTimes_ = times(args.fixedResetDates, referenceDate, dayCounter);
        this.fixedPayTimes_ = times(args.fixedPayDates, referenceDate, dayCounter);
        this.fixedResetTimeIsInPast_ = resetsInPast(fixedResetTimes_, fixedPayTimes_, fixedCouponAdjustments_);
        this.floatingResetTimes_ = times(args.floatingResetDates, referenceDate, dayCounter);
        this.floatingPayTimes_ = times(args.floatingPayDates, referenceDate, dayCounter);
        this.floatingResetTimeIsInPast_ =
                resetsInPast(floatingResetTimes_, floatingPayTimes_, floatingCouponAdjustments_);
    }

    private static CouponAdjustment[] allBefore(final int n) {
        final CouponAdjustment[] result = new CouponAdjustment[n];
        Arrays.fill(result, CouponAdjustment.pre);
        return result;
    }

    private static double[] times(final List< Date > dates, final Date referenceDate, final DayCounter dayCounter) {
        return dates.stream().mapToDouble(d -> dayCounter.yearFraction(referenceDate, d)).toArray();
    }

    /** Coupons that are already fixed are paid after an exercise at their payment time. */
    private static boolean[] resetsInPast(final double[] resetTimes, final double[] payTimes,
            final CouponAdjustment[] adjustments) {
        // unset means no here, unlike elsewhere
        final boolean includeTodaysCashFlows = Boolean.TRUE.equals(new Settings().includeTodaysCashFlows());
        final boolean[] result = new boolean[resetTimes.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = resetTimes[i] < 0.0
                    && (payTimes[i] > 0.0 || includeTodaysCashFlows && payTimes[i] == 0.0);
            if (result[i]) {
                adjustments[i] = CouponAdjustment.post;
            }
        }
        return result;
    }

    @Override
    public void reset(final int size) {
        values_ = new Array(size).fill(0.0);
        adjustValues();
    }

    @Override
    public List</*@Time*/ Double> mandatoryTimes() {
        final List<Double> times = new ArrayList<>();
        for (final double t : fixedResetTimes_) {
            if (t >= 0.0) {
                times.add(t);
            }
        }
        for (final double t : fixedPayTimes_) {
            if (t >= 0.0) {
                times.add(t);
            }
        }
        for (final double t : floatingResetTimes_) {
            if (t >= 0.0) {
                times.add(t);
            }
        }
        for (final double t : floatingPayTimes_) {
            if (t >= 0.0) {
                times.add(t);
            }
        }
        return times;
    }

    @Override
    protected void preAdjustValuesImpl() {
        for (int i = 0; i < floatingResetTimes_.length; i++) {
            final double t = floatingResetTimes_[i];
            if (floatingCouponAdjustments_[i] == CouponAdjustment.pre && t >= 0.0
                    && isOnTime(t)) {
                addFloatingCoupon(i);
            }
        }
        for (int i = 0; i < fixedResetTimes_.length; i++) {
            final double t = fixedResetTimes_[i];
            if (fixedCouponAdjustments_[i] == CouponAdjustment.pre && t >= 0.0
                    && isOnTime(t)) {
                addFixedCoupon(i);
            }
        }
    }

    @Override
    protected void postAdjustValuesImpl() {
        for (int i = 0; i < floatingResetTimes_.length; i++) {
            final double t = floatingResetTimes_[i];
            if (floatingCouponAdjustments_[i] == CouponAdjustment.post && t >= 0.0
                    && isOnTime(t)) {
                addFloatingCoupon(i);
            }
        }
        for (int i = 0; i < fixedResetTimes_.length; i++) {
            final double t = fixedResetTimes_[i];
            if (fixedCouponAdjustments_[i] == CouponAdjustment.post && t >= 0.0
                    && isOnTime(t)) {
                addFixedCoupon(i);
            }
        }

        // Fixed coupons whose reset is in the past — accrue at pay time.
        for (int i = 0; i < fixedPayTimes_.length; i++) {
            final double t = fixedPayTimes_[i];
            if (fixedResetTimeIsInPast_[i] && isOnTime(t)) {
                final double coupon = arguments_.fixedCoupons.get(i);
                if (arguments_.type == VanillaSwap.Type.Payer) {
                    for (int j = 0; j < values_.size(); j++) {
                        values_.set(j, values_.get(j) - coupon);
                    }
                } else {
                    for (int j = 0; j < values_.size(); j++) {
                        values_.set(j, values_.get(j) + coupon);
                    }
                }
            }
        }

        // Same for floating payments whose rate is already fixed.
        for (int i = 0; i < floatingPayTimes_.length; i++) {
            final double t = floatingPayTimes_[i];
            if (floatingResetTimeIsInPast_[i] && isOnTime(t)) {
                final double coupon = arguments_.floatingCoupons.get(i);
                QL.require(coupon != Constants.NULL_REAL, "current floating coupon not given");
                if (arguments_.type == VanillaSwap.Type.Payer) {
                    for (int j = 0; j < values_.size(); j++) {
                        values_.set(j, values_.get(j) + coupon);
                    }
                } else {
                    for (int j = 0; j < values_.size(); j++) {
                        values_.set(j, values_.get(j) - coupon);
                    }
                }
            }
        }
    }

    private void addFixedCoupon(final int i) {
        final DiscretizedDiscountBond bond = new DiscretizedDiscountBond();
        bond.initialize(method(), fixedPayTimes_[i]);
        bond.rollback(time);

        final double fixedCoupon = arguments_.fixedCoupons.get(i);
        final Array bv = bond.values();
        if (arguments_.type == VanillaSwap.Type.Payer) {
            for (int j = 0; j < values_.size(); j++) {
                values_.set(j, values_.get(j) - fixedCoupon * bv.get(j));
            }
        } else {
            for (int j = 0; j < values_.size(); j++) {
                values_.set(j, values_.get(j) + fixedCoupon * bv.get(j));
            }
        }
    }

    private void addFloatingCoupon(final int i) {
        final DiscretizedDiscountBond bond = new DiscretizedDiscountBond();
        bond.initialize(method(), floatingPayTimes_[i]);
        bond.rollback(time);

        QL.require(arguments_.nominal != Constants.NULL_REAL, "non-constant nominals are not supported yet");
        final double nominal = arguments_.nominal;
        final double T = arguments_.floatingAccrualTimes.get(i);
        final double spread = arguments_.floatingSpreads.get(i);
        final double accruedSpread = nominal * T * spread;
        final Array bv = bond.values();
        if (arguments_.type == VanillaSwap.Type.Payer) {
            for (int j = 0; j < values_.size(); j++) {
                final double coupon = nominal * (1.0 - bv.get(j))
                        + accruedSpread * bv.get(j);
                values_.set(j, values_.get(j) + coupon);
            }
        } else {
            for (int j = 0; j < values_.size(); j++) {
                final double coupon = nominal * (1.0 - bv.get(j))
                        + accruedSpread * bv.get(j);
                values_.set(j, values_.get(j) - coupon);
            }
        }
    }
}
