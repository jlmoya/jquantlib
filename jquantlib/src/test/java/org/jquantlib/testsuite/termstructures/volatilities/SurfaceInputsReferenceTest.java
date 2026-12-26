package org.jquantlib.testsuite.termstructures.volatilities;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.TermStructure;
import org.jquantlib.termstructures.volatilities.AtmSmileSection;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.LocalVolSurface;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolCurve;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface.Extrapolation;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * What the cap/floor, variance and local-volatility surfaces refuse, and how those with a floating reference date
 * follow the evaluation date and their quotes, against {@code surface_inputs_probe.cpp}.
 */
public class SurfaceInputsReferenceTest {

    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;

    private final ReferenceReader reference = ReferenceReader.load("termstructures/volatility/surface_inputs");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final Date later = new Date(16, Month.March, 2016);
    private final Calendar calendar = new Target();
    private final DayCounter dc = new Actual365Fixed();
    private final List<Period> tenors = years(1, 2, 5, 7);
    private final double[] strikes = {0.01, 0.02, 0.03, 0.05};

    public SurfaceInputsReferenceTest() {
        new Settings().setEvaluationDate(today);
    }

    private JSONObject cpp(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private static List<Period> years(final int... n) {
        final List<Period> periods = new ArrayList<>();
        for (final int i : n) {
            periods.add(new Period(i, TimeUnit.Years));
        }
        return periods;
    }

    private static List<Period> withFirst(final Period first, final int... n) {
        final List<Period> periods = years(n);
        periods.add(0, first);
        return periods;
    }

    private static Matrix matrix(final int rows, final int columns) {
        final Matrix m = new Matrix(rows, columns);
        for (int i = 0; i < rows; ++i) {
            for (int j = 0; j < columns; ++j) {
                m.set(i, j, 0.20 + 0.01 * i * i - 0.005 * j);
            }
        }
        return m;
    }

    private static List<List<Handle<? extends Quote>>> quotes(final Matrix m) {
        final List<List<Handle<? extends Quote>>> q = new ArrayList<>();
        for (int i = 0; i < m.rows(); ++i) {
            q.add(new ArrayList<>());
            for (int j = 0; j < m.columns(); ++j) {
                q.get(i).add(new Handle<Quote>(new SimpleQuote(m.get(i, j))));
            }
        }
        return q;
    }

    @Test
    public void capFloorSurfaceRefuses() {
        final JSONObject cpp = cpp("cap/floor surface");
        final Period none = new Period(0, TimeUnit.Days);
        final Period before = new Period(-1, TimeUnit.Years);
        surface(cpp, "no tenors", new ArrayList<>(), strikes, new Matrix(0, 4));
        surface(cpp, "rows", tenors, strikes, matrix(3, 4));
        surface(cpp, "negative tenor", withFirst(before, 2, 5, 7), strikes, matrix(4, 4));
        surface(cpp, "no first tenor", withFirst(none, 2, 5, 7), strikes, matrix(4, 4));
        surface(cpp, "tenors", years(1, 5, 5, 7), strikes, matrix(4, 4));
        surface(cpp, "columns", tenors, strikes, matrix(4, 3));
        surface(cpp, "strikes", tenors, new double[] {0.01, 0.02, 0.02, 0.05}, matrix(4, 4));
        final List<List<Handle<? extends Quote>>> shortRow = quotes(matrix(4, 4));
        shortRow.get(2).remove(3);
        check.error("short row", cpp.get("short row"),
                () -> new CapFloorTermVolSurface(today, calendar, FOLLOWING, tenors, strikes, shortRow, dc));
        final List<List<Handle<? extends Quote>>> emptyQuote = quotes(matrix(4, 4));
        emptyQuote.get(1).set(1, new Handle<Quote>());
        check.error("empty quote", cpp.get("empty quote"),
                () -> new CapFloorTermVolSurface(today, calendar, FOLLOWING, tenors, strikes, emptyQuote, dc));
        check.assertNoDifference();
    }

    private void surface(final JSONObject cpp, final String name, final List<Period> t, final double[] k,
            final Matrix m) {
        check.error(name, cpp.get(name), () -> new CapFloorTermVolSurface(today, calendar, FOLLOWING, t, k, m, dc));
    }

    @Test
    public void capFloorCurveRefuses() {
        final JSONObject cpp = cpp("cap/floor curve");
        curve(cpp, "no tenors", new ArrayList<>());
        curve(cpp, "volatilities", tenors, 0.2, 0.3);
        curve(cpp, "negative tenor", withFirst(new Period(-1, TimeUnit.Years), 2), 0.2, 0.3);
        curve(cpp, "no first tenor", withFirst(new Period(0, TimeUnit.Days), 2), 0.2, 0.3);
        curve(cpp, "tenors", years(1, 5, 5, 7), 0.2, 0.3, 0.4, 0.5);
        check.assertNoDifference();
    }

    private void curve(final JSONObject cpp, final String name, final List<Period> t, final double... v) {
        check.error(name, cpp.get(name), () -> new CapFloorTermVolCurve(today, calendar, FOLLOWING, t, v, dc));
    }

    @Test
    public void varianceSurfaceRefuses() {
        final JSONObject cpp = cpp("variance surface");
        final Date[] expiries = {today.add(100), today.add(200), today.add(400)};
        variance(cpp, "columns", expiries, matrix(4, 2));
        variance(cpp, "rows", expiries, matrix(3, 3));
        variance(cpp, "early", new Date[] {today.sub(1), today.add(200), today.add(400)}, matrix(4, 3));
        variance(cpp, "twice", new Date[] {today.add(100), today.add(100), today.add(400)}, matrix(4, 3));
        check.same("calendar", cpp.get("calendar"),
                () -> new BlackVarianceSurface(today, calendar, expiries, new Array(strikes), matrix(4, 3), dc)
                        .calendar().name());
        check.assertNoDifference();
    }

    private void variance(final JSONObject cpp, final String name, final Date[] dates, final Matrix m) {
        check.error(name, cpp.get(name),
                () -> new BlackVarianceSurface(today, calendar, dates, new Array(strikes), m, dc));
    }

    @Test
    public void localVolatilitySurfaceRefuses() {
        final JSONObject cpp = cpp("local-volatility surface");
        final List<Date> expiries = List.of(today.add(100), today.add(200), today.add(400));
        local(cpp, "columns", expiries, strikes, matrix(4, 2));
        local(cpp, "rows", expiries, strikes, matrix(3, 3));
        local(cpp, "early", List.of(today.sub(1), today.add(200), today.add(400)), strikes, matrix(4, 3));
        local(cpp, "twice", List.of(today.add(100), today.add(100), today.add(400)), strikes, matrix(4, 3));
        local(cpp, "strikes", expiries, new double[] {0.01, 0.03, 0.02, 0.05}, matrix(4, 3));
        timed(cpp, "negative time", 3, -0.1, 0.5, 1.0);
        timed(cpp, "strikes for each time", 2, 0.1, 0.5, 1.0);
        check.assertNoDifference();
    }

    private void local(final JSONObject cpp, final String name, final List<Date> dates, final double[] k,
            final Matrix m) {
        check.error(name, cpp.get(name), () -> new FixedLocalVolSurface(today, dates, k, m, dc,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation));
    }

    private void timed(final JSONObject cpp, final String name, final int n, final double... times) {
        final List<double[]> k = new ArrayList<>(Collections.nCopies(n, strikes));
        check.error(name, cpp.get(name), () -> new FixedLocalVolSurface(today, times, k, matrix(4, 3), dc,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                FixedLocalVolSurface.Extrapolation.ConstantExtrapolation));
    }

    @Test
    public void localVolatilityOutsideOfTheStrikes() {
        final List<Date> dates = List.of(today.add(100), today.add(200), today.add(400));
        final double[] times = {0.2, 0.5, 1.0};
        final List<double[]> each = new ArrayList<>(Collections.nCopies(3, strikes));
        final Matrix m = matrix(4, 3);
        final Extrapolation linear = Extrapolation.InterpolatorDefaultExtrapolation;
        outside("dates", new FixedLocalVolSurface(today, dates, strikes, m, dc),
                new FixedLocalVolSurface(today, dates, strikes, m, dc, linear),
                new FixedLocalVolSurface(today, dates, strikes, m, dc, linear, linear));
        outside("times", new FixedLocalVolSurface(today, times, strikes, m, dc),
                new FixedLocalVolSurface(today, times, strikes, m, dc, linear),
                new FixedLocalVolSurface(today, times, strikes, m, dc, linear, linear));
        outside("strikes for each time", new FixedLocalVolSurface(today, times, each, m, dc),
                new FixedLocalVolSurface(today, times, each, m, dc, linear),
                new FixedLocalVolSurface(today, times, each, m, dc, linear, linear));
        check.assertNoDifference();
    }

    private void outside(final String name, final FixedLocalVolSurface bothConstant,
            final FixedLocalVolSurface upperConstant, final FixedLocalVolSurface noneConstant) {
        final JSONObject cpp = cpp("extrapolation/" + name);
        Map.of("both constant", bothConstant, "upper constant", upperConstant, "none constant", noneConstant)
                .forEach((what, surface) -> check.values(name + ", " + what, cpp.get(what), () -> {
                    final double[] v = new double[9];
                    int n = 0;
                    for (final double time : new double[] {0.1, 0.4, 0.9}) {
                        for (final double strike : new double[] {0.005, 0.025, 0.08}) {
                            v[n++] = surface.localVol(time, strike, true);
                        }
                    }
                    return v;
                }));
    }

    /** Times a few epsilons before the middle of two days: the last date is the one of {@code yearFractionToDate}. */
    @Test
    public void lastDateOfALocalVolatilityOnTimes() {
        final List<double[]> each = new ArrayList<>(Collections.nCopies(3, strikes));
        for (final int days : new int[] {38, 1186}) {
            for (final int epsilons : new int[] {-600, -300, -100, 100}) {
                final String name = "last date/" + days + "/" + epsilons;
                final double[] times = {0.01, 0.02, reference.getCase(name).inputs().getDouble("time")};
                final JSONObject cpp = cpp(name);
                check.date(name, cpp.get("times"),
                        () -> new FixedLocalVolSurface(today, times, strikes, matrix(4, 3), dc).maxDate());
                check.date(name + ", strikes for each time", cpp.get("strikes for each time"),
                        () -> new FixedLocalVolSurface(today, times, each, matrix(4, 3), dc).maxDate());
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void localVolatilityOfAVariance() {
        final double[] smooth = {0.0, 0.0, 0.0};
        final double[] corner = {0.0, 0.1, 0.0};
        final double[] increasing = {0.2, 0.21, 0.22};
        localVolatility("regular", increasing, smooth, 0.4, 95.0);
        localVolatility("at time zero", increasing, smooth, 0.0, 95.0);
        localVolatility("decreasing", new double[] {0.3, 0.1, 0.05}, smooth, 0.4, 95.0);
        localVolatility("decreasing from a corner", new double[] {0.2, 0.1, 0.22}, smooth, 200.0 / 365.0, 105.5);
        localVolatility("decreasing after a corner", new double[] {0.2, 0.3, 0.1}, smooth, 200.0 / 365.0, 105.5);
        localVolatility("upwards corner", increasing, corner, 0.4, 100.0);
        localVolatility("upwards corner later", increasing, corner, 1.0, 100.0);
        check.assertNoDifference();
    }

    private void localVolatility(final String name, final double[] row, final double[] corner, final double time,
            final double level) {
        final Matrix m = new Matrix(3, 3);
        for (int i = 0; i < 3; ++i) {
            for (int j = 0; j < 3; ++j) {
                m.set(i, j, row[j] + corner[i]);
            }
        }
        final Date[] expiries = {today.add(100), today.add(200), today.add(400)};
        final LocalVolSurface surface = new LocalVolSurface(
                new Handle<BlackVolTermStructure>(new BlackVarianceSurface(today, calendar, expiries,
                        new Array(new double[] {80.0, 100.0, 120.0}), m, dc)),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.03, dc)),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.01, dc)), 100.0);
        final Object cpp = cpp("local volatility of a variance").get(name);
        if (cpp instanceof String) {
            check.error(name, cpp, () -> surface.localVol(time, level, true));
        } else {
            check.value(name, cpp, () -> surface.localVol(time, level, true));
        }
    }

