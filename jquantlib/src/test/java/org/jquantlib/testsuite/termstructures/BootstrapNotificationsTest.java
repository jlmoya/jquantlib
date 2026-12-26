/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.ConvexMonotone;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.LocalBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.GlobalBootstrap;
import org.jquantlib.termstructures.yieldcurves.MultiCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeSeries;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Counts from QuantLib v1.44.1, termstructures/bootstrap_notifications_probe.cpp. */
public class BootstrapNotificationsTest {
    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/bootstrap/notifications");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date END = new Date(16, 9, 2019);
    private final SavedSettings saved = new SavedSettings();
    private final List<Runnable> restore = new ArrayList<>();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    private void isolate(final String name) {
        final IndexManager manager = IndexManager.getInstance();
        final TimeSeries<Double> old = manager.hasHistory(name) ? manager.getHistory(name) : null;
        manager.clearHistory(name);
        restore.add(() -> {
            if (old == null)
                manager.clearHistory(name);
            else
                manager.setHistory(name, old);
        });
    }

    @After
    public void tearDown() {
        restore.forEach(Runnable::run);
        saved.close();
    }

    private static Runnable move(final SimpleQuote quote) {
        return () -> quote.setValue(quote.value() * 1.01);
    }

    private static void tomorrow() {
        new Settings().setEvaluationDate(TODAY.add(1));
    }

