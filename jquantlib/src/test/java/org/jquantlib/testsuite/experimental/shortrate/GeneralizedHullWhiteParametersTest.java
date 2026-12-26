/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.shortrate;

import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.shortrate.GeneralizedHullWhite;
import org.jquantlib.experimental.shortrate.LinearFlat;
import org.jquantlib.experimental.shortrate.LinearFlatInterpolation;
import org.jquantlib.instruments.DiscretizedDiscountBond;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.TimeGrid;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The parameters of the generalized Hull-White model before and after they are changed, its tree, and the linear
 * interpolation that is flat outside of its points, against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/shortrate/generalized_hull_white_parameters_probe.cpp}.
 */
public class GeneralizedHullWhiteParametersTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/shortrate/generalized_hull_white_parameters");
    private static final double[] TIMES = {0.0, 0.5, 1.0, 1.7, 3.0, 8.0};
    private static final double[] SPEED = {0.05, 0.08, 0.06};
    private static final double[] VOL = {0.01, 0.014};
    private static final double[] VOL_OF_LOG = {0.2, 0.25};

    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final List<Date> one = List.of(today);
    private final List<Date> two = List.of(today, today.add(730));
    private final List<Date> three = List.of(today, today.add(365), today.add(1095));
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.04, new Actual365Fixed()));
    }

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static double[] list(final Array a) {
        return IntStream.range(0, a.size()).mapToDouble(a::get).toArray();
    }

    private void numbers(final String what, final JSONObject cpp, final GeneralizedHullWhite model) {
        check.values(what + " params", cpp.get("params"), () -> list(model.params()));
        check.same(what + " fixed reversion", cpp.get("fixed reversion").toString(),
                () -> new JSONArray(model.fixedReversion()).toString());
        check.value(what + " a", cpp.get("a"), model::a);
        check.value(what + " sigma", cpp.get("sigma"), model::sigma);
        check.values(what + " speed", cpp.get("speed"),
                () -> DoubleStream.of(TIMES).map(t -> model.speed().op(t)).toArray());
        check.values(what + " vol", cpp.get("vol"),
                () -> DoubleStream.of(TIMES).map(t -> model.vol().op(t)).toArray());
        check.values(what + " discount bond", cpp.get("discount bond"), () -> new double[] {
                model.discountBond(0.0, 3.0, 0.03), model.discountBond(1.0, 5.0, 0.03)});
        check.value(what + " call", cpp.get("call"),
                () -> model.discountBondOption(Option.Type.Call, 0.9, 1.0, 4.0));
        check.value(what + " put", cpp.get("put"),
                () -> model.discountBondOption(Option.Type.Put, 0.9, 1.0, 4.0));
        check.value(what + " short rate", cpp.get("short rate"), () -> model.HWdynamics().shortRate(2.0, 0.01));
        check.value(what + " variable", cpp.get("variable"), () -> model.HWdynamics().variable(2.0, 0.05));
        final DiscretizedDiscountBond bond = new DiscretizedDiscountBond();
        bond.initialize(model.tree(new TimeGrid(4.0, 16)), 4.0);
        bond.rollback(1.0);
        check.values(what + " on the tree", cpp.get("on the tree"), () -> list(bond.values()));
        bond.rollback(0.0);
        check.value(what + " at the root", cpp.get("at the root"), () -> bond.values().get(0));
    }

    private void changed(final String name, final GeneralizedHullWhite model) {
        numbers(name + " before", expected(name).getJSONObject("before"), model);
        final Array params = model.params();
        for (int i = 0; i < params.size(); ++i) {
            params.set(i, params.get(i) * (1.5 + 0.1 * i));
        }
        model.setParams(params);
        numbers(name + " after", expected(name).getJSONObject("after"), model);
        check.assertNoDifference();
    }

    @Test
    public void constantParameters() {
        changed("constant", new GeneralizedHullWhite(curve, 0.05, 0.01));
        changed("default", new GeneralizedHullWhite(curve));
        changed("one date", new GeneralizedHullWhite(curve, one, one, new double[] {0.05}, new double[] {0.01}));
    }

    @Test
    public void interpolatedParameters() {
        changed("linear flat", new GeneralizedHullWhite(curve, three, two, SPEED, VOL));
        changed("backward flat and linear",
                new GeneralizedHullWhite(curve, three, two, SPEED, VOL, new BackwardFlat(), new Linear()));
    }

    @Test
    public void transformedRate() {
        changed("lognormal", new GeneralizedHullWhite(curve, three, two, SPEED, VOL_OF_LOG, JQuantMath::log,
                JQuantMath::exp));
        changed("lognormal with traits", new GeneralizedHullWhite(curve, three, two, SPEED, VOL_OF_LOG,
                new LinearFlat(), new BackwardFlat(), JQuantMath::log, JQuantMath::exp));
    }

    @Test
    public void refused() {
        final JSONObject cpp = expected("refused");
        check.error("dynamics", cpp.get("dynamics"), () -> new GeneralizedHullWhite(curve).dynamics());
        check.error("speeds", cpp.get("speeds"),
                () -> new GeneralizedHullWhite(curve, three, two, new double[] {0.05}, VOL));
        check.error("volatilities", cpp.get("volatilities"),
                () -> new GeneralizedHullWhite(curve, three, two, SPEED, new double[] {0.01}));
        check.assertNoDifference();
    }

    private void values(final String what, final JSONObject cpp, final Interpolation i) {
        final double[] at = {-1.0, 0.0, 0.4, 1.0, 2.5, 4.0, 6.0};
        points(what + " value", cpp.get("value"), at, x -> i.op(x, true));
        points(what + " derivative", cpp.get("derivative"), at, x -> i.derivative(x, true));
        points(what + " second derivative", cpp.get("second derivative"), at, x -> i.secondDerivative(x, true));
        points(what + " primitive", cpp.get("primitive"), at, x -> i.primitive(x, true));
    }

    private void points(final String what, final Object cpp, final double[] at, final DoubleUnaryOperator f) {
        check.values(what, cpp, () -> DoubleStream.of(at).map(f).toArray());
    }

    @Test
    public void linearFlatInterpolation() {
        final JSONObject cpp = expected("linear flat interpolation");
        final Array x = new Array(new double[] {0.0, 1.0, 4.0});
        final Array y = new Array(new double[] {2.0, 3.0, 1.5});
        values("three points", cpp.getJSONObject("three points"), new LinearFlatInterpolation(x, y));
        values("factory", cpp.getJSONObject("factory"), new LinearFlat().interpolate(x, y));
        final Interpolation point =
                new LinearFlatInterpolation(new Array(new double[] {1.0}), new Array(new double[] {0.7}));
        points("one point", cpp.get("one point"), new double[] {0.0, 1.0, 3.0}, t -> point.op(t, true));
        check.error("outside", cpp.get("outside"), () -> new LinearFlatInterpolation(x, y).op(5.0));
        check.error("no point", cpp.get("no point"), () -> new LinearFlatInterpolation(new Array(0), new Array(0)));
        check.same("required points", cpp.get("required points"), () -> new LinearFlat().requiredPoints());
        check.same("global", cpp.get("global"), () -> new LinearFlat().global());
        check.assertNoDifference();
    }
}
