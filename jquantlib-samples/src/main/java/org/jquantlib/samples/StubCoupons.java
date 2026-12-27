package org.jquantlib.samples;

import java.util.List;
import java.util.Locale;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.StubIborCoupon;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;

/** Forecast an 82-day Euribor coupon using the nearest tenor or interpolation. */
public final class StubCoupons implements Runnable {
    public record Payment(double fixing, double amount) {}
    public record Comparison(Payment closest, Payment interpolated) {}

    private static Euribor index(final Date today, final int months, final double rate) {
        return new Euribor(new Period(months, TimeUnit.Months),
                new Handle<>(new FlatForward(today, rate, new Actual365Fixed())));
    }

    private static Payment price(final List<IborIndex> indexes, final StubIndexSelection.Convention rule) {
        final Date start = new Date(30, Month.October, 2015);
        final Date end = new Date(20, Month.January, 2016);
        final var selection = new StubIndexSelection(rule, indexes);
        final var coupon = new StubIborCoupon(end, 100.0, start, end, 2, selection, 1.5, 0.001);
        coupon.setPricer(new BlackIborCouponPricer(new Handle<>(), BlackIborCouponPricer.TimingAdjustment.Black76,
                new Handle<>(new SimpleQuote(1.0)), true));
        return new Payment(coupon.indexFixing(), coupon.amount());
    }

    public static Comparison compute() {
        try (var saved = new SavedSettings()) {
            final Date today = new Date(16, Month.September, 2015);
            new Settings().setEvaluationDate(today);
            // Separate illustrative forecast curves for the two deposit tenors.
            final List<IborIndex> indexes = List.of(index(today, 2, 0.015), index(today, 3, 0.020));
            return new Comparison(price(indexes, StubIndexSelection.Convention.ClosestIndex),
                    price(indexes, StubIndexSelection.Convention.Interpolated));
        }
    }

    private static void print(final String label, final Payment payment) {
        System.out.printf(Locale.ROOT, "%-18s %9.6f%% %16.6f%n", label, 100 * payment.fixing(), payment.amount());
    }

    @Override
    public void run() {
        System.out.println("30 Oct 2015 to 20 Jan 2016. Pay 1.5 times Euribor plus 10 bp on EUR 100.");
        System.out.println("Tenor selection        Fixing    Payment (EUR)");
        final Comparison result = compute();
        print("Closest (3M)", result.closest());
        print("Blend (2M and 3M)", result.interpolated());
    }

    public static void main(final String[] args) {
        new StubCoupons().run();
    }
}
