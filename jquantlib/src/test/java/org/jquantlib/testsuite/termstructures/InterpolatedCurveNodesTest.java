/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.InterpolatedDefaultDensityCurve;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.credit.InterpolatedSurvivalProbabilityCurve;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.inflation.KerkhofSeasonality;
import org.jquantlib.termstructures.inflation.MultiplicativePriceSeasonality;
import org.jquantlib.termstructures.inflation.PiecewiseYoYInflationCurve;
import org.jquantlib.termstructures.inflation.PiecewiseZeroInflationCurve;
import org.jquantlib.termstructures.inflation.Seasonality;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSimpleZeroCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSpreadDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * What the curves on given nodes refuse, and their less usual constructors. Reference:
 * {@code migration-harness/cpp/probes/termstructures/interpolated_curve_nodes_probe.cpp}.
 */
public class InterpolatedCurveNodesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/interpolated_curve_nodes");
    private static final Date TODAY = new Date(16, 9, 2015);

    private interface Make {
        Object curve(Date[] dates, double[] data, DayCounter dayCounter);
    }

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter act = new Actual365Fixed();
    private final DayCounter thirty = new Thirty360(Thirty360.Convention.European);
    private int notified;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static Date[] days(final int... days) {
        return Arrays.stream(days).mapToObj(TODAY::add).toArray(Date[]::new);
    }

    private void refused(final String what, final Object cpp, final Runnable run) {
        if ( "no error".equals(cpp) ) {
            check.same(what, cpp, () -> {
                run.run();
                return "no error";
            });
        } else {
            check.error(what, cpp, run);
        }
    }

    @Test
    public void refusesWrongNodes() {
        final Map<String, Make> curves = new LinkedHashMap<>();
        curves.put("zero", (d, x, dc) -> new InterpolatedZeroCurve<>(Linear.class, d, x, dc));
        curves.put("simple zero", (d, x, dc) -> new InterpolatedSimpleZeroCurve<>(Linear.class, d, x, dc));
        curves.put("forward", (d, x, dc) -> new InterpolatedForwardCurve<>(Linear.class, d, x, dc));
        curves.put("discount", (d, x, dc) -> new InterpolatedDiscountCurve<>(LogLinear.class, d, x, dc));
        curves.put("spread", (d, x, dc) -> new InterpolatedSpreadDiscountCurve<>(LogLinear.class,
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, dc)), d, x, new LogLinear()));
        curves.put("hazard rate", (d, x, dc) -> new InterpolatedHazardRateCurve<>(Linear.class, d, x, dc));
        curves.put("default density", (d, x, dc) -> new InterpolatedDefaultDensityCurve<>(Linear.class, d, x, dc));
        curves.put("survival probability",
                (d, x, dc) -> new InterpolatedSurvivalProbabilityCurve<>(LogLinear.class, d, x, dc));
        curves.put("zero inflation", (d, x, dc) -> new InterpolatedZeroInflationCurve<>(Linear.class, TODAY, d, x,
                Frequency.Monthly, dc));
        curves.put("yoy inflation", (d, x, dc) -> new InterpolatedYoYInflationCurve<>(Linear.class, TODAY, d, x,
                Frequency.Monthly, dc));
        final Date[] dates = days(0, 180, 360);
        final Date[] endOfOctober = { TODAY, new Date(30, 10, 2015), new Date(31, 10, 2015) };
        final double[] falling = { 1.0, 0.9, 0.8 };
        curves.forEach((name, make) -> {
            final JSONObject cpp = expected("refused by " + name);
            refused(name + ", one date", cpp.get("one date"),
                    () -> make.curve(days(0), new double[] { 1.0 }, act));
            refused(name + ", two values", cpp.get("two values"),
                    () -> make.curve(dates, new double[] { 1.0, 0.9 }, act));
            refused(name + ", wrong order", cpp.get("wrong order"),
                    () -> make.curve(days(0, 360, 180), falling, act));
            refused(name + ", same time", cpp.get("same time"), () -> make.curve(endOfOctober, falling, thirty));
            refused(name + ", low start", cpp.get("low start"),
                    () -> make.curve(dates, new double[] { 0.99, 0.98, 0.97 }, act));
            refused(name + ", negative", cpp.get("negative"),
                    () -> make.curve(dates, new double[] { 1.0, -0.1, 0.9 }, act));
            refused(name + ", very negative", cpp.get("very negative"),
                    () -> make.curve(dates, new double[] { 1.0, 0.9, -1.1 }, act));
            refused(name + ", rising", cpp.get("rising"),
                    () -> make.curve(dates, new double[] { 1.0, 0.8, 0.8125 }, act));
        });
        check.assertNoDifference();
    }

    private void zeroCurve(final String name, final Compounding compounding, final Frequency frequency) {
        final JSONObject cpp = expected("zero curve, " + name);
        final InterpolatedZeroCurve<Linear> curve = new InterpolatedZeroCurve<>(Linear.class, days(0, 90, 400, 1000),
                new double[] { 0.01, 0.015, 0.02, 0.025 }, act, new Calendar(), new Linear(), compounding, frequency);
        check.values(name + ", data", cpp.get("data"), curve::data);
        check.values(name + ", discount", cpp.get("discount"),
                () -> new double[] { curve.discount(0.1), curve.discount(1.0), curve.discount(2.7) });
    }

    @Test
    public void zeroRatesOfAnyCompounding() {
        zeroCurve("continuous", Compounding.Continuous, Frequency.Annual);
        zeroCurve("simple", Compounding.Simple, Frequency.Annual);
        zeroCurve("annual", Compounding.Compounded, Frequency.Annual);
        zeroCurve("quarterly", Compounding.Compounded, Frequency.Quarterly);
        check.assertNoDifference();
    }

    @Test
    public void refusesCompoundingsWhichDependOnThePosition() {
        final JSONObject cpp = expected("refused compoundings");
        Map.of("simple then compounded", Compounding.SimpleThenCompounded, "compounded then simple",
                Compounding.CompoundedThenSimple).forEach((name, compounding) -> check.error(name, cpp.get(name),
                        () -> new InterpolatedZeroCurve<>(Linear.class, days(0, 90, 400),
                                new double[] { 0.01, 0.015, 0.02 }, act, new Calendar(), new Linear(), compounding,
                                Frequency.Semiannual)));
        check.assertNoDifference();
    }

    @Test
    public void spreadCurveOnALaterBase() {
        final JSONObject cpp = expected("spread curve on a later base");
        final RelinkableHandle<YieldTermStructure> base = new RelinkableHandle<>();
        final InterpolatedSpreadDiscountCurve<LogLinear> spread = new InterpolatedSpreadDiscountCurve<>(
                LogLinear.class, base, days(0, 365, 1095), new double[] { 1.0, 0.99, 0.96 }, new LogLinear());
        final Observer counter = () -> ++notified;
        spread.addObserver(counter);
        check.error("without base", cpp.get("without base"), () -> spread.discount(1.0));
        final YieldTermStructure zero = new InterpolatedZeroCurve<>(Linear.class, days(0, 730),
                new double[] { 0.02, 0.03 }, act);
        base.linkTo(zero);
        check.same("notified", cpp.get("notified"), () -> notified);
        check.date("max date", cpp.get("max date"), spread::maxDate);
        check.values("discount", cpp.get("discount"),
                () -> new double[] { spread.discount(0.5), spread.discount(1.5) });
        check.error("beyond the base", cpp.get("beyond the base"), () -> spread.discount(2.5, true));
        zero.enableExtrapolation();
        check.values("extrapolated", cpp.get("extrapolated"),
                () -> new double[] { spread.discount(2.5, true), spread.discount(4.0, true) });
        check.assertNoDifference();
    }

    @Test
    public void seasonalityInTheConstructor() {
        final JSONObject cpp = expected("inflation curves with a seasonality");
        final Date[] nodes = { new Date(1, 6, 2015), new Date(1, 9, 2016), new Date(1, 9, 2018) };
        final double[] rates = { 0.02, 0.025, 0.03 };
        final double[] factors = { 1.0030, 1.0010, 1.0050, 1.0030, 1.0050, 1.0070, 0.9990, 0.9990, 1.0050, 1.0030,
            1.0030, 0.9970 };
        final double[] moving = Arrays.copyOf(factors, 24);
        System.arraycopy(factors, 0, moving, 12, 12);
        moving[17] = 1.02;
        final Date start = new Date(1, 1, 2014);
        final Frequency monthly = Frequency.Monthly;
        final Seasonality seasonality = new MultiplicativePriceSeasonality(start, monthly, factors);
        final Seasonality kerkhof = new KerkhofSeasonality(start, factors);
        final Seasonality inconsistent = new MultiplicativePriceSeasonality(start, monthly, moving);

        zeroRates("zero", cpp, nodes, rates, seasonality);
        zeroRates("zero without", cpp, nodes, rates, null);
        zeroRates("zero kerkhof", cpp, nodes, rates, kerkhof);
        final InterpolatedYoYInflationCurve<Linear> yoy = new InterpolatedYoYInflationCurve<>(Linear.class, TODAY,
                nodes, rates, monthly, act, seasonality);
        check.values("yoy", cpp.get("yoy"), () -> dates().mapToDouble(yoy::yoyRate).toArray());
        check.value("yoy base rate", cpp.get("yoy base rate"), yoy::baseRate);
        check.error("yoy kerkhof", cpp.get("yoy kerkhof"), () -> new InterpolatedYoYInflationCurve<>(Linear.class,
                TODAY, nodes, rates, monthly, act, kerkhof, new Linear()).yoyRate(new Date(20, 2, 2016)));

        check.error("zero inconsistent", cpp.get("zero inconsistent"), () -> new InterpolatedZeroInflationCurve<>(
                Linear.class, TODAY, nodes, rates, monthly, act, inconsistent));
        check.error("yoy inconsistent", cpp.get("yoy inconsistent"), () -> new InterpolatedYoYInflationCurve<>(
                Linear.class, TODAY, nodes, rates, monthly, act, inconsistent));
        check.error("piecewise zero inconsistent", cpp.get("piecewise zero inconsistent"),
                () -> new PiecewiseZeroInflationCurve<>(Linear.class, TODAY, nodes[0], monthly, act, List.of(),
                        inconsistent, 1.0e-14, new Linear()));
        check.error("piecewise yoy inconsistent", cpp.get("piecewise yoy inconsistent"),
                () -> new PiecewiseYoYInflationCurve<>(Linear.class, TODAY, nodes[0], 0.02, monthly, act, List.of(),
                        inconsistent, 1.0e-12, new Linear()));

        final InterpolatedZeroInflationCurve<Linear> plain = new InterpolatedZeroInflationCurve<>(Linear.class, TODAY,
                nodes, rates, monthly, act);
        check.date("base date", cpp.get("base date"), plain::baseDate);
        check.error("base rate", cpp.get("base rate"), plain::baseRate);
        check.same("calendar", cpp.get("calendar"), () -> plain.calendar().empty());
        check.error("factors missing", cpp.get("factors missing"),
                () -> new MultiplicativePriceSeasonality(start, monthly, new double[0]));
        check.error("seven factors", cpp.get("seven factors"),
                () -> new MultiplicativePriceSeasonality(start, monthly, Arrays.copyOf(factors, 7)));
        check.error("annual factors", cpp.get("annual factors"),
                () -> new MultiplicativePriceSeasonality(start, Frequency.Annual, factors));
        check.error("24 kerkhof factors", cpp.get("24 kerkhof factors"),
                () -> new KerkhofSeasonality(start, moving).seasonalityFactor(new Date(1, 9, 2015)));
        check.assertNoDifference();
    }

    private static Stream<Date> dates() {
        return Stream.of(new Date(1, 9, 2015), new Date(20, 2, 2016), new Date(1, 7, 2018));
    }

    private void zeroRates(final String name, final JSONObject cpp, final Date[] nodes, final double[] rates,
            final Seasonality seasonality) {
        final InterpolatedZeroInflationCurve<Linear> curve = new InterpolatedZeroInflationCurve<>(Linear.class, TODAY,
                nodes, rates, Frequency.Monthly, act, seasonality);
        check.values(name, cpp.get(name), () -> dates().mapToDouble(curve::zeroRate).toArray());
    }
}
