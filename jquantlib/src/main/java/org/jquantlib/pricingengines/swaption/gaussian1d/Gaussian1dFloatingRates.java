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
 Copyright (C) 2013 Peter Caspers
 Copyright (C) 2026 Kyrylo Protsenko

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/

package org.jquantlib.pricingengines.swaption.gaussian1d;

import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

/**
 * The rates of the floating coupons of a swap in a Gaussian one-factor model. An overnight coupon has the rate that is
 * compounded over its period, any other coupon that of its one fixing. The coupon decides, not the index: a coupon of
 * another kind on an overnight index has one fixing too.
 * <p>
 * C++ parity: gaussian1dswaptionengine.cpp:58-66 and 274-280, gaussian1dnonstandardswaptionengine.cpp:36-43 and 78-83
 * (v1.44.1).
 */
final class Gaussian1dFloatingRates {

    private final Gaussian1dModel model;
    private final IborIndex index;
    private final Handle< YieldTermStructure > forwardingCurve;
    /** null for the cash flows that are not overnight coupons */
    private final OvernightIndexedCoupon[] overnightCoupons;

    Gaussian1dFloatingRates(final Gaussian1dModel model, final Leg floatingLeg, final IborIndex index) {
        this.model = model;
        this.index = index;
        this.forwardingCurve = index.termStructure();
        this.overnightCoupons = new OvernightIndexedCoupon[floatingLeg.size()];
        for ( int i = 0; i < overnightCoupons.length; i++ ) {
            if ( floatingLeg.get(i) instanceof final OvernightIndexedCoupon coupon ) {
                overnightCoupons[i] = coupon;
            }
        }
    }

    /**
     * @param i      position in the leg
     * @param fixing the date of the fixing, for a coupon that has only one
     * @param expiry the date on which the rate is seen
     * @param y      state of the model on that date
     */
    double rate(final int i, final Date fixing, final Date expiry, final double y) {
        return overnightCoupons[i] != null ? model.compoundedRate(overnightCoupons[i], expiry, y, forwardingCurve)
                : model.forwardRate(fixing, expiry, y, index);
    }
}
