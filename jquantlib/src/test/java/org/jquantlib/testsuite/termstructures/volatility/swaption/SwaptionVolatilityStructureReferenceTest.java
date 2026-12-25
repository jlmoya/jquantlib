package org.jquantlib.testsuite.termstructures.volatility.swaption;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.regex.Pattern;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.InterpolatedSwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SpreadedSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Every way to ask a swaption volatility structure: option as tenor, date or time, swap as tenor or length; the range
 * checks; and the strike at the money of a cube whose swap indexes discount with a curve of their own. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/swaption_vol_structure_probe.cpp}.
 */
public class SwaptionVolatilityStructureReferenceTest {

    private static final Date TODAY = new Date(18, Month.March, 2024);
    private static final Date REFERENCE = new Date(20, Month.March, 2024);
    private static final double STRIKE = 0.035;
    private static final Pattern NUMBER = Pattern.compile("-?\\d+\\.\\d+(?:E-?\\d+)?");

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final ReferenceReader reference = ReferenceReader.load("termstructures/volatility/swaption_vol_structure");
    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static SwaptionVolatilityMatrix matrix() {
        final Matrix vols = new Matrix(3, 3);
        final Matrix shifts = new Matrix(3, 3);
        for (int i = 0; i < 3; ++i) {
            for (int j = 0; j < 3; ++j) {
                vols.set(i, j, 0.30 - 0.03 * i - 0.01 * j);
                shifts.set(i, j, 0.010 + 0.002 * i + 0.001 * j);
            }
        }
        return new SwaptionVolatilityMatrix(REFERENCE, new Target(), BusinessDayConvention.ModifiedFollowing,
                List.of(years(1), years(3), years(5)), List.of(years(1), years(5), years(10)), vols,
                new Actual365Fixed(), false, VolatilityType.ShiftedLognormal, shifts);
    }

    private static SwaptionVolatilityCube cube(final SwaptionVolatilityStructure atm, final boolean own) {
        final Handle<YieldTermStructure> forward = new Handle<YieldTermStructure>(
                new FlatForward(TODAY, 0.030, new Actual365Fixed()));
        final Handle<YieldTermStructure> discount = new Handle<YieldTermStructure>(
                new FlatForward(TODAY, 0.055, new Actual365Fixed()));
        final List<List<Handle<Quote>>> spreads = new ArrayList<>();
        for (int i = 0; i < 9; ++i) {
            final List<Handle<Quote>> row = new ArrayList<>();
            for (int j = 0; j < 3; ++j) {
                row.add(new Handle<Quote>(new SimpleQuote(0.01 * j * j + 0.001 * i)));
            }
            spreads.add(row);
        }
        return new InterpolatedSwaptionVolatilityCube(new Handle<SwaptionVolatilityStructure>(atm),
                List.of(years(1), years(3), years(5)), List.of(years(1), years(5), years(10)),
                List.of(-0.01, 0.0, 0.01), spreads,
                own ? new EuriborSwapIsdaFixA(years(10), forward, discount)
                        : new EuriborSwapIsdaFixA(years(10), forward),
                own ? new EuriborSwapIsdaFixA(years(2), forward, discount) : new EuriborSwapIsdaFixA(years(2), forward),
                false);
    }

    /** A volatility structure asked with the arguments of one kind. */
    private interface Query {
        double volatility(boolean extrapolate);

        double variance(boolean extrapolate);

        double shift(boolean extrapolate);

        SmileSection smile(boolean extrapolate);
    }

    private static Query query(final SwaptionVolatilityStructure vol, final Object option, final Object swap) {
        return new Query() {
            @Override
            public double volatility(final boolean x) {
                return switch (option) {
                    case final Period o -> swap instanceof final Period s
                            ? vol.volatility(o, s, STRIKE, x) : vol.volatility(o, (Double) swap, STRIKE, x);
                    case final Date o -> swap instanceof final Period s
                            ? vol.volatility(o, s, STRIKE, x) : vol.volatility(o, (Double) swap, STRIKE, x);
                    default -> swap instanceof final Period s
                            ? vol.volatility((Double) option, s, STRIKE, x)
                            : vol.volatility((Double) option, (Double) swap, STRIKE, x);
                };
            }

            @Override
            public double variance(final boolean x) {
                return switch (option) {
                    case final Period o -> swap instanceof final Period s
                            ? vol.blackVariance(o, s, STRIKE, x) : vol.blackVariance(o, (Double) swap, STRIKE, x);
                    case final Date o -> swap instanceof final Period s
                            ? vol.blackVariance(o, s, STRIKE, x) : vol.blackVariance(o, (Double) swap, STRIKE, x);
                    default -> swap instanceof final Period s
                            ? vol.blackVariance((Double) option, s, STRIKE, x)
                            : vol.blackVariance((Double) option, (Double) swap, STRIKE, x);
                };
            }

            @Override
            public double shift(final boolean x) {
                return switch (option) {
                    case final Period o -> swap instanceof final Period s
                            ? vol.shift(o, s, x) : vol.shift(o, (Double) swap, x);
                    case final Date o -> swap instanceof final Period s
                            ? vol.shift(o, s, x) : vol.shift(o, (Double) swap, x);
                    default -> swap instanceof final Period s
                            ? vol.shift((Double) option, s, x) : vol.shift((Double) option, (Double) swap, x);
                };
            }

            @Override
            public SmileSection smile(final boolean x) {
                return switch (option) {
                    case final Period o -> swap instanceof final Period s
                            ? vol.smileSection(o, s, x) : vol.smileSection(o, (Double) swap, x);
                    case final Date o -> swap instanceof final Period s
                            ? vol.smileSection(o, s, x) : vol.smileSection(o, (Double) swap, x);
                    default -> swap instanceof final Period s
                            ? vol.smileSection((Double) option, s, x)
                            : vol.smileSection((Double) option, (Double) swap, x);
                };
            }
        };
    }

