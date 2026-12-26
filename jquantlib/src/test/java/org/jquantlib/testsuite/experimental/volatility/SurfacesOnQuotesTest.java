/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.volatility;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.volatility.AbcdAtmVolCurve;
import org.jquantlib.experimental.volatility.BlackAtmVolCurve;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceCurve;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceSurface;
import org.jquantlib.experimental.volatility.SabrVolSurface;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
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
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Volatility curves and surfaces on quotes that change, also after a garbage collection: the quotes hold their observers
 * weakly. Reference: {@code migration-harness/cpp/probes/experimental/volatility/surfaces_on_quotes_probe.cpp}.
 */
public class SurfacesOnQuotesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/volatility/surfaces_on_quotes");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private final Observer counter = () -> ++this.notified;
    private int notified;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private void observe(final Observable subject) {
        subject.addObserver(counter);
        System.gc();
    }

    private void notifications(final String what, final Object cpp) {
        final int n = notified;
        notified = 0;
        check.same(what + ": notified", cpp, () -> n);
    }

    private static List<Handle<Quote>> quotes(final double... values) {
        final List<Handle<Quote>> quotes = new ArrayList<>();
        for (final double v : values) {
            quotes.add(new Handle<>(new SimpleQuote(v)));
        }
        return quotes;
    }

    private static List<Period> years(final int... n) {
        final List<Period> periods = new ArrayList<>();
        for (final int i : n) {
            periods.add(new Period(i, TimeUnit.Years));
        }
        return periods;
    }

    @Test
    public void extendedVarianceCurve() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("extended variance curve").expectedRaw();
        final SimpleQuote q1 = new SimpleQuote(0.20);
        final RelinkableHandle<Quote> h2 = new RelinkableHandle<>(new SimpleQuote(0.25));
        final ExtendedBlackVarianceCurve curve = new ExtendedBlackVarianceCurve(TODAY.clone(),
                new Date[] {TODAY.add(365), TODAY.add(730)}, List.of(new Handle<Quote>(q1), h2), dc);
        observe(curve);
        check.value("min strike", cpp.get("min_strike"), curve::minStrike);
        check.value("max strike", cpp.get("max_strike"), curve::maxStrike);
        compare("first", cpp, curve);
        q1.setValue(0.21);
        compare("quote", cpp, curve);
        h2.linkTo(new SimpleQuote(0.27));
        compare("relinked", cpp, curve);
        check.error("decreasing", cpp.get("decreasing"), () -> q1.setValue(0.5));
        check.assertNoDifference();
    }

    private void compare(final String step, final JSONObject cpp, final ExtendedBlackVarianceCurve curve) {
        final JSONObject expected = cpp.getJSONObject(step);
        notifications(step, expected.get("notified"));
        check.values(step, expected.get("variance"), () -> new double[] {curve.blackVariance(0.5, 0.03),
                curve.blackVariance(1.7, 0.03), curve.blackVariance(3.0, 0.03, true)});
    }

    @Test
    public void extendedVarianceSurface() {
        extendedVarianceSurface("extended variance surface",
                ExtendedBlackVarianceSurface.Extrapolation.InterpolatorDefaultExtrapolation);
        extendedVarianceSurface("extended variance surface, constant",
                ExtendedBlackVarianceSurface.Extrapolation.ConstantExtrapolation);
        check.assertNoDifference();
    }

    private void extendedVarianceSurface(final String name, final ExtendedBlackVarianceSurface.Extrapolation edge) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final List<Handle<Quote>> vols =
                quotes(0.20, 0.21, 0.23, 0.18, 0.19, 0.20, 0.22, 0.23, 0.235, 0.25, 0.26, 0.27);
        final ExtendedBlackVarianceSurface surface = new ExtendedBlackVarianceSurface(TODAY.clone(), new Target(),
                new Date[] {TODAY.add(180), TODAY.add(365), TODAY.add(730)},
                new double[] {80.0, 100.0, 110.0, 120.0}, vols, dc, edge, edge);
        observe(surface);
        check.value(name + ": min strike", cpp.get("min_strike"), surface::minStrike);
        check.value(name + ": max strike", cpp.get("max_strike"), surface::maxStrike);
        check.date(name + ": max date", cpp.get("max_date"), surface::maxDate);
        compare(name, "first", cpp, surface);
        ((SimpleQuote) vols.get(4).currentLink()).setValue(0.195);
        compare(name, "quote", cpp, surface);
        check.error(name + ": decreasing", cpp.get("decreasing"),
                () -> ((SimpleQuote) vols.get(9).currentLink()).setValue(0.5));
        notified = 0;
    }

    private void compare(final String name, final String step, final JSONObject cpp,
            final ExtendedBlackVarianceSurface surface) {
        final JSONObject expected = cpp.getJSONObject(step);
        notifications(name + ", " + step, expected.get("notified"));
        final double[] times = {0.0, 0.1, 180 / 365.0, 0.7, 1.0, 1.5, 2.0, 3.0};
        final double[] strikes = {60.0, 80.0, 95.0, 100.0, 107.0, 110.0, 120.0, 150.0};
        check.values(name + ", " + step, expected.get("variance"), () -> DoubleStream.of(times)
                .flatMap(t -> DoubleStream.of(strikes).map(k -> surface.blackVariance(t, k, true))).toArray());
    }

    /** {@code testVariancesAtNodes} of extendedblackvariancesurface.cpp, with a tighter tolerance than C++ (1e-10). */
    @Test
    public void testVariancesAtNodes() {
        final Date today = new Date(15, 9, 2026);
        new Settings().setEvaluationDate(today.clone());
        final Date[] dates = {today.add(new Period(1, TimeUnit.Years)), today.add(new Period(2, TimeUnit.Years))};
        final double[] strikes = {90.0, 100.0, 110.0};
        final List<Handle<Quote>> volatilities = new ArrayList<>();
        for (int i = 0; i < strikes.length; ++i) {
            for (int j = 0; j < dates.length; ++j) {
                volatilities.add(new Handle<>(new SimpleQuote(0.10 + 0.10 * i + 0.01 * j)));
            }
        }
        final ExtendedBlackVarianceSurface surface = new ExtendedBlackVarianceSurface(today, new NullCalendar(), dates,
                strikes, volatilities, dc);
        for (int i = 0; i < strikes.length; ++i) {
            for (int j = 0; j < dates.length; ++j) {
                final double sigma = 0.10 + 0.10 * i + 0.01 * j;
                final double strike = strikes[i];
                final Date date = dates[j];
                check.value("variance at " + date + ", " + strike, dc.yearFraction(today, date) * sigma * sigma,
                        () -> surface.blackVariance(date, strike));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void sabrSurface() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("sabr surface").expectedRaw();
        final Handle<YieldTermStructure> yts = new Handle<>(new FlatForward(TODAY.clone(), 0.02, dc));
        final Handle<BlackAtmVolCurve> atm = new Handle<>(new AbcdAtmVolCurve(0, new Target(),
                years(1, 2, 3, 5, 7, 10), quotes(0.30, 0.28, 0.26, 0.24, 0.23, 0.22), List.of(true),
                BusinessDayConvention.Following, dc));
        final List<Period> tenors = years(1, 2);
        final List<Double> spreads = List.of(-0.01, -0.005, 0.0, 0.005, 0.01);
        final List<List<Handle<Quote>>> vols = List.of(quotes(0.04, 0.015, 0.0, -0.005, 0.005),
                quotes(0.05, 0.025, 0.01, 0.005, 0.015));
        final IborIndex index = new Euribor6M(yts);
        final SabrVolSurface surface = new SabrVolSurface(index, atm, tenors, spreads, vols);
        observe(surface);
        check.value("min strike", cpp.get("min_strike"), surface::minStrike);
        check.value("max strike", cpp.get("max_strike"), surface::maxStrike);
        compare("first", cpp, surface);
        ((SimpleQuote) vols.get(0).get(1).currentLink()).setValue(0.018);
        compare("quote", cpp, surface);
        check.error("beyond", cpp.get("beyond"), () -> surface.smileSection(TODAY.add(4004), true));
        new Settings().setEvaluationDate(TODAY.add(30));
        compare("later", cpp, surface);
        new Settings().setEvaluationDate(TODAY.clone());

        refused("one strike", () -> new SabrVolSurface(index, atm, tenors, List.of(0.0),
                List.of(vols.get(0).subList(0, 1), vols.get(1).subList(0, 1))));
        refused("strikes in the wrong order", () -> new SabrVolSurface(index, atm, tenors,
                List.of(0.0, 0.0125, 0.01, 0.02, 0.03), vols));
        refused("too few volatilities", () -> new SabrVolSurface(index, atm, tenors, spreads,
                List.of(vols.get(0), vols.get(1).subList(0, 2))));
        check.assertNoDifference();
    }

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    private void compare(final String step, final JSONObject cpp, final SabrVolSurface surface) {
        final JSONObject expected = cpp.getJSONObject(step);
        notifications(step, expected.get("notified"));
        final Date expiry = TODAY.add(504);
        final SmileSection s = surface.smileSection(expiry, false);
        check.values(step + ": spreads", expected.get("spreads"),
                () -> surface.volatilitySpreads(expiry).stream().flatMapToDouble(DoubleStream::of).toArray());
        check.value(step + ": atm level", expected.get("atm_level"), s::atmLevel);
        check.value(step + ": exercise time", expected.get("exercise_time"), s::exerciseTime);
        check.same(step + ": day counter", expected.get("day_counter"), () -> s.dayCounter().name());
        // C++'s own fit moves by up to 1.4e-8 (relative) when its inputs change in the last bit
        check.values(step + ": volatility", expected.get("volatility"), 1.0e-8,
                () -> new double[] {s.volatility(0.01), s.volatility(0.02), s.volatility(0.03)});
    }
}