    @Test
    public void smileSectionWithoutLevelTakesThatOfItsSource() {
        final JSONObject cpp = cpp("missing level");
        final SmileSection flat = new FlatSmileSection(1.0, 0.2, dc, 0.03);
        check.value("none", cpp.get("none"), () -> new AtmSmileSection(flat, Constants.NULL_REAL).atmLevel());
        check.value("default", cpp.get("none"), () -> new AtmSmileSection(flat).atmLevel());
        check.value("given", cpp.get("given"), () -> new AtmSmileSection(flat, 0.04).atmLevel());
        check.assertNoDifference();
    }

    @Test
    public void movingCapFloorSurface() {
        final List<List<Handle<? extends Quote>>> q = quotes(matrix(4, 4));
        final CapFloorTermVolSurface s =
                new CapFloorTermVolSurface(0, calendar, FOLLOWING, tenors, strikes, q, dc);
        follow("moving cap/floor surface", s, () -> s.volatility(3.3, 0.025), s::optionDates, s::optionTimes,
                (SimpleQuote) q.get(1).get(1).currentLink());
    }

    @Test
    public void movingCapFloorCurve() {
        final List<Handle<? extends Quote>> q = new ArrayList<>();
        quotes(matrix(4, 4)).forEach(row -> q.add(row.get(0)));
        final CapFloorTermVolCurve c = new CapFloorTermVolCurve(0, calendar, FOLLOWING, tenors, q, dc);
        follow("moving cap/floor curve", c, () -> c.volatility(3.3, 0.025), c::optionDates, c::optionTimes,
                (SimpleQuote) q.get(1).currentLink());
    }

