package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCouponPricer;
import org.jquantlib.experimental.coupons.DigitalCmsSpreadCoupon;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

import java.util.ArrayList;
import java.util.List;

/**
 * Sets a pricer on the coupons it can price, as the C++ {@code PricerSetter} does. Cash flows without a pricer are left
 * alone; a coupon that needs another kind of pricer is an error.
 *
 * @author Richard Gomes
 */
public class PricerSetter implements PolymorphicVisitor {

    private static final String IBOR = "Ibor coupon";
    private static final String CMS = "CMS coupon";
    private static final String CMS_SPREAD = "CMS spread coupon";

    private final FloatingRateCouponPricer pricer;

    public PricerSetter(final FloatingRateCouponPricer pricer) {
        this.pricer = pricer;
    }

    //
    // static public methods
    //

    static public void setCouponPricer(final Leg leg, final FloatingRateCouponPricer pricer) {
        final PricerSetter setter = new PricerSetter(pricer);
        for ( final CashFlow cashFlow : leg ) {
            cashFlow.accept(setter);
        }
    }

    static public void setCouponPricers(final Leg leg, final List< FloatingRateCouponPricer > pricers) {
        final int nCashFlows = leg.size();
        QL.require(nCashFlows > 0, "no cashflows");
        final int nPricers = pricers.size();
        QL.require(nCashFlows >= nPricers,
                "mismatch between leg size (" + nCashFlows + ") and number of pricers (" + nPricers + ")");
        for ( int i = 0; i < nCashFlows; i++ ) {
            leg.get(i).accept(new PricerSetter(pricers.get(Math.min(i, nPricers - 1))));
        }
    }

    static public void setCouponPricers(final Leg leg, final FloatingRateCouponPricer p1,
            final FloatingRateCouponPricer p2, final FloatingRateCouponPricer... others) {
        final List< FloatingRateCouponPricer > pricers = new ArrayList<>(List.of(p1, p2));
        pricers.addAll(List.of(others));
        for ( final CashFlow cashFlow : leg ) {
            for ( final FloatingRateCouponPricer pricer : pricers ) {
                try {
                    cashFlow.accept(new PricerSetter(pricer));
                    break;
                } catch ( final RuntimeException e ) {
                    // not for this coupon: try the next pricer
                }
            }
        }
    }

    //
    // implements PolymorphicVisitor
    //

    @Override
    @SuppressWarnings( "unchecked" ) // only cash flows accept this visitor
    public < T > Visitor< T > visitor(final Class< ? extends T > klass) {
        return (Visitor< T >) (Visitor< CashFlow >) this::visit;
    }

    private void visit(final CashFlow cashFlow) {
        switch ( cashFlow ) {
            case final CappedFlooredCoupon c -> setPricer(c, c.underlying());
            case final DigitalIborCoupon c -> setPricer(c, IborCouponPricer.class, IBOR);
            case final DigitalCmsCoupon c -> setPricer(c, CmsCouponPricer.class, CMS);
            case final DigitalCmsSpreadCoupon c -> setPricer(c, CmsSpreadCouponPricer.class, CMS_SPREAD);
            case final CappedFlooredOvernightIndexedCoupon c -> {
                setPricer(c, overnightPricer(c.averagingMethod()), "capped-floored overnight indexed coupon");
                c.underlying().accept(this);
            }
            case final OvernightIndexedCoupon c ->
                setPricer(c, overnightPricer(c.averagingMethod()), "overnight indexed coupon");
            case final RangeAccrualFloatersCoupon c ->
                setPricer(c, RangeAccrualPricer.class, "range-accrual coupon");
            case final MultipleResetsCoupon c -> setPricer(c, MultipleResetsPricer.class, "multiple-resets coupon");
            case final FloatingRateCoupon c -> setPricer(c, c);
            default -> {
                // no pricer to set
            }
        }
    }

    /** Set the pricer of {@code coupon} if it fits {@code priced}, which is the coupon itself or its underlying. */
    private void setPricer(final FloatingRateCoupon coupon, final FloatingRateCoupon priced) {
        switch ( priced ) {
            case final IborCoupon _ -> setPricer(coupon, IborCouponPricer.class, IBOR);
            case final CmsCoupon _ -> setPricer(coupon, CmsCouponPricer.class, CMS);
            case final CmsSpreadCoupon _ -> setPricer(coupon, CmsSpreadCouponPricer.class, CMS_SPREAD);
            default -> coupon.setPricer(pricer);
        }
    }

    private void setPricer(final FloatingRateCoupon coupon, final Class< ? extends FloatingRateCouponPricer > needed,
            final String what) {
        QL.require(needed.isInstance(pricer), "pricer not compatible with " + what);
        coupon.setPricer(pricer);
    }

    private static Class< ? extends OvernightIndexedCouponPricer > overnightPricer(final RateAveraging.Type averaging) {
        return averaging == RateAveraging.Type.Compound
                ? CompoundingOvernightIndexedCouponPricer.class
                : ArithmeticAveragedOvernightIndexedCouponPricer.class;
    }
}
