/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
*/

package org.jquantlib.testsuite.termstructures.credit;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorAffineModel;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.DefaultDensityStructure;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.HazardRateStructure;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * Default-probability curves that give only a hazard rate or only a default density, and the bootstrap of a
 * deterministic hazard rate on top of an affine model. Expected values:
 * {@code migration-harness/cpp/probes/termstructures/credit/derived_default_curves_probe.cpp}.
 */
public class DerivedDefaultCurvesTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final double[] TIMES = {0.0, 0.3, 1.0, 2.2, 5.0, 12.0};

    private final ReferenceReader reference = ReferenceReader.load("termstructures/credit/derived_default_curves");
    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    private JSONObject expected(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private static final class HazardOnly extends HazardRateStructure {
        HazardOnly() {
            super(TODAY.clone(), new WeekendsOnly(), new Actual365Fixed());
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        protected double hazardRateImpl(final double t) {
            return 0.01 + 0.004 * t + 0.02 * Math.exp(-t);
        }
    }

    private static final class NoHazard extends HazardRateStructure {
        NoHazard() {
            super(TODAY.clone(), new WeekendsOnly(), new Actual365Fixed());
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }
    }

    private static final class DensityOnly extends DefaultDensityStructure {
        private final double level;

        DensityOnly(final double level) {
            super(TODAY.clone(), new WeekendsOnly(), new Actual365Fixed());
            this.level = level;
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        protected double defaultDensityImpl(final double t) {
            return level * Math.exp(-0.05 * t);
        }
    }

    private void values(final String name, final JSONObject cpp, final double[] times, final DoubleUnaryOperator f) {
        final double[] values = new double[times.length];
        for (int i = 0; i < times.length; i++) {
            values[i] = f.applyAsDouble(times[i]);
        }
        final String quantity = name.substring(name.lastIndexOf('/') + 1);
        check.values(name, cpp.getJSONArray(quantity), () -> values);
    }

    private void curve(final String name, final DefaultProbabilityTermStructure curve) {
        final double[] times = {0.0, 0.25, 1.0, 2.7, 5.0, 10.0, 30.0};
        values(name + "/survival", expected(name), times, curve::survivalProbability);
        values(name + "/density", expected(name), times, curve::defaultDensity);
        values(name + "/hazard", expected(name), times, curve::hazardRate);
    }

    @Test
    public void survivalProbabilityFromTheHazardRate() {
        curve("hazard rate only", new HazardOnly());
        check.error("no hazard rate", expected("no hazard rate").get("error"), () -> new NoHazard().survivalProbability(1.0));
        check.assertNoDifference();
    }

    @Test
    public void survivalProbabilityFromTheDefaultDensity() {
        curve("density only", new DensityOnly(0.02));
        curve("density above one", new DensityOnly(0.6));
        check.assertNoDifference();
    }

    private static List<DefaultProbabilityHelper> helpers(final List<SimpleQuote> quotes) {
        final Handle<YieldTermStructure> discount =
                new Handle<>(new FlatForward(0, new WeekendsOnly(), 0.03, new Actual365Fixed()));
        final double[] spreads = {0.01, 0.0105, 0.012, 0.013, 0.0145};
        final int[] months = {6, 12, 36, 60, 120};
        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        for (int i = 0; i < spreads.length; i++) {
            quotes.add(new SimpleQuote(spreads[i]));
            helpers.add(new SpreadCdsHelper(new Handle<Quote>(quotes.get(i)), new Period(months[i], TimeUnit.Months), 0,
                    new WeekendsOnly(), Frequency.Quarterly, BusinessDayConvention.Following,
                    DateGeneration.Rule.CDS2015, new Actual360(), 0.4, discount));
        }
        return helpers;
    }

    private void describe(final String name, final JSONObject cpp, final PiecewiseDefaultCurve<?> curve) {
        check.date(name + "/max date", cpp.get("max_date"), curve::maxDate);
        check.dates(name + "/dates", cpp.getJSONArray("dates"), () -> List.of(curve.dates()));
        check.values(name + "/data", cpp.getJSONArray("data"), curve::data);
        check.values(name + "/times", cpp.getJSONArray("times"), curve::times);
        values(name + "/survival", cpp, TIMES, t -> curve.survivalProbability(t, true));
        values(name + "/density", cpp, TIMES, t -> curve.defaultDensity(t, true));
        values(name + "/hazard", cpp, TIMES, t -> curve.hazardRate(t, true));
        values(name + "/conditional", cpp, TIMES, t -> curve.conditionalSurvivalProbability(t, t + 1.5, 0.02, true));
        check.value(name + "/conditional by date", cpp.get("conditional by date"),
                () -> curve.conditionalSurvivalProbability(TODAY.add(365), TODAY.add(730), 0.02));
    }

    private <I extends Interpolator> void affine(final String name, final Class<I> interpolator,
            final OneFactorAffineModel model) {
        final List<SimpleQuote> quotes = new ArrayList<>();
        final List<DefaultProbabilityHelper> helpers = helpers(quotes);
        final PiecewiseDefaultCurve<I> curve =
                new PiecewiseDefaultCurve<>(interpolator, TODAY.clone(), helpers, new Actual365Fixed(), model);
        final JSONObject cpp = expected(name);
        describe(name + "/before", cpp.getJSONObject("before"), curve);
        quotes.get(2).setValue(0.0123);
        describe(name + "/requoted", cpp.getJSONObject("requoted"), curve);
        check.error(name + "/past", cpp.getJSONObject("past").get("error"), () -> curve.conditionalSurvivalProbability(2.0, 1.0, 0.02, true));
        check.error(name + "/after the last date", cpp.getJSONObject("after the last date").get("error"),
                () -> curve.conditionalSurvivalProbability(1.0, 30.0, 0.02));
    }

    @Test
    public void hazardRateOnTopOfAnAffineModel() {
        affine("cox-ingersoll-ross, backward flat", BackwardFlat.class, new CoxIngersollRoss(0.002, 0.003, 0.4, 0.02));
        affine("cox-ingersoll-ross, linear", Linear.class, new CoxIngersollRoss(0.002, 0.003, 0.4, 0.02));
        affine("vasicek, backward flat", BackwardFlat.class, new Vasicek(0.05, 0.3, 0.004, 0.002));
        affine("more than the market", BackwardFlat.class, new CoxIngersollRoss(0.2, 0.3, 0.4, 0.02));
        check.assertNoDifference();
    }
}
