/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.volatility;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.AbcdAtmVolCurve;
import org.jquantlib.experimental.volatility.BlackAtmVolCurve;
import org.jquantlib.experimental.volatility.BlackVolSurface;
import org.jquantlib.experimental.volatility.EquityFXVolSurface;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceCurve;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceSurface;
import org.jquantlib.experimental.volatility.InterestRateVolSurface;
import org.jquantlib.experimental.volatility.SabrVolSurface;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Volatility curves and surfaces on quotes: values, what an observer hears, and the errors of wrong visitors and wrong
 * input. Reference: {@code migration-harness/cpp/probes/experimental/volatility/quoted_volatilities_probe.cpp}.
 */
public class QuotedVolatilitiesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/volatility/quoted_volatilities");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final List<Period> ATM_TENORS = years(1, 2, 3, 5, 7, 10);

    private final ReferenceCheck check = new ReferenceCheck();
    private final Counter counter = new Counter();
    private final List<Handle<Quote>> atmVolatilities = handles(0.30, 0.28, 0.26, 0.24, 0.23, 0.22);

    private static final class Counter implements Observer {
        private int notified;

        @Override
        public void update() {
            notified++;
        }

        int since() {
            final int n = notified;
            notified = 0;
            return n;
        }
    }

    /** A visitor of exactly one class, as {@code AcyclicVisitor} with {@code Visitor<T>} in C++. */
    private static final class VisitorOf<V> implements PolymorphicVisitor, Visitor<V> {
        private final Class<V> visited;
        private boolean called;

        VisitorOf(final Class<V> visited) {
            this.visited = visited;
        }

        @Override
        public void visit(final V element) {
            called = true;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> Visitor<T> visitor(final Class<? extends T> element) {
            return element == visited ? (Visitor<T>) this : null;
        }
    }

    private static List<Period> years(final int... years) {
        final List<Period> tenors = new ArrayList<>();
        for (final int y : years) {
            tenors.add(new Period(y, TimeUnit.Years));
        }
        return tenors;
    }

    private static List<Handle<Quote>> handles(final double... values) {
        final List<Handle<Quote>> handles = new ArrayList<>();
        for (final double v : values) {
            handles.add(new Handle<Quote>(new SimpleQuote(v)));
        }
        return handles;
    }

    private static JSONObject cpp(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private AbcdAtmVolCurve abcdCurve(final List<Period> tenors, final Boolean... flags) {
        return new AbcdAtmVolCurve(0, new Target(), tenors, atmVolatilities, List.of(flags),
                BusinessDayConvention.Following, new Actual365Fixed());
    }

    private static final class AtmCurve extends BlackAtmVolCurve {
        AtmCurve() {
            super(0, new Target(), BusinessDayConvention.Following, new Actual360());
        }

        @Override
        public Date maxDate() {
            return referenceDate().add(new Period(10, TimeUnit.Years));
        }

        @Override
        public double minStrike() {
            return 0.0;
        }

        @Override
        public double maxStrike() {
            return 1.0;
        }

        @Override
        protected double atmVarianceImpl(final double t) {
            return atmVolImpl(t) * atmVolImpl(t) * t;
        }

        @Override
        protected double atmVolImpl(final double t) {
            return 0.3 - 0.01 * t;
        }
    }

    private static SabrVolSurface sabrSurface(final List<Double> spreads, final Handle<Quote> last1,
            final Handle<Quote> last2) {
        final Handle<YieldTermStructure> forwarding =
                new Handle<>(new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed()));
        final List<Handle<Quote>> first = handles(0.03, 0.01, 0.0, 0.01, 0.025);
        final List<Handle<Quote>> second = handles(0.025, 0.008, 0.0, 0.009, 0.02);
        first.set(4, last1);
        second.set(4, last2);
        return new SabrVolSurface(new Euribor6M(forwarding), new Handle<BlackAtmVolCurve>(new AtmCurve()), years(1, 2),
                spreads, List.of(first, second));
    }

    private static SabrVolSurface sabrSurface(final List<Double> spreads) {
        return sabrSurface(spreads, handles(0.02).get(0), handles(0.018).get(0));
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @Test
    public void varianceCurveFollowsQuotesAndLinks() {
        final JSONObject cpp = cpp("variance curve");
        final Date[] dates = {new Date(16, 3, 2016), new Date(16, 9, 2016), new Date(16, 9, 2017)};
        final SimpleQuote quote = new SimpleQuote(0.22);
        final RelinkableHandle<Quote> last = new RelinkableHandle<>(new SimpleQuote(0.25));
        final ExtendedBlackVarianceCurve curve = new ExtendedBlackVarianceCurve(TODAY.clone(), dates,
                List.of(handles(0.20).get(0), new Handle<Quote>(quote), last), new Actual365Fixed());
        curve.addObserver(counter);
        final JSONArray steps = cpp.getJSONArray("steps");
        variances(steps.getJSONObject(0), "at first", curve);
        // the curve must stay registered when the garbage collector runs
        System.gc();
        quote.setValue(0.24);
        variances(steps.getJSONObject(1), "new value", curve);
        last.linkTo(new SimpleQuote(0.3));
        variances(steps.getJSONObject(2), "new link", curve);
        check.value("minStrike", cpp.get("minStrike"), curve::minStrike);
        check.value("maxStrike", cpp.get("maxStrike"), curve::maxStrike);
        check.assertNoDifference();
    }

    private void variances(final JSONObject cpp, final String what, final ExtendedBlackVarianceCurve curve) {
        final double[] times = {0.25, 0.75, 1.5, 2.0};
        final double[] variances = new double[times.length];
        for (int i = 0; i < times.length; i++) {
            variances[i] = curve.blackVariance(times[i], 100.0);
        }
        check.values(what, cpp.get("variances"), () -> variances);
        check.same(what + ", notified", cpp.get("notified"), counter::since);
    }

    /**
     * Without a reference: C++ v1.43 cannot calculate this surface, its {@code setVariances} takes the volatilities
     * with a stride of one more than the number of dates and so reads behind the end.
     */
    @Test
    public void varianceSurfaceFollowsQuotesAndLinks() {
        final Date[] dates = {new Date(16, 9, 2016), new Date(16, 9, 2017)};
        final SimpleQuote quote = new SimpleQuote(0.2);
        final RelinkableHandle<Quote> last = new RelinkableHandle<>(new SimpleQuote(0.25));
        final List<Handle<Quote>> volatilities = handles(0.2, 0.22, 0.21, 0.23);
        volatilities.set(0, new Handle<Quote>(quote));
        volatilities.set(3, last);
        final ExtendedBlackVarianceSurface surface = new ExtendedBlackVarianceSurface(TODAY.clone(), new Target(),
                dates, new double[] {90.0, 110.0}, volatilities, new Actual365Fixed());
        surface.addObserver(counter);
        System.gc();
        final double t1 = 366.0 / 365.0;
        final double t2 = 731.0 / 365.0;
        quote.setValue(0.21);
        check.value("new value", 0.21 * 0.21 * t1, () -> surface.blackVariance(dates[0], 90.0));
        check.same("new value, notified", 1, counter::since);
        last.linkTo(new SimpleQuote(0.3));
        check.value("new link", 0.3 * 0.3 * t2, () -> surface.blackVariance(dates[1], 110.0));
        check.same("new link, notified", 1, counter::since);
        check.assertNoDifference();
    }

    @Test
    public void sabrSurfaceFollowsQuotesAndLinks() {
        final JSONObject cpp = cpp("sabr surface");
        final SimpleQuote quote = new SimpleQuote(0.02);
        final RelinkableHandle<Quote> link = new RelinkableHandle<>(new SimpleQuote(0.018));
        final SabrVolSurface surface =
                sabrSurface(List.of(-0.01, -0.005, 0.0, 0.005, 0.01), new Handle<Quote>(quote), link);
        surface.addObserver(counter);
        final JSONArray steps = cpp.getJSONArray("steps");
        smile(steps.getJSONObject(0), "at first", surface);
        System.gc();
        quote.setValue(0.03);
        smile(steps.getJSONObject(1), "new value", surface);
        link.linkTo(new SimpleQuote(0.03));
        smile(steps.getJSONObject(2), "new link", surface);
        check.value("minStrike", cpp.get("minStrike"), surface::minStrike);
        check.value("maxStrike", cpp.get("maxStrike"), surface::maxStrike);
        final Date late = new Date(REFERENCE.getCase("sabr surface").inputs().getLong("late"));
        check.error("late", cpp.get("late"), () -> surface.smileSection(late, false));
        check.error("late, extrapolated", cpp.get("late, extrapolated"), () -> surface.smileSection(late, true));
        check.assertNoDifference();
    }

    private void smile(final JSONObject cpp, final String what, final SabrVolSurface surface) {
        final JSONObject smile = cpp.getJSONObject("smile");
        final SmileSection section = surface.smileSection(new Date(16, 3, 2017), false);
        check.value(what + ", atm", smile.get("atm"), section::atmLevel);
        check.value(what + ", exercise time", smile.get("exerciseTime"), section::exerciseTime);
        final double[] moneyness = {-0.01, -0.0025, 0.0, 0.0075};
        final double[] volatilities = new double[moneyness.length];
        for (int i = 0; i < moneyness.length; i++) {
            volatilities[i] = section.volatility(section.atmLevel() + moneyness[i]);
        }
        // The fit of C++ itself moves these by up to 5.8e-9 of their value when the quotes that change here are 6e-17
        // larger, and by up to 1.2e-7 when they are 1.2e-16 larger.
        check.values(what + ", volatilities", smile.get("volatilities"), 1.0e-8, () -> volatilities);
        check.same(what + ", notified", cpp.get("notified"), counter::since);
    }

    private <V> void visited(final JSONObject cpp, final String what, final BlackAtmVolCurve curve,
            final Class<V> visitor) {
        final VisitorOf<V> v = new VisitorOf<>(visitor);
        if ("visited".equals(cpp.get(what))) {
            check.same(what, true, () -> {
                curve.accept(v);
                return v.called;
            });
        } else {
            check.error(what, cpp.get(what), () -> curve.accept(v));
        }
    }

    @Test
    public void visitorsOfAnotherClassAreRefused() {
        final JSONObject cpp = cpp("visitors");
        final AbcdAtmVolCurve abcd = abcdCurve(ATM_TENORS, true);
        final SabrVolSurface sabr = sabrSurface(List.of(-0.01, -0.005, 0.0, 0.005, 0.01));
        visited(cpp, "abcd as abcd", abcd, AbcdAtmVolCurve.class);
        visited(cpp, "abcd as atm curve", abcd, BlackAtmVolCurve.class);
        visited(cpp, "sabr as sabr", sabr, SabrVolSurface.class);
        visited(cpp, "sabr as rate surface", sabr, InterestRateVolSurface.class);
        visited(cpp, "sabr as surface", sabr, BlackVolSurface.class);
        visited(cpp, "sabr as atm curve", sabr, BlackAtmVolCurve.class);
        final JSONObject bases = cpp("visitors of the bases");
        final BlackAtmVolCurve atm = new AtmCurve();
        final EquityFXVolSurface equity = new EquityFXVolSurface(0, new Target(), BusinessDayConvention.Following,
                new Actual365Fixed()) {
            @Override
            public Date maxDate() {
                return Date.maxDate();
            }

            @Override
            public double minStrike() {
                return 0.0;
            }

            @Override
            public double maxStrike() {
                return 1.0;
            }

            @Override
            protected SmileSection smileSectionImpl(final double t) {
                return null;
            }
        };
        visited(bases, "atm curve as atm curve", atm, BlackAtmVolCurve.class);
        visited(bases, "atm curve as surface", atm, BlackVolSurface.class);
        visited(bases, "equity as equity", equity, EquityFXVolSurface.class);
        visited(bases, "equity as surface", equity, BlackVolSurface.class);
        check.assertNoDifference();
    }

    @Test
    public void wrongInputIsRefused() {
        final JSONObject sabr = cpp("sabr input");
        check.error("one strike", sabr.get("one strike"), () -> sabrSurface(List.of(0.0)));
        check.error("strikes in the wrong order", sabr.get("wrong order"),
                () -> sabrSurface(List.of(-0.01, 0.0, -0.0025, 0.005, 0.01)));
        check.error("wrong number of strikes", sabr.get("wrong number"), () -> sabrSurface(List.of(-0.01, 0.0, 0.01)));
        final JSONObject abcd = cpp("abcd input");
        check.error("no tenor", abcd.get("no tenor"), () -> abcdCurve(Collections.emptyList(), true));
        check.error("wrong number of tenors", abcd.get("wrong number"), () -> abcdCurve(years(1, 2), true));
        final List<Period> zero = years(0, 2, 3, 5, 7, 10);
        zero.set(0, new Period(0, TimeUnit.Days));
        check.error("zero tenor", abcd.get("zero tenor"), () -> abcdCurve(zero, true));
        final List<Period> wrongOrder = years(1, 2, 3, 5, 7, 10);
        wrongOrder.set(2, new Period(18, TimeUnit.Months));
        check.error("tenors in the wrong order", abcd.get("wrong order"), () -> abcdCurve(wrongOrder, true));
        check.error("wrong number of flags", abcd.get("wrong flags"), () -> abcdCurve(ATM_TENORS, true, false));
        final JSONObject strikes = cpp("abcd strikes");
        check.value("minStrike", strikes.get("minStrike"), abcdCurve(ATM_TENORS, true)::minStrike);
        check.value("maxStrike", strikes.get("maxStrike"), abcdCurve(ATM_TENORS, true)::maxStrike);
        check.assertNoDifference();
    }
}
