/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2004, 2007 StatPro Italia srl
 Copyright (C) 2021, 2022 Ralf Konrad Eckel

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.pricingengines.swaption;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.DiscretizedOption;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.swap.DiscretizedSwap;
import org.jquantlib.pricingengines.swap.DiscretizedSwap.CouponAdjustment;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

/**
 * Discretized swaption for tree-based pricing engines. Mirrors
 * {@code ql/pricingengines/swaption/discretizedswaption.{hpp,cpp}}.
 * <p>
 * Date adjustments can get the times of exercises and coupons out of step. Coupon dates within a week of an exercise
 * are therefore moved to it, which would otherwise be mispriced.
 */
public class DiscretizedSwaption extends DiscretizedOption {

    private final double lastPayment_;

    public DiscretizedSwaption(final Swaption.ArgumentsImpl args, final Date referenceDate,
            final DayCounter dayCounter) {
        this(args, SnappedSwap.of(args), referenceDate, dayCounter);
    }

    private DiscretizedSwaption(final Swaption.ArgumentsImpl args, final SnappedSwap swap, final Date referenceDate,
            final DayCounter dayCounter) {
        super(new DiscretizedSwap(swap.arguments, referenceDate, dayCounter, swap.fixedCouponAdjustments,
                swap.floatingCouponAdjustments), args.exercise.type(),
                new Array(args.exercise.dates().stream().mapToDouble(d -> dayCounter.yearFraction(referenceDate, d))
                        .toArray()));
        this.lastPayment_ = Math.max(dayCounter.yearFraction(referenceDate, swap.arguments.fixedPayDates.getLast()),
                dayCounter.yearFraction(referenceDate, swap.arguments.floatingPayDates.getLast()));
    }

    /** The swap built again on dates that agree with the exercise dates. */
    private record SnappedSwap(Swaption.ArgumentsImpl arguments, CouponAdjustment[] fixedCouponAdjustments,
            CouponAdjustment[] floatingCouponAdjustments) {

        private static SnappedSwap of(final Swaption.ArgumentsImpl args) {
            final FixedVsFloatingSwap swap = args.swap;
            final List< Date > fixedDates = dates(swap.fixedSchedule());
            final List< Date > floatDates = dates(swap.floatingSchedule());
            final CouponAdjustment[] fixedAdjustments = new CouponAdjustment[swap.fixedLeg().size()];
            final CouponAdjustment[] floatingAdjustments = new CouponAdjustment[swap.floatingLeg().size()];
            Arrays.fill(fixedAdjustments, CouponAdjustment.pre);
            Arrays.fill(floatingAdjustments, CouponAdjustment.pre);
            for ( final Date exerciseDate : args.exercise.dates() ) {
                snap(exerciseDate, fixedDates, fixedAdjustments);
                snap(exerciseDate, floatDates, floatingAdjustments);
            }
            final VanillaSwap snapped = new VanillaSwap(swap.type(), swap.nominal(), new Schedule(fixedDates),
                    swap.fixedRate(), swap.fixedDayCount(), new Schedule(floatDates), swap.iborIndex(),
                    swap.spread(), swap.floatingDayCount(), swap.paymentConvention());
            final Swaption.ArgumentsImpl arguments = new Swaption.ArgumentsImpl();
            new Swaption(snapped, args.exercise, args.settlementType, args.settlementMethod)
                    .setupArguments(arguments);
            return new SnappedSwap(arguments, fixedAdjustments, floatingAdjustments);
        }

        private static List< Date > dates(final Schedule schedule) {
            return schedule.dates().stream().collect(Collectors.toList());
        }

        /** Moves the dates but the last one. */
        private static void snap(final Date exerciseDate, final List< Date > dates,
                final CouponAdjustment[] adjustments) {
            for ( int j = 0; j < dates.size() - 1; j++ ) {
                final long daysBefore = exerciseDate.sub(dates.get(j));
                if ( daysBefore != 0 && Math.abs(daysBefore) <= 7 ) {
                    dates.set(j, exerciseDate);
                    if ( daysBefore > 0 ) {
                        adjustments[j] = CouponAdjustment.post;
                    }
                }
            }
        }
    }

    @Override
    public void reset(final int size) {
        underlying.initialize(method(), lastPayment_);
        super.reset(size);
    }
}
