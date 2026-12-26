/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.

 Copyright (C) 2023 Peter Caspers
 */

package org.jquantlib.instruments;

import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.util.Observable;

/**
 * Reduces the number of notifications that reach an instrument (ql/instruments/simplifynotificationgraph.hpp).
 *
 * <p>The instrument observes what its cash flows observe, and no longer the cash flows themselves. This is safe if
 * <ul>
 *   <li>the pricers of the coupons were set before, and are not changed afterwards;</li>
 *   <li>the cash flows only pass on the notifications of what they observe, as they usually do;</li>
 *   <li>the instrument keeps its cash flows, which is usual as well.</li>
 * </ul>
 *
 * <p>If {@code unregisterCoupons} is true, the cash flows moreover observe nothing any more. This can be done if they are
 * not asked for results directly, and if {@code deepUpdate()} of the instrument is called before a result is taken from
 * it; {@code isCalculated()} of the instrument tells whether the result can have changed.
 */
public final class SimplifyNotificationGraph {

    private SimplifyNotificationGraph() {
        // static methods only
    }

    public static void simplifyNotificationGraph(final Instrument instrument, final Leg leg,
            final boolean unregisterCoupons) {
        for ( final CashFlow coupon : leg ) {
            coupon.deleteObserver(instrument);
            for ( final Observable observable : coupon.observables() ) {
                observable.addObserver(instrument);
            }
            if ( unregisterCoupons ) {
                coupon.unregisterWithAll();
            }
        }
    }

    /** The cash flows go on observing. */
    public static void simplifyNotificationGraph(final Instrument instrument, final Leg leg) {
        simplifyNotificationGraph(instrument, leg, false);
    }

    public static void simplifyNotificationGraph(final Swap swap, final boolean unregisterCoupons) {
        for ( final Leg leg : swap.legs() ) {
            simplifyNotificationGraph(swap, leg, unregisterCoupons);
        }
    }

    /** The cash flows go on observing. */
    public static void simplifyNotificationGraph(final Swap swap) {
        simplifyNotificationGraph(swap, false);
    }

    public static void simplifyNotificationGraph(final Bond bond, final boolean unregisterCoupons) {
        simplifyNotificationGraph(bond, bond.cashflows(), unregisterCoupons);
    }

    /** The cash flows go on observing. */
    public static void simplifyNotificationGraph(final Bond bond) {
        simplifyNotificationGraph(bond, false);
    }
}
