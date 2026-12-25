package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.experimental.coupons.CappedFlooredCmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCoupon;
import org.jquantlib.experimental.coupons.CmsSpreadCouponPricer;
import org.jquantlib.experimental.coupons.DigitalCmsSpreadCoupon;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives the coupons of a leg their pricer, and refuses a pricer of the wrong kind. Port of the anonymous class
 * {@code PricerSetter} of {@code ql/cashflows/couponpricer.cpp}.
 *
 * @author Richard Gomes
 */
public class PricerSetter implements PolymorphicVisitor {

    private final FloatingRateCouponPricer pricer;

    public PricerSetter(final FloatingRateCouponPricer pricer) {
        this.pricer = pricer;
    }

    //
    // static public methods
    //

    static public void setCouponPricer(final Leg leg, final FloatingRateCouponPricer pricer) {
        final PricerSetter setter = new PricerSetter(pricer);
        for ( int i = 0; i < leg.size(); i++ ) {
            leg.get(i).accept(setter);
        }
    }

    /**
     * Gives the pricer to the inflation coupons of the leg.
     */
    static public void setCouponPricer(final Leg leg, final InflationCouponPricer pricer) {
        for ( final CashFlow flow : leg ) {
            if ( flow instanceof final InflationCoupon coupon ) {
                coupon.setPricer(pricer);
            }
        }
    }

    /**
     * One pricer for each cash flow; the last one serves the remaining cash flows.
     */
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

    /**
     * Gives each cash flow the first pricer that it takes. A cash flow that takes none stays as it is.
     */
    static public void setCouponPricers(final Leg leg, final FloatingRateCouponPricer p1,
            final FloatingRateCouponPricer p2, final FloatingRateCouponPricer... others) {
        final List< PricerSetter > setters = new ArrayList<>(List.of(new PricerSetter(p1),
                new PricerSetter(p2)));
        for ( final FloatingRateCouponPricer p : others ) {
            setters.add(new PricerSetter(p));
        }
        for ( int i = 0; i < leg.size(); i++ ) {
            for ( final PricerSetter setter : setters ) {
                try {
                    leg.get(i).accept(setter);
                    break;
                } catch ( final LibraryException e ) {
                    // not this one
                }
            }
        }
    }

    //
    // implements PolymorphicVisitor
    //

    /**
     * One visitor for all cash flows: {@link #set} looks at the class, from the derived to the base classes.
     */
    @Override
    @SuppressWarnings("unchecked") // only cash flows accept this visitor
    public < T > Visitor< T > visitor(final Class< ? extends T > klass) {
        return element -> set((CashFlow) element);
    }

    //
    // private methods
    //

    private void set(final CashFlow cashFlow) {
        switch (cashFlow) {
            case final OvernightIndexedCoupon c -> set(c);
            case final CappedFlooredOvernightIndexedCoupon c -> set(c);
            case final IborCoupon c -> set(c, IborCouponPricer.class, "Ibor coupon");
            case final CappedFlooredIborCoupon c -> set(c, IborCouponPricer.class, "Ibor coupon");
            case final DigitalIborCoupon c -> set(c, IborCouponPricer.class, "Ibor coupon");
            case final CmsCoupon c -> set(c, CmsCouponPricer.class, "CMS coupon");
            case final CappedFlooredCmsCoupon c -> set(c, CmsCouponPricer.class, "CMS coupon");
            case final DigitalCmsCoupon c -> set(c, CmsCouponPricer.class, "CMS coupon");
            case final CmsSpreadCoupon c -> set(c, CmsSpreadCouponPricer.class, "CMS spread coupon");
            case final CappedFlooredCmsSpreadCoupon c -> set(c, CmsSpreadCouponPricer.class, "CMS spread coupon");
            case final DigitalCmsSpreadCoupon c -> set(c, CmsSpreadCouponPricer.class, "CMS spread coupon");
            case final RangeAccrualFloatersCoupon c -> set(c, RangeAccrualPricer.class, "range-accrual coupon");
            case final MultipleResetsCoupon c -> set(c, MultipleResetsPricer.class, "multiple-resets coupon");
            case final CappedFlooredCoupon c -> set(c);
            case final FloatingRateCoupon c -> c.setPricer(pricer);
            default -> {
                // nothing to do
            }
        }
    }

    private void set(final FloatingRateCoupon c, final Class< ? extends FloatingRateCouponPricer > expected,
            final String kind) {
        QL.require(expected.isInstance(pricer), "pricer not compatible with " + kind);
        c.setPricer(pricer);
    }

    private void set(final CappedFlooredCoupon c) {
        // directly constructed, so the underlying tells the kind of pricer
        switch (c.underlying()) {
            case final IborCoupon u -> set(c, IborCouponPricer.class, "Ibor Coupon");
            case final CmsCoupon u -> set(c, CmsCouponPricer.class, "CMS Coupon");
            case final CmsSpreadCoupon u -> set(c, CmsSpreadCouponPricer.class, "CMS spread Coupon");
            default -> c.setPricer(pricer);
        }
    }

    private void set(final OvernightIndexedCoupon c) {
        if ( c.averagingMethod() == RateAveraging.Type.Compound ) {
            set(c, CompoundingOvernightIndexedCouponPricer.class, "overnight indexed coupon");
        } else {
            set(c, ArithmeticAveragedOvernightIndexedCouponPricer.class,
                    "arithmetic averaged overnight indexed coupon");
        }
    }

    private void set(final CappedFlooredOvernightIndexedCoupon c) {
        final String kind = "capped-floored overnight indexed coupon";
        QL.require(pricer instanceof OvernightIndexedCouponPricer, "pricer not compatible with " + kind);
        if ( c.averagingMethod() == RateAveraging.Type.Compound ) {
            set(c, CompoundingOvernightIndexedCouponPricer.class, kind);
        } else {
            set(c, ArithmeticAveragedOvernightIndexedCouponPricer.class, "arithmetic averaged " + kind);
        }
        set(c.underlying());
    }
}