    private static class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            ++count;
        }
    }

    @Test
    public void subscriptionsAreIndependentAfterRegistration() {
        final SimpleQuote first = new SimpleQuote(), second = new SimpleQuote();
        final RateHelper helper = new DepositRateHelper(0.01, new Euribor6M());
        first.addObserver(helper);
        first.addObserver(helper);
        final Counter before = new Counter(), after = new Counter();
        before.registerWithObservables(helper);
        before.registerWithObservables(helper);
        first.deleteObserver(helper);
        second.addObserver(helper);
        after.registerWithObservables(helper);
        assertEquals(List.of(before), first.getObservers());
        assertEquals(List.of(helper, after), second.getObservers());

        second.deleteObservers();
        before.registerWithObservables(helper);
        assertEquals(List.of(), second.getObservers());
    }

    private record Change(String name, Runnable action) {}

    private static void check(final String name, final Observable curve, final Runnable first, final Runnable all,
                              final Runnable use, final Change... changes) {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        assertEquals(expected.length(), changes.length);
        for (final Change change : changes) {
            final JSONArray counts = expected.getJSONArray(change.name());
            for (int i = 0; i < counts.length(); ++i) {
                new Settings().setEvaluationDate(TODAY);
                (i == 0 ? first : all).run();
                use.run();
                final Counter counter = new Counter();
                curve.addObserver(counter);
                change.action().run();
                curve.deleteObserver(counter);
                assertEquals(name + ", " + change.name() + (i == 0 ? ", first" : ", all"),
                        counts.getInt(i), counter.count);
            }
        }
    }

    private static RateHelper swap(final SimpleQuote quote, final int years, final Euribor6M index,
                                   final Handle<YieldTermStructure> discount) {
        return new SwapRateHelper(new Handle<>(quote), new Period(years, TimeUnit.Years), new Target(),
                Frequency.Annual, BusinessDayConvention.Unadjusted, new Thirty360(Thirty360.Convention.BondBasis),
                index, new Handle<>(), new Period(0, TimeUnit.Days), discount);
    }

    @Test public void iterative() { yieldCurve("iterative"); }
    @Test public void moving() { yieldCurve("iterative, moving"); }
    @Test public void local() { yieldCurve("local"); }
    @Test public void global() { yieldCurve("global"); }

    private void yieldCurve(final String name) {
        final SimpleQuote deposit = new SimpleQuote(0.01), first = new SimpleQuote(0.02), second = new SimpleQuote(0.025),
                extra = new SimpleQuote(0.03), rate = new SimpleQuote(0.015);
        final Actual365Fixed dc = new Actual365Fixed();
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(TODAY, new Handle<>(rate), dc));
        final Euribor6M index = new Euribor6M();
        isolate(index.name());
        final RateHelper[] helpers = {new DepositRateHelper(new Handle<>(deposit), index),
                swap(first, 2, index, discount), swap(second, 5, index, discount)};
        final PiecewiseYieldCurve<?, ?, ?> curve = switch (name) {
            case "iterative" -> new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class,
                    TODAY, helpers, dc);
            case "iterative, moving" -> new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class,
                    0, new Target(), helpers, dc);
            case "local" -> new PiecewiseYieldCurve<>(ForwardRate.class, ConvexMonotone.class, LocalBootstrap.class,
                    TODAY, helpers, dc);
            case "global" -> new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, GlobalBootstrap.class,
                    TODAY, helpers, dc, new GlobalBootstrap(PiecewiseYieldCurve.class, 1.0e-10, null, null, null,
                    List.of(swap(extra, 3, index, discount)), null, null));
            default -> throw new IllegalArgumentException(name);
        };
        check(name, curve, curve::forwardFirstNotificationOnly, curve::alwaysForwardNotifications,
                () -> curve.discount(END), new Change("deposit", move(deposit)), new Change("swap", move(second)),
                new Change("additional helper", move(extra)), new Change("discount", move(rate)),
                new Change("fixing", () -> index.addFixing(new Date(9, 9, 2015), 0.01, true)),
                new Change("evaluation date", BootstrapNotificationsTest::tomorrow),
                new Change("helper updates", helpers[2]::update), new Change("helper notifies", helpers[2]::notifyObservers));
    }

    @Test
    public void defaultCurve() {
        final SimpleQuote rate = new SimpleQuote(0.02), second = new SimpleQuote(0.015);
        final Actual365Fixed dc = new Actual365Fixed();
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(TODAY, new Handle<>(rate), dc));
        final List<SpreadCdsHelper> helpers = new ArrayList<>();
        for (final int years : new int[]{2, 5}) {
            helpers.add(new SpreadCdsHelper(new Handle<>(years == 2 ? new SimpleQuote(0.01) : second),
                    new Period(years, TimeUnit.Years), 0, new Target(), Frequency.Quarterly, BusinessDayConvention.Following,
                    DateGeneration.Rule.TwentiethIMM, new Actual360(), 0.4, discount));
        }
        final var curve = new PiecewiseDefaultCurve<>(PiecewiseDefaultCurve.Flavor.HAZARD_RATE,
                BackwardFlat.class, TODAY, helpers, dc);
        check("default", curve, curve::forwardFirstNotificationOnly, curve::alwaysForwardNotifications,
                () -> curve.survivalProbability(END), new Change("quote", move(second)), new Change("discount", move(rate)),
                new Change("evaluation date", BootstrapNotificationsTest::tomorrow),
                new Change("helper updates", helpers.get(1)::update), new Change("helper notifies", helpers.get(1)::notifyObservers));
    }

    @Test
    public void zeroInflation() {
        final SimpleQuote second = new SimpleQuote(0.015);
        final Actual365Fixed dc = new Actual365Fixed();
        final EUHICP index = new EUHICP();
        isolate(index.name());
        final Date base = new Date(1, 6, 2015), july = new Date(1, 7, 2015);
        index.addFixing(base, 100.0);
        index.addFixing(july, 100.1);
        final List<ZeroCouponInflationSwapHelper> helpers = new ArrayList<>();
        for (final int years : new int[]{2, 5}) {
            helpers.add(new ZeroCouponInflationSwapHelper(new Handle<>(years == 2 ? new SimpleQuote(0.01) : second),
                    new Period(3, TimeUnit.Months), TODAY.add(new Period(years, TimeUnit.Years)), new Target(),
                    BusinessDayConvention.Following, dc, index, CPI.InterpolationType.Flat));
        }
        final var curve = new PiecewiseZeroInflationCurve<>(Linear.class, TODAY, base, Frequency.Monthly, dc, helpers);
        check("zero inflation", curve, curve::forwardFirstNotificationOnly, curve::alwaysForwardNotifications,
                () -> curve.zeroRate(new Date(1, 6, 2018)),
                new Change("quote", move(second)), new Change("fixing", () -> index.addFixing(july, 100.1, true)),
                new Change("helper updates", helpers.get(1)::update), new Change("helper notifies", helpers.get(1)::notifyObservers));
    }

    @Test
    public void multiCurve() {
        final RelinkableHandle<YieldTermStructure> toForwarding = new RelinkableHandle<>(), toDiscount = new RelinkableHandle<>();
        final Euribor6M index = new Euribor6M(toForwarding);
        isolate(index.name());
        final SimpleQuote first = new SimpleQuote(0.02), second = new SimpleQuote(0.025), spread = new SimpleQuote(-0.01);
        final RateHelper[] helpers = {swap(first, 2, index, toDiscount), swap(second, 5, index, toDiscount)};
        final var forwarding = new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, GlobalBootstrap.class,
                TODAY, helpers, new Actual365Fixed(), new GlobalBootstrap(PiecewiseYieldCurve.class, 1.0e-10));
        final MultiCurve curves = new MultiCurve(1.0e-10);
        final Counter[] counters = {new Counter(), new Counter(), new Counter(), new Counter()};
        forwarding.addObserver(counters[0]);
        toForwarding.addObserver(counters[2]);
        toDiscount.addObserver(counters[3]);
        final JSONObject expected = (JSONObject) REFERENCE.getCase("multi curve").expectedRaw();
        class Steps {
            void step(final String name, final boolean solved, final Runnable action) {
                if (solved) {
                    new Settings().setEvaluationDate(TODAY);
                    forwarding.discount(END);
                    toDiscount.currentLink().discount(END);
                }
                for (final Counter counter : counters)
                    counter.count = 0;
                action.run();
                final JSONArray counts = expected.getJSONArray(name);
                for (int i = 0; i < counters.length; ++i)
                    assertEquals(name + ", counter " + i, counts.getInt(i), counters[i].count);
            }
        }
        final Steps steps = new Steps();
        steps.step("add the bootstrapped curve", false, () -> curves.addBootstrappedCurve(toForwarding, forwarding));
        final var discount = new ZeroSpreadedTermStructure(toForwarding, new Handle<>(spread));
        discount.addObserver(counters[1]);
        steps.step("add the other curve", false, () -> curves.addNonBootstrappedCurve(toDiscount, discount));
        steps.step("quote", true, move(first));
        steps.step("quote again", false, move(first));
        steps.step("spread", true, move(spread));
        steps.step("evaluation date", true, BootstrapNotificationsTest::tomorrow);
        steps.step("update", true, curves::update);
        steps.step("update again", false, curves::update);
        steps.step("forwarding curve updates", true, forwarding::update);
        steps.step("discount curve updates", true, discount::update);
        forwarding.alwaysForwardNotifications();
        steps.step("quote, all forwarded", true, move(second));
        steps.step("spread, all forwarded", true, move(spread));
        steps.step("fixing, all forwarded", true, () -> index.addFixing(new Date(9, 9, 2015), 0.01, true));
        steps.step("evaluation date, all forwarded", true, BootstrapNotificationsTest::tomorrow);
    }
}
