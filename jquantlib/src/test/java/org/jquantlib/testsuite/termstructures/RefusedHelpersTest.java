package org.jquantlib.testsuite.termstructures;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIndexedFundingRateHelper;
import org.jquantlib.experimental.termstructures.OvernightOvernightBasisSwapRateHelper;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.Index;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.CPI;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.credit.UpfrontCdsHelper;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.junit.Test;

/**
 * C++ unregisters a rejected helper during stack unwinding (v1.44.1 observable.hpp:232-235).
 * The helper and its private index must be detached before the next date or quote notification.
 */
public class RefusedHelpersTest {

    private static final Date TODAY = new Date(15, Month.September, 2025);
    private static final Date TOO_EARLY = new Date(1, Month.January, 2025);

    private final Handle<Quote> none = new Handle<Quote>(new SimpleQuote(0.0));
    private final Calendar target = new Target();
    private final DayCounter act360 = new Actual360();
    private final BusinessDayConvention following = BusinessDayConvention.Following;
    private final Period years = new Period(5, TimeUnit.Years);

    private final Map<String, Observable> sources = new TreeMap<>();

    private Map<String, Consumer<Handle<Quote>>> refused(final Handle<YieldTermStructure> curve) {
        final Pillar.Choice custom = Pillar.Choice.CustomDate;
        final IborIndex euribor = new Euribor(new Period(6, TimeUnit.Months), curve);
        final OvernightIndex eonia = new Eonia(curve);
        final OvernightIndex sofr = new Sofr(curve);
        final UKRPI uk = new UKRPI();
        final YoYInflationIndex yoy = new YoYInflationIndex(uk);
        final Handle<YieldTermStructure> discount = new Handle<>();
        sources.put("date", new Settings().evaluationDate());
        sources.put("curve", curve);
        sources.put("discount", discount);
        sources.put("spread", none);
        for (final Index index : List.of(euribor, eonia, sofr, uk, yoy)) {
            sources.put(index.name(), index);
            sources.put(index.name() + " history", IndexManager.getInstance().notifier(index.name()));
        }
        final Period lag = new Period(3, TimeUnit.Months);
        final Date maturity = new Date(15, Month.September, 2030);
        final Map<String, Consumer<Handle<Quote>>> r = new TreeMap<>();
        // A standard CDS tenor must be a multiple of three months.
        final Period oneMonth = new Period(1, TimeUnit.Months);
        r.put("spread CDS", rate -> new SpreadCdsHelper(rate, oneMonth, 0, target, Frequency.Quarterly, following,
                DateGeneration.Rule.CDS2015, act360, 0.4, curve));
        r.put("upfront CDS", rate -> new UpfrontCdsHelper(rate, 0.01, oneMonth, 0, target, Frequency.Quarterly, following,
                DateGeneration.Rule.CDS2015, act360, 0.4, curve));
        r.put("swap", rate -> new SwapRateHelper(rate, years, target, Frequency.Annual, following, act360, euribor, none,
                new Period(0, TimeUnit.Days), discount, null, custom, TOO_EARLY, false, null, following, null));
        r.put("overnight indexed swap", rate -> new OISRateHelper(2, years, rate, eonia, discount, false, 0,
                following, Frequency.Annual, target, new Period(0, TimeUnit.Days), none, custom, TOO_EARLY,
                RateAveraging.Type.Compound));
        r.put("forward rate agreement", rate -> new FraRateHelper(rate, 3, euribor, custom, TOO_EARLY, true));
        r.put("zero-coupon inflation swap", rate -> new ZeroCouponInflationSwapHelper(rate, lag, maturity, target, following, act360,
                uk, CPI.InterpolationType.Linear, custom, TOO_EARLY));
        r.put("year-on-year inflation swap", rate -> new YearOnYearInflationSwapHelper(rate, lag, maturity, target, following, act360,
                yoy, CPI.InterpolationType.Linear, curve, custom, TOO_EARLY));
        r.put("overnight indexed funding", rate -> new OvernightIndexedFundingRateHelper(rate, years, 2, target, following, false,
                null, new Period(3, TimeUnit.Months), act360));
        r.put("Ibor against Ibor", rate -> new IborIborBasisSwapRateHelper(rate, years, 2, target, following, false, euribor, null,
                curve, true));
        r.put("overnight against Ibor", rate -> new OvernightIborBasisSwapRateHelper(rate, years, 2, target, following, false, eonia,
                null));
        r.put("overnight against overnight", rate -> new OvernightOvernightBasisSwapRateHelper(rate, years, 2, target, following,
                false, eonia, null));
        r.put("cross-currency basis", rate -> new ConstNotionalCrossCurrencyBasisSwapRateHelper(rate, years, 2, target, following,
                false, eonia, sofr, curve, true, true));
        r.put("cross-currency basis, marked to market", rate -> new MtMCrossCurrencyBasisSwapRateHelper(rate, years, 2, target,
                following, false, eonia, sofr, curve, true, true, true));
        r.put("cross-currency swap", rate -> new ConstNotionalCrossCurrencySwapRateHelper(rate, years, 2, target, following, false,
                Frequency.Annual, act360, null, curve, true));
        return r;
    }