    @Test
    public void movingSwaptionMatrix() {
        final List<List<Handle<? extends Quote>>> q = quotes(matrix(4, 4));
        final SwaptionVolatilityMatrix m = new SwaptionVolatilityMatrix(calendar, FOLLOWING, tenors,
                years(1, 2, 5, 10), q, dc, false, VolatilityType.ShiftedLognormal, new ArrayList<>());
        follow("moving swaption matrix", m, () -> m.volatility(3.3, 3.0, 0.025), m::optionDates, m::optionTimes,
                (SimpleQuote) q.get(1).get(1).currentLink());
    }

    /** An observer that asks as soon as it is told sees the old value first and then the new one. */
    private void follow(final String name, final TermStructure ts, final DoubleSupplier vol,
            final Supplier<List<Date>> dates, final Supplier<double[]> times, final SimpleQuote quote) {
        final JSONObject cpp = cpp(name);
        state(cpp, "first", ts, vol, dates, times);
        final List<Double> seen = new ArrayList<>();
        final Observer reader = () -> seen.add(vol.getAsDouble());
        ts.addObserver(reader);
        new Settings().setEvaluationDate(later);
        told(cpp, "told of the date", seen);
        state(cpp, "later", ts, vol, dates, times);
        quote.setValue(0.5);
        told(cpp, "told of the quote", seen);
        state(cpp, "quote", ts, vol, dates, times);
        new Settings().setEvaluationDate(today);
        told(cpp, "told of the way back", seen);
        state(cpp, "back", ts, vol, dates, times);
        ts.deleteObserver(reader);
        check.assertNoDifference();
    }

    private void told(final JSONObject cpp, final String when, final List<Double> seen) {
        final double[] values = seen.stream().mapToDouble(Double::doubleValue).toArray();
        seen.clear();
        check.values(when, cpp.get(when), () -> values);
    }

    private void state(final JSONObject cpp, final String when, final TermStructure ts, final DoubleSupplier vol,
            final Supplier<List<Date>> dates, final Supplier<double[]> times) {
        final JSONObject expected = cpp.getJSONObject(when);
        check.dates(when + ", dates", expected.get("dates"), dates);
        check.values(when + ", times", expected.get("times"), times);
        check.value(when + ", volatility", expected.get("volatility"), vol);
        check.date(when + ", max date", expected.get("max date"), ts::maxDate);
    }
}
