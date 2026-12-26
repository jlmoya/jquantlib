/*
 Copyright (C) 2026 Jose Moya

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
 Copyright (C) 2026 Kyrylo Protsenko

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.experimental.fx;

import org.jquantlib.QL;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.time.Date;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Floating-rate coupon of an FX-resetting leg. Its notional is that of the constant leg, converted at the FX rate of
 * the reset.
 * <p>
 * The amounts are those of the underlying coupon, rescaled to that notional. This keeps the accrual logic of the
 * underlying coupon, such as the partial compounding of an overnight coupon.
 * <p>
 * C++: {@code FxResetCoupon}, v1.44.1 {@code ql/experimental/fx/fxresetcashflows.{hpp,cpp}}.
 */
public class FxResetCoupon extends FloatingRateCoupon {

    private final FloatingRateCoupon underlying;
    private final double constantLegNotional;
    private final FxReset fxReset;
    private FxResetPricer fxResetPricer;

    public FxResetCoupon(final FloatingRateCoupon underlying, final double constantLegNotional,
            final FxReset fxReset) {
        super(underlying.date(), underlying.nominal(), underlying.accrualStartDate(), underlying.accrualEndDate(),
                underlying.fixingDays(), underlying.index(), underlying.gearing(), underlying.spread(),
                underlying.referencePeriodStart(), underlying.referencePeriodEnd(), underlying.dayCounter(),
                underlying.isInArrears(), underlying.exCouponDate(), underlying.fixingConvention());
        this.underlying = underlying;
        this.constantLegNotional = constantLegNotional;
        this.fxReset = fxReset;
        QL.require(underlying.nominal() != 0.0, "underlying coupon nominal cannot be zero");
        registerWith(underlying);
    }

    @Override
    public double nominal() {
        QL.require(fxResetPricer != null, "no FX reset pricer set; the coupon nominal is available only "
                + "after assigning an FX reset pricer");
        return constantLegNotional * fxResetPricer.fxRate(fxReset);
    }

    @Override
    public double amount() {
        calculate();
        return underlying.amount() * nominalScale();
    }

    @Override
    public double accruedAmount(final Date d) {
        calculate();
        return underlying.accruedAmount(d) * nominalScale();
    }

    private double nominalScale() {
        return nominal() / underlying.nominal();
    }

    @Override
    public Date fixingDate() {
        return underlying.fixingDate();
    }

    @Override
    public double indexFixing() {
        return underlying.indexFixing();
    }

    /** Forwarded to the underlying coupon, whose pricer gives the paid rate. */
    @Override
    public void setPricer(final FloatingRateCouponPricer pricer) {
        underlying.setPricer(pricer);
        super.setPricer(pricer);
    }

    public FloatingRateCoupon underlying() {
        return underlying;
    }

    public double constantLegNotional() {
        return constantLegNotional;
    }

    public FxReset fxReset() {
        return fxReset;
    }

    public Date fxResetDate() {
        return fxReset.fixingDate();
    }

    public Date fxResetValueDate() {
        return fxReset.valueDate();
    }

    /** null until one is set */
    public FxResetPricer fxResetPricer() {
        return fxResetPricer;
    }

    public void setFxResetPricer(final FxResetPricer pricer) {
        if ( fxResetPricer != null ) {
            unregisterWith(fxResetPricer);
        }
        fxResetPricer = pricer;
        if ( fxResetPricer != null ) {
            registerWith(fxResetPricer);
        }
        update();
    }

    @Override
    public void deepUpdate() {
        update();
        underlying.deepUpdate();
    }

    @Override
    protected void performCalculations() {
        rate_ = underlying.rate();
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< FxResetCoupon > v = (pv != null) ? pv.visitor(FxResetCoupon.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