    private static String pillarError(final String pillar, final String earliest) {
        return "pillar date (" + pillar + ") must be later than or equal to the instrument's earliest date ("
                + earliest + ")";
    }

    private static String refusal(final String name) {
        return switch (name) {
            case "spread CDS", "upfront CDS" -> "cdsMaturity expects a tenor that is a multiple of 3 months.";
            case "swap", "overnight indexed swap" -> pillarError("January 1st, 2025", "September 17th, 2025");
            case "forward rate agreement" -> pillarError("January 1st, 2025", "December 17th, 2025");
            case "zero-coupon inflation swap", "year-on-year inflation swap" ->
                    pillarError("January 1st, 2025", "June 1st, 2030");
            case "overnight indexed funding" -> "null overnight index";
            case "Ibor against Ibor", "overnight against Ibor" -> "null other ibor index";
            case "overnight against overnight" -> "null other overnight index";
            case "cross-currency basis", "cross-currency basis, marked to market" ->
                    "Require payment frequency for overnight indices.";
            case "cross-currency swap" -> "floating index required";
            default -> throw new AssertionError(name);
        };
    }

    @Test
    public void theyDoNotReactToNotifications() {
        final Settings settings = new Settings();
        settings.setEvaluationDate(TODAY.clone());
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, new Actual365Fixed()));
        final List<String> failures = new ArrayList<>();
        final var cases = refused(curve);
        assertEquals(14, cases.size());
        for (final var helper : cases.entrySet()) {
            settings.setEvaluationDate(TODAY.clone());
            final SimpleQuote quote = new SimpleQuote(0.02);
            final Handle<Quote> rate = new Handle<Quote>(quote);
            final int[] updates = {0};
            final Observer live = () -> ++updates[0];
            settings.evaluationDate().addObserver(live);
            rate.addObserver(live);
            try {
                sources.put("quote", rate);
                final int quotes = rate.countObservers();
                final Map<String, List<Observer>> before = new TreeMap<>();
                sources.forEach((name, source) -> before.put(name, source.getObservers()));
                final String label = helper.getKey();
                final var error = assertThrows(label, LibraryException.class, () -> helper.getValue().accept(rate));
                assertEquals(label, refusal(label), error.getMessage());

                // Check immediately, before notification or fixture cleanup can mask a registration.
                if (rate.countObservers() != quotes) {
                    failures.add(label + " quote count " + rate.countObservers() + " expected " + quotes);
                }
                sources.forEach((name, source) -> {
                    final var after = source.getObservers();
                    if (!before.get(name).equals(after)) {
                        failures.add(label + " changed " + name + " observers " + after.stream()
                                .filter(o -> !before.get(name).contains(o)).map(o -> o.getClass().getSimpleName()).toList());
                    }
                });
                settings.setEvaluationDate(TODAY.add(1));
                assertEquals(helper.getKey(), 1, updates[0]);
                try {
                    quote.setValue(0.021);
                    assertEquals(helper.getKey(), 2, updates[0]);
                } catch (final RuntimeException e) {
                    failures.add(helper.getKey() + ": " + e.getMessage());
                }
            } finally {
                rate.deleteObserver(live);
                settings.evaluationDate().deleteObserver(live);
                // Only this case's constructor received the private rate. Exercise both notifications
                // before releasing any subscriptions left by the rejected helper.
                for (final Observer observer : rate.getObservers()) {
                    if (observer instanceof final BootstrapHelper<?> rejected) {
                        rejected.unregisterWithAll();
                    }
                }
            }
        }
        assertEquals("", String.join("\n", failures));
    }

    @Test
    public void liveHelperStillReportsAnInvalidRollAndRecovers() {
        final Settings settings = new Settings();
        settings.setEvaluationDate(TODAY.clone());
        final SimpleQuote quote = new SimpleQuote(0.02);
        final Date pillar = new Date(18, Month.December, 2025);
        final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(TODAY, 0.02, new Actual365Fixed()));
        final FraRateHelper helper = new FraRateHelper(new Handle<>(quote), 3,
                new Euribor(new Period(6, TimeUnit.Months), curve), Pillar.Choice.CustomDate, pillar, true);
        final int[] updates = {0};
        final Observer live = () -> ++updates[0];
        helper.addObserver(live);
        try {
            assertEquals(pillar.sub(1), helper.earliestDate());
            settings.setEvaluationDate(TODAY.add(1));
            assertEquals(pillar, helper.earliestDate());
            assertEquals(2, updates[0]); // date and cloned index
            quote.setValue(0.021);
            assertEquals(0.021, helper.quote().currentLink().value(), 0.0);
            assertEquals(3, updates[0]);
            final var error = assertThrows(LibraryException.class, () -> settings.setEvaluationDate(TODAY.add(2)));
            assertEquals("could not notify one or more observers: "
                    + pillarError("December 18th, 2025", "December 19th, 2025"), error.getMessage());
            settings.setEvaluationDate(TODAY.clone());
            assertEquals(pillar.sub(1), helper.earliestDate());
            assertEquals(6, updates[0]);
        } finally {
            helper.deleteObserver(live);
            helper.unregisterWithAll();
        }
    }
}
