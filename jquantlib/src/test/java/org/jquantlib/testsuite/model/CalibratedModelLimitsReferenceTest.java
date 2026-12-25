package org.jquantlib.testsuite.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.CompositeConstraint;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.model.CalibratedModel;
import org.jquantlib.model.CalibrationHelper;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.Parameter;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link CalibratedModel#calibrate} against C++: the outcome, how many evaluations it took and the errors that are
 * left, the bounds of its constraint and what it refuses. References:
 * {@code migration-harness/cpp/probes/python/models_calibration.cpp} and
 * {@code migration-harness/cpp/probes/model/calibrated_model_limits_probe.cpp}.
 */
public class CalibratedModelLimitsReferenceTest {

    /** Every parameter moves the sum in the same way. */
    private static final class ToyModel extends CalibratedModel {
        ToyModel(final double[] start) {
            super(start.length);
            for (int i = 0; i < start.length; i++) {
                arguments_.set(i, new ConstantParameter(start[i], new NoConstraint()));
            }
        }

        double sum() {
            double sum = 0.0;
            for (final Parameter argument : arguments_) {
                sum += argument.get(0.0);
            }
            return sum;
        }
    }

    private static double[] doubles(final JSONArray values) {
        final double[] result = new double[values.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.getDouble(i);
        }
        return result;
    }

    private static boolean[] fixed(final JSONArray values) {
        final boolean[] result = new boolean[values.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.getInt(i) == 1;
        }
        return result;
    }

    private static void compare(final ReferenceCheck check, final JSONObject c, final CalibratedModel model,
            final List<CalibrationHelper> helpers, final EndCriteria endCriteria, final Constraint constraint,
            final double tolerance) {
        final String name = c.getString("name");
        try {
            model.calibrate(helpers, new LevenbergMarquardt(), endCriteria, constraint,
                    doubles(c.getJSONArray("weights")), fixed(c.getJSONArray("fixed")));
        } catch (final RuntimeException e) {
            check.same(name + " calibrates", "yes", e::toString);
            return;
        }
        final Array params = model.params();
        check.values(name + " parameters", c.getJSONArray("params"), tolerance, () -> params.$);
        check.same(name + " end criteria", c.get("end_criteria"), () -> model.endCriteria().ordinal());
        check.same(name + " evaluations", c.get("function_evaluation"), model::functionEvaluation);
        check.value(name + " value", c.get("value"), tolerance, () -> model.value(params, helpers));
    }

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("python/models_calibration");
        final ReferenceCheck check = new ReferenceCheck();
        for (final Object o : (JSONArray) reference.getCase("toy").expectedRaw()) {
            final JSONObject c = (JSONObject) o;
            final ToyModel model = new ToyModel(doubles(c.getJSONArray("start")));
            final List<CalibrationHelper> helpers = new ArrayList<>();
            for (final double target : doubles(c.getJSONArray("targets"))) {
                helpers.add(() -> target - model.sum());
            }
            compare(check, c, model, helpers, new EndCriteria(1000, 100, 1e-12, 1e-12, 1e-12),
                    c.isNull("upper") ? new NoConstraint() : new BoundaryConstraint(-1.0, c.getDouble("upper")),
                    1.0e-12);
            check.values(c.getString("name") + " errors", c.get("problem_values"), () -> model.problemValues().$);
        }
        for (final Object o : (JSONArray) reference.getCase("vasicek").expectedRaw()) {
            final JSONObject c = (JSONObject) o;
            final double[] start = doubles(c.getJSONArray("start"));
            final double r0 = c.getDouble("r0");
            final Vasicek model = new Vasicek(r0, start[0], start[1], start[2], start[3]);
            final double[] maturities = doubles(c.getJSONArray("maturities"));
            final double[] prices = doubles(c.getJSONArray("prices"));
            final List<CalibrationHelper> helpers = new ArrayList<>();
            for (int i = 0; i < prices.length; i++) {
                final double maturity = maturities[i];
                final double price = prices[i];
                helpers.add(() -> model.discountBond(0.0, maturity, r0) / price - 1.0);
            }
            check.value(c.getString("name") + " start value", c.get("start_value"),
                    () -> model.value(model.params(), helpers));
            // 1e-8: the last bit of one price moves the parameters that C++ finds by up to 3e-9
            compare(check, c, model, helpers, new EndCriteria(1000, 500, 1e-8, 1e-8, 1e-8), new NoConstraint(),
                    1.0e-8);
            // An error is a ratio of prices minus 1, so the ratios are compared: C++ moves them by up to 2.7e-12 when a
            // price or a start value changes in its last bit.
            final double[] ratios = Arrays.stream(doubles(c.getJSONArray("problem_values"))).map(e -> 1.0 + e).toArray();
            check.values(c.getString("name") + " price ratios", new JSONArray(ratios), 1.0e-11,
                    () -> Arrays.stream(model.problemValues().$).map(e -> 1.0 + e).toArray());
        }
        check.assertNoDifference();
    }

    @Test
    public void boundsAndErrorsMatchCpp() {
        final ReferenceReader reference = ReferenceReader.load("model/calibrated_model_limits");
        final ReferenceCheck check = new ReferenceCheck();
        final Vasicek vasicek = new Vasicek(0.02, 0.1, 0.05, 0.01, 0.0);
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                new FlatForward(new Date(15, Month.January, 2024), 0.03, new Actual365Fixed()));
        final HestonModel heston = new HestonModel(new HestonProcess(curve, curve,
                new Handle<Quote>(new SimpleQuote(100.0)), 0.04, 1.5, 0.05, 0.3, -0.7));
        bounds(check, reference, "vasicek", vasicek.constraint(), vasicek.params());
        bounds(check, reference, "vasicek_and_boundary",
                new CompositeConstraint(vasicek.constraint(), new BoundaryConstraint(-0.5, 0.75)), vasicek.params());
        bounds(check, reference, "heston", heston.constraint(), heston.params());
        check.same("not a number is positive", reference.getCase("positive_nan").expectedRaw(),
                () -> new PositiveConstraint().test(new Array(new double[] {Double.NaN})));

        final JSONObject errors = (JSONObject) reference.getCase("errors").expectedRaw();
        final List<CalibrationHelper> helpers = Collections.nCopies(5, () -> 0.0);
        final EndCriteria criteria = new EndCriteria(100, 10, 1e-8, 1e-8, 1e-8);
        final LevenbergMarquardt method = new LevenbergMarquardt();
        final Constraint none = new NoConstraint();
        check.error("no instruments", errors.get("no_instruments"),
                () -> vasicek.calibrate(List.of(), method, criteria, none, null));
        check.error("weights", errors.get("weights"),
                () -> vasicek.calibrate(helpers, method, criteria, none, new double[] {1.0}));
        check.error("fixed parameters", errors.get("fixed"),
                () -> vasicek.calibrate(helpers, method, criteria, none, null, new boolean[] {true}));
        check.error("too few parameters", errors.get("params_too_small"), () -> vasicek.setParams(new Array(3)));
        check.error("too many parameters", errors.get("params_too_big"), () -> vasicek.setParams(new Array(5)));
        check.assertNoDifference();
    }

    private static void bounds(final ReferenceCheck check, final ReferenceReader reference, final String name,
            final Constraint constraint, final Array params) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        check.values(name + " upper", cpp.getJSONArray("upper"), () -> constraint.upperBound(params).$);
        check.values(name + " lower", cpp.getJSONArray("lower"), () -> constraint.lowerBound(params).$);
    }
}
