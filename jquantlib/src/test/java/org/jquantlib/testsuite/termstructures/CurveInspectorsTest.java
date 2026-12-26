/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.commodities.CommodityCurve;
import org.jquantlib.experimental.commodities.CommodityType;
import org.jquantlib.experimental.commodities.UnitOfMeasure;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.math.interpolations.CubicInterpolation.BoundaryCondition;
import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface.Extrapolation;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedSimpleZeroCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The inspectors of interpolated yield curves, the jumps of a curve seen through a handle, the curve of an index, the
 * nodes of a commodity curve, and a fixed local volatility surface with an interpolation of the caller, against C++.
 * Reference: {@code migration-harness/cpp/probes/termstructures/curve_inspectors_probe.cpp}.
 */
public class CurveInspectorsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/curve_inspectors");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final DayCounter DC = new Actual365Fixed();
    private static final Date[] DATES = {TODAY, TODAY.add(200), TODAY.add(700), TODAY.add(1500)};
    private static final double[] RATES = {0.01, 0.015, 0.02, 0.0175};

    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static Object expected(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    @Test
    public void ratesOfCurves() {
        final JSONObject cpp = (JSONObject) expected("rates of curves");
        check.values("discounts", cpp.get("discounts"), () -> new InterpolatedDiscountCurve<>(LogLinear.class, DATES,
                new double[] {1.0, 0.99, 0.96, 0.9}, DC).discounts());
        check.values("forwards", cpp.get("forwards"),
                () -> new InterpolatedForwardCurve<>(BackwardFlat.class, DATES, RATES, DC).forwards());
        check.values("zero rates", cpp.get("zero rates"),
                () -> new InterpolatedZeroCurve<>(Linear.class, DATES, RATES, DC).zeroRates());
        check.values("zero rates of another compounding", cpp.get("zero rates of another compounding"),
                () -> new InterpolatedZeroCurve<>(Linear.class, DATES, RATES, DC, null, new Linear(),
                        Compounding.Compounded, Frequency.Semiannual).zeroRates());
        check.values("simple zero rates", cpp.get("simple zero rates"),
                () -> new InterpolatedSimpleZeroCurve<>(Linear.class, DATES, RATES, DC).zeroRates());
        check.assertNoDifference();
    }

    @Test
    public void jumpsAndCurveOfAnIndex() {
        @SuppressWarnings("unchecked")
        final Handle<Quote>[] jumps =
                new Handle[] {new Handle<Quote>(new SimpleQuote(0.999)), new Handle<Quote>(new SimpleQuote(0.998))};
        final Handle<YieldTermStructure> curve = new Handle<>(
                new InterpolatedZeroCurve<>(Linear.class, DATES, RATES, DC, new Target(), jumps, null));
        final JSONObject cpp = (JSONObject) expected("jumps");
        check.dates("jump dates", cpp.get("dates"), () -> List.of(curve.currentLink().jumpDates()));
        check.values("jump times", cpp.get("times"), () -> curve.currentLink().jumpTimes());
        final BMAIndex bma = new BMAIndex(curve);
        final Euribor6M euribor = new Euribor6M(curve);
        check.values("curve of an index", expected("curve of an index"),
                () -> new double[] {bma.forwardingTermStructure().currentLink().discount(1.5),
                        euribor.forwardingTermStructure().currentLink().discount(1.5)});
        check.same("index without a curve", expected("index without a curve").toString(),
                () -> new JSONArray(List.of(new BMAIndex().forwardingTermStructure().empty(),
                        new Euribor6M().forwardingTermStructure().empty())).toString());
        check.assertNoDifference();
    }

    @Test
    public void commodityNodes() {
        final CommodityCurve curve = new CommodityCurve("curve", new CommodityType("oil", "OIL"), new USDCurrency(),
                new UnitOfMeasure("barrel", "BBL", UnitOfMeasure.Type.Volume), new Target(), List.of(DATES),
                List.of(40.0, 42.0, 45.0, 41.0));
        final JSONArray cpp = (JSONArray) expected("commodity nodes");
        check.same("size", cpp.length(), () -> curve.nodes().size());
        for (int i = 0; i < cpp.length(); ++i) {
            final int node = i;
            check.date("date " + i, cpp.getJSONArray(i).get(0), () -> curve.nodes().get(node).first());
            check.value("price " + i, cpp.getJSONArray(i).get(1), () -> curve.nodes().get(node).second());
        }
        check.assertNoDifference();
    }

    @Test
    public void localVolatilityWithAnotherInterpolation() {
        final double[] times = {0.5, 1.0, 2.0};
        final double[] strikes = {80.0, 90.0, 100.0, 115.0, 130.0};
        final Matrix vols = new Matrix(5, 3);
        for (int i = 0; i < 5; ++i) {
            for (int j = 0; j < 3; ++j) {
                vols.set(i, j, 0.2 + 0.01 * (i - 2.0) * (i - 2.0) + 0.02 * j - 0.003 * i * j);
            }
        }
        final FixedLocalVolSurface surface = new FixedLocalVolSurface(TODAY, times, strikes, vols, DC,
                Extrapolation.InterpolatorDefaultExtrapolation, Extrapolation.ConstantExtrapolation);
        final AtomicInteger notifications = new AtomicInteger();
        final Observer flag = notifications::incrementAndGet;
        surface.addObserver(flag);
        final JSONObject cpp = (JSONObject) expected("local volatility");
        check.values("linear", cpp.get("linear"), () -> values(surface));
        surface.setInterpolation(new Cubic(DerivativeApprox.Spline, false, BoundaryCondition.SecondDerivative, 0.0,
                BoundaryCondition.SecondDerivative, 0.0));
        check.values("spline", cpp.get("spline"), () -> values(surface));
        surface.setInterpolation(new BackwardFlat());
        check.values("backward flat", cpp.get("backward flat"), () -> values(surface));
        surface.setInterpolation(new Linear());
        check.values("linear again", cpp.get("linear again"), () -> values(surface));
        check.same("notifications", cpp.get("notifications"), notifications::get);
        check.assertNoDifference();
    }

    private static double[] values(final FixedLocalVolSurface surface) {
        final List<Double> values = new ArrayList<>();
        for (final double t : new double[] {0.25, 0.5, 0.8, 1.7, 2.5}) {
            for (final double k : new double[] {70.0, 85.0, 97.5, 120.0, 150.0}) {
                values.add(surface.localVol(t, k, true));
            }
        }
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }
}