    /** C++ prints the numbers in its messages with six digits. */
    private static String sixDigits(final String message) {
        return NUMBER.matcher(message).replaceAll(
                m -> new BigDecimal(m.group()).round(new MathContext(6)).stripTrailingZeros().toPlainString());
    }

    private void valueOrError(final String what, final Object cpp, final DoubleSupplier calculated) {
        if (cpp instanceof final String message) {
            check.error(what, message, () -> {
                try {
                    calculated.getAsDouble();
                } catch (final LibraryException e) {
                    throw new LibraryException(sixDigits(e.getMessage()));
                }
            });
        } else {
            check.value(what, cpp, calculated);
        }
    }

    private void ask(final String surface, final JSONObject cpp, final String how,
            final SwaptionVolatilityStructure vol, final Object option, final Period tenor, final double length,
            final boolean extrapolate) {
        for (final Object swap : new Object[] {tenor, length}) {
            final String name = how + (swap instanceof Period ? "/tenor" : "/length");
            final Query q = query(vol, option, swap);
            final Map<String, DoubleSupplier> values = new LinkedHashMap<>();
            values.put("volatility ", () -> q.volatility(extrapolate));
            values.put("variance ", () -> q.variance(extrapolate));
            values.put("shift ", () -> q.shift(extrapolate));
            values.put("smile ", () -> q.smile(extrapolate).volatility(STRIKE));
            values.put("smile time ", () -> q.smile(extrapolate).exerciseTime());
            values.forEach((what, value) -> valueOrError(surface + " " + what + name, cpp.get(what + name), value));
        }
    }

    @Test
    public void matchesCpp() {
        final Map<String, SwaptionVolatilityStructure> surfaces = new LinkedHashMap<>();
        surfaces.put("constant", new ConstantSwaptionVolatility(2, new Target(), BusinessDayConvention.Preceding,
                new Handle<Quote>(new SimpleQuote(0.20)), new Actual365Fixed(), VolatilityType.ShiftedLognormal, 0.01));
        surfaces.put("constant_normal", new ConstantSwaptionVolatility(REFERENCE, new Target(),
                BusinessDayConvention.Unadjusted, new Handle<Quote>(new SimpleQuote(0.006)), new Actual365Fixed(),
                VolatilityType.Normal, 0.0));
        surfaces.put("matrix", matrix());
        surfaces.put("spreaded", new SpreadedSwaptionVolatility(
                new Handle<SwaptionVolatilityStructure>(matrix()), new Handle<Quote>(new SimpleQuote(0.015))));
        final SwaptionVolatilityMatrix atm = matrix();
        final SwaptionVolatilityCube one = cube(atm, false);
        final SwaptionVolatilityCube two = cube(atm, true);
        surfaces.put("cube", one);
        surfaces.put("cube_two_curves", two);

        final Date date = new Date(15, Month.September, 2026);
        final Date far = new Date(15, Month.September, 2031);
        surfaces.forEach((name, vol) -> {
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            check.date(name + " reference date", cpp.get("reference_date"), vol::referenceDate);
            check.date(name + " max date", cpp.get("max_date"), vol::maxDate);
            check.value(name + " max time", cpp.get("max_time"), vol::maxTime);
            check.value(name + " max swap length", cpp.get("max_swap_length"), vol::maxSwapLength);
            check.date(name + " option date", cpp.get("option_date"),
                    () -> vol.optionDateFromTenor(new Period(18, TimeUnit.Months)));
            ask(name, cpp, "option tenor", vol, new Period(18, TimeUnit.Months), years(7), 6.5, false);
            ask(name, cpp, "option date", vol, date, years(7), 6.5, false);
            ask(name, cpp, "option time", vol, 2.25, years(7), 6.5, false);
            ask(name, cpp, "far date", vol, far, years(7), 6.5, false);
            ask(name, cpp, "far date allowed", vol, far, years(7), 6.5, true);
            ask(name, cpp, "far time", vol, 7.5, years(7), 6.5, false);
            ask(name, cpp, "far swap", vol, date, years(120), 120.5, false);
            ask(name, cpp, "far swap allowed", vol, date, years(12), 12.5, true);
            ask(name, cpp, "no swap", vol, 2.25, years(0), 0.0, true);
            ask(name, cpp, "past date", vol, new Date(15, Month.March, 2024), years(7), 6.5, true);
            ask(name, cpp, "past time", vol, -0.5, years(7), 6.5, true);
        });
        for (final SwaptionVolatilityCube cube : List.of(one, two)) {
            final String name = cube == one ? "strike_one_curve" : "strike_two_curves";
            check.values(name, (JSONArray) reference.getCase(name).expectedRaw(),
                    () -> cube.optionTenors().stream()
                            .flatMapToDouble(o -> cube.swapTenors().stream().mapToDouble(s -> cube.atmStrike(o, s)))
                            .toArray());
        }
        check.assertNoDifference();
    }
}
