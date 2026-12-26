package org.jquantlib.testsuite.termstructures.yieldcurves;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.interpolations.factories.ConvexMonotone;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.LocalBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

/** What the local and the global bootstrap refuse, against {@code bootstrap_messages_probe.cpp}. */
@SuppressWarnings({"rawtypes", "unchecked"})
public class BootstrapMessagesReferenceTest {

    private final ReferenceReader reference = ReferenceReader.load("termstructures/yield/bootstrap_messages");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);

    public BootstrapMessagesReferenceTest() {
        new Settings().setEvaluationDate(today);
    }

    private static RateHelper deposit(final double rate, final int months) {
        final Quote quote = rate == 0.0 ? new SimpleQuote() : new SimpleQuote(rate);
        return new DepositRateHelper(new Handle<Quote>(quote), new Period(months, TimeUnit.Months), 2, new Target(),
                BusinessDayConvention.ModifiedFollowing, true, new Actual360());
    }

    private static RateHelper[] deposits(final RateHelper... helpers) {
        return helpers;
    }

    @Test
    public void local() {
        final JSONObject cpp = (JSONObject) reference.getCase("local").expectedRaw();
        local(cpp, "one instrument", 2, deposit(0.01, 3));
        local(cpp, "as many as the localisation", 3, deposit(0.01, 3), deposit(0.02, 6), deposit(0.02, 9));
        local(cpp, "same pillar", 2, deposit(0.01, 3), deposit(0.02, 6), deposit(0.03, 3));
        local(cpp, "no quote", 2, deposit(0.01, 3), deposit(0.02, 9), deposit(0.0, 6));
        check.assertNoDifference();
    }

    private void local(final JSONObject cpp, final String name, final int localisation, final RateHelper... helpers) {
        check.error(name, cpp.get(name), () -> new PiecewiseYieldCurve(ForwardRate.class, ConvexMonotone.class,
                LocalBootstrap.class, today, helpers, new Actual365Fixed(), new ConvexMonotone(),
                new LocalBootstrap(localisation)).discount(0.3));
    }

    @Test
    public void global() {
        final JSONObject cpp = (JSONObject) reference.getCase("global").expectedRaw();
        global(cpp, "weights", deposits(deposit(0.01, 3), deposit(0.02, 6)), List.of(), 1.0);
        global(cpp, "no instrument", deposits(), List.of());
        global(cpp, "no quote", deposits(deposit(0.01, 3), deposit(0.0, 6)), List.of());
        global(cpp, "no additional quote", deposits(deposit(0.01, 3), deposit(0.02, 6)), List.of(deposit(0.0, 9)));
        check.assertNoDifference();
    }

    private void global(final JSONObject cpp, final String name, final RateHelper[] helpers,
            final List<RateHelper> additional, final double... weights) {
        final GlobalBootstrap bootstrap = new GlobalBootstrap(PiecewiseYieldCurve.class, 1.0e-10, null, null,
                weights.length == 0 ? null : weights, additional, null, null);
        check.error(name, cpp.get(name), () -> new PiecewiseYieldCurve(Discount.class, LogLinear.class,
                GlobalBootstrap.class, today, helpers, new Actual365Fixed(), new LogLinear(), bootstrap)
                        .discount(0.3));
    }
}
