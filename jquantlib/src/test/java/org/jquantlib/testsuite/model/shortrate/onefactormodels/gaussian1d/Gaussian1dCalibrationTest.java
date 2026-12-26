/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.shortrate.onefactormodels.gaussian1d;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.MarkovFunctional;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.processes.MfStateProcess;
import org.jquantlib.processes.gsr.GsrProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Calibration of the one-factor Gaussian models, what they tell to their observers, and what they refuse. */
public class Gaussian1dCalibrationTest {

    private final ReferenceReader cpp = ReferenceReader.load("model/shortrate/gaussian1d_calibration");
    private final ReferenceCheck check = new ReferenceCheck();
    private final EndCriteria end = new EndCriteria(1000, 100, 1.0e-8, 1.0e-8, 1.0e-8);
    private final Date today = new Date(16, Month.September, 2015);
    private Date savedDate;
    private Handle< YieldTermStructure > curve;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static double[] filled(final int n, final double value) {
        final double[] result = new double[n];
        java.util.Arrays.fill(result, value);
        return result;
    }

    private List< Date > steps(final int n) {
        final List< Date > dates = new ArrayList<>();
        for ( int i = 1; i <= n; i++ ) {
            dates.add(new Target().advance(today, new Period(i, TimeUnit.Years)));
        }
        return dates;
    }

    private BlackCalibrationHelper helper(final int maturity, final int length, final double volatility,
            final Gaussian1dSwaptionEngine engine) {
        final IborIndex index = new Euribor(new Period(6, TimeUnit.Months), curve);
        final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
        final SwaptionHelper h = new SwaptionHelper(new Period(maturity, TimeUnit.Years),
                new Period(length, TimeUnit.Years), new Handle< Quote >(new SimpleQuote(volatility)), index,
                new Period(1, TimeUnit.Years), thirty360, new Actual360(), curve);
        h.setPricingEngine(engine);
        return h;
    }

    private List< BlackCalibrationHelper > helpers(final int n, final Gaussian1dModel model) {
        final Gaussian1dSwaptionEngine engine = new Gaussian1dSwaptionEngine(model, 64, 7.0, true, false);
        final double[] volatilities = { 0.25, 0.22, 0.20, 0.19 };
        final List< BlackCalibrationHelper > result = new ArrayList<>();
        for ( int i = 0; i < n; i++ ) {
            result.add(helper(i + 1, 5 - i, volatilities[i], engine));
        }
        return result;
    }

    private void values(final String name, final double relative, final Array calculated) {
        check.values(name, cpp.getCase(name).expectedRaw(), relative, () -> calculated.$);
    }

    private void refused(final String name, final Runnable f) {
        check.error(name, cpp.getCase(name).expectedRaw(), f);
    }

    /**
     * The optimizer stops at 1e-8. A change of the start values in the last bit moves the results of C++ by 1.4e-13
     * (volatilities one by one), 3.3e-12 (volatilities together) and 4.2e-11 (reversions).
     */
    @Test
    public void testGsrCalibration() {
        {
            final Gsr model = new Gsr(curve, steps(3), filled(4, 0.01), 0.02);
            final List< BlackCalibrationHelper > h = helpers(4, model);
            model.calibrateVolatilitiesIterative(h, new LevenbergMarquardt(), end);
            values("gsr, volatilities one by one", 1.0e-11, model.volatility());
            values("gsr, reversion stays", 1.0e-12, model.reversion());
            values("gsr, prices after the calibration", 1.0e-11,
                    new Array(h.stream().mapToDouble(BlackCalibrationHelper::modelValue).toArray()));
            values("gsr, parameters", 1.0e-11, model.params());
        }
        {
            final Gsr model = new Gsr(curve, steps(3), filled(4, 0.01), 0.02);
            model.calibrate(helpers(4, model), new LevenbergMarquardt(), end, new NoConstraint(), null,
                    model.FixedReversions());
            values("gsr, volatilities together", 1.0e-10, model.volatility());
        }
        {
            final Gsr model = new Gsr(curve, steps(1), filled(2, 0.008), filled(2, 0.02));
            model.calibrateReversionsIterative(helpers(2, model), new LevenbergMarquardt(), end);
            values("gsr, reversions one by one", 1.0e-9, model.reversion());
            values("gsr, volatilities stay", 1.0e-12, model.volatility());
        }
        check.assertNoDifference();
    }

    private static final class Counter implements Observer {
        private int n;

        Counter(final Observable observed) {
            observed.addObserver(this);
        }

        @Override
        public void update() {
            n++;
        }
    }

    @Test
    public void testGsrNotifications() {
        final SimpleQuote volatility = new SimpleQuote(0.01), reversion = new SimpleQuote(0.02);
        final RelinkableHandle< YieldTermStructure > moving = new RelinkableHandle<>(curve.currentLink());
        final Handle< Quote > v = new Handle<>(volatility);
        final Gsr model = new Gsr(moving, steps(1), List.of(v, v), new Handle< Quote >(reversion));
        final Counter process = new Counter(model.stateProcess()), ofModel = new Counter(model);
        final JSONArray expected = (JSONArray) cpp.getCase("gsr, who hears of").expectedRaw();
        final Runnable[] actions = { () -> model.zerobond(2.0, 1.0, 0.5), () -> volatility.setValue(0.011),
                () -> reversion.setValue(0.03), () -> moving.linkTo(new FlatForward(today, 0.02, new Actual365Fixed())),
                () -> model.setParams(new Array(new double[] { 0.01, 0.02, 0.03 })), () -> model.numeraireTime(50.0) };
        for ( int i = 0; i < actions.length; i++ ) {
            final JSONObject e = expected.getJSONObject(i);
            actions[i].run();
            final boolean processHeard = process.n > 0, modelHeard = ofModel.n > 0;
            check.same(e.getString("what") + ", process", e.get("process"), () -> processHeard);
            check.same(e.getString("what") + ", model", e.get("model"), () -> modelHeard);
            if ( i < 3 ) {
                model.zerobond(2.0, 1.0, 0.5);
            }
            process.n = 0;
            ofModel.n = 0;
        }
        flags("gsr, fixed reversions", model.FixedReversions());
        flags("gsr, fixed volatilities", model.FixedVolatilities());
        flags("gsr, move volatility", model.MoveVolatility(1));
        flags("gsr, move reversion", model.MoveReversion(0));
        refused("gsr, volatility that does not exist", () -> model.MoveVolatility(2));
        refused("gsr, reversion that does not exist", () -> model.MoveReversion(1));
        check.assertNoDifference();
    }

    private void flags(final String name, final boolean[] calculated) {
        final double[] d = new double[calculated.length];
        for ( int i = 0; i < d.length; i++ ) {
            d[i] = calculated[i] ? 1.0 : 0.0;
        }
        values(name, 1.0e-12, new Array(d));
    }

    @Test
    public void testGsrMessages() {
        final double[] two = filled(2, 0.01), three = filled(3, 0.01), one = { 1.0 }, r = { 0.02 };
        refused("gsr, no curve", () -> new Gsr(new Handle<>(), steps(1), two, 0.02));
        refused("gsr, step before today", () -> new Gsr(curve, List.of(today.sub(100)), two, 0.02));
        refused("gsr, steps that decrease", () -> new Gsr(curve, List.of(today.add(500), today.add(400)), three, 0.02));
        refused("gsr, too many volatilities", () -> new Gsr(curve, steps(1), three, 0.02));
        refused("gsr, too many reversions", () -> new Gsr(curve, steps(1), two, three));
        final GsrProcess process = new GsrProcess(one, two, r, 10.0);
        refused("gsr process, time", () -> process.time(today));
        refused("gsr process, after the measure", () -> process.variance(0.0, 0.0, 12.3456789));
        refused("gsr process, before today", () -> process.diffusion(-1.23456789, 0.0));
        refused("gsr process, G with w before t", () -> process.G(2.123456789, 1.123456789, 0.0));
        refused("gsr process, G after the measure", () -> process.G(2.123456789, 11.123456789, 0.0));
        refused("gsr process, volatilities", () -> new GsrProcess(one, new double[] { 0.01 }, r));
        refused("gsr process, reversions", () -> new GsrProcess(one, two, filled(3, 0.02)));
        refused("gsr process, times", () -> new GsrProcess(new double[] { 1.123456789, 1.0 }, three, r));
        refused("mf process, volatilities", () -> new MfStateProcess(0.02, one, new double[] { 0.01 }));
        refused("mf process, times", () -> new MfStateProcess(0.02, new double[] { 1.123456789, 1.0 }, three));
        refused("mf process, negative volatility",
                () -> new MfStateProcess(0.02, one, new double[] { 0.01, -0.0123456789 }));
        final String measure = "gsr process, forward measure time without one", time = "gsr process, time of a date";
        check.value(measure, cpp.getCase(measure).expectedRaw(), () -> new GsrProcess(one, two, r).getForwardMeasureTime());
        check.value(time, cpp.getCase(time).expectedRaw(),
                () -> new GsrProcess(one, two, r, 60.0, today, new Actual365Fixed()).time(today.add(73)));
        check.assertNoDifference();
    }

    private MarkovFunctional markov(final MarkovFunctional.ModelSettings settings, final List< Date > expiries,
            final Period... tenors) {
        final Handle< SwaptionVolatilityStructure > volatility = new Handle<>(
                new ConstantSwaptionVolatility(today, new Target(), BusinessDayConvention.ModifiedFollowing, 0.20,
                        new Actual365Fixed()));
        return new MarkovFunctional(curve, 0.01, steps(2), filled(3, 1.0), volatility, expiries, List.of(tenors),
                new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), curve), settings);
    }

    private MarkovFunctional markov(final MarkovFunctional.ModelSettings settings) {
        return markov(settings, steps(2), new Period(4, TimeUnit.Years), new Period(3, TimeUnit.Years));
    }

    /**
     * QuantLib v1.44.1 fixes the first volatility by default (markovfunctional.hpp:333-342,396-400).
     * Moving the 0.207 helper quote by one ulp in either direction moves the free volatilities by up to
     * 7.441e-7 and 4.040e-7 relative. Keep the tighter 1e-8 bound on the fit.
     */
    @Test
    public void testMarkovFunctionalCalibration() {
        for ( final boolean all : new boolean[] { false, true } ) {
            final MarkovFunctional model = markov(settings().withYGridPoints(16).withMarketRateAccuracy(1.0E-13));
            final Gaussian1dSwaptionEngine engine = new Gaussian1dSwaptionEngine(model, 32, 7.0, true, false);
            final double[] volatilities = { 0.209, 0.207, 0.205 };
            final List< BlackCalibrationHelper > h = new ArrayList<>();
            for ( int i = 0; i < 3; i++ ) {
                h.add(helper(i + 1, 2, volatilities[i], engine));
            }
            model.setParams(new Array(new double[] { 1.0, 0.9, 1.1 }));
            if ( !all ) {
                values("markov, implied volatilities", 1.0e-10, new Array(
                        h.stream().mapToDouble(x -> x.impliedVolatility(x.modelValue(), 1.0e-10, 1000, 0.001, 3.0))
                                .toArray()));
            }
            model.setParams(new Array(filled(3, 1.0)));
            if ( all ) {
                model.calibrate(h, new LevenbergMarquardt(), end, new NoConstraint(), null, new boolean[3]);
                final String moves = "markov, the first volatility moves when all are free";
                check.same(moves, cpp.getCase(moves).expectedRaw(), () -> model.volatility().get(0) != 1.0);
            } else {
                model.calibrate(h, new LevenbergMarquardt(), end);
                final String fixed = "markov, the first volatility is fixed";
                check.same(fixed + "[0]", cpp.getCase(fixed).expectedArray().get(0), () -> model.volatility().get(0));
                values(fixed, 1.0e-8, model.volatility());
            }
        }
        final MarkovFunctional model = markov(new MarkovFunctional.ModelSettings().withYGridPoints(16));
        model.setParams(new Array(new double[] { 1.0, 1.1, 1.2 }));
        values("markov, parameters", 1.0e-12, model.params());
        refused("markov, too few parameters", () -> model.setParams(new Array(new double[] { 1.0, 1.1 })));
        refused("markov, too many parameters",
                () -> model.setParams(new Array(new double[] { 1.0, 1.1, 1.2, 1.3 })));
        check.assertNoDifference();
    }

    private static MarkovFunctional.ModelSettings settings() {
        return new MarkovFunctional.ModelSettings();
    }

    private void refusedSettings(final String name, final MarkovFunctional.ModelSettings settings) {
        refused("markov, " + name, () -> markov(settings));
    }

    @Test
    public void testMarkovFunctionalMessages() {
        refusedSettings("no grid point", settings().withYGridPoints(0));
        refusedSettings("standard deviations", settings().withYStdDevs(-1.23456789));
        refusedSettings("no integration point", settings().withGaussHermitePoints(0));
        refusedSettings("digital gap", settings().withDigitalGap(-1.23456789E-5));
        refusedSettings("accuracy", settings().withMarketRateAccuracy(-1.23456789E-7));
        refusedSettings("lower bound with Kahale", settings().withLowerRateBound(0.0123456789));
        refusedSettings("bounds", settings().withUpperRateBound(-0.0123456789));
        refusedSettings("no factory", settings().withAdjustments(MarkovFunctional.CUSTOM_SMILE));
        refusedSettings("three smiles", settings().withAdjustments(
                MarkovFunctional.CUSTOM_SMILE | MarkovFunctional.KAHALE_SMILE | MarkovFunctional.SABR_SMILE));
        final Period three = new Period(3, TimeUnit.Years), four = new Period(4, TimeUnit.Years);
        refused("markov, sizes", () -> markov(settings(), steps(2), four));
        refused("markov, no expiry", () -> markov(settings(), List.of()));
        final Date first = steps(1).get(0);
        refused("markov, expiry twice", () -> markov(settings(), List.of(first, first), four, three));
        final Handle< OptionletVolatilityStructure > volatility = new Handle<>(
                new ConstantOptionletVolatility(today, new Target(), BusinessDayConvention.ModifiedFollowing, 0.20,
                        new Actual365Fixed()));
        final IborIndex index = new Euribor(new Period(6, TimeUnit.Months), curve);
        final double[] twoVols = filled(2, 1.0), threeVols = filled(3, 1.0);
        refused("markov, no caplet expiry",
                () -> new MarkovFunctional(curve, 0.01, steps(1), twoVols, volatility, List.of(), index));
        refused("markov, caplet expiry twice",
                () -> new MarkovFunctional(curve, 0.01, steps(1), twoVols, volatility, List.of(first, first), index));
        refused("markov, step before today",
                () -> new MarkovFunctional(curve, 0.01, List.of(today.sub(100)), twoVols, volatility, steps(1), index));
        refused("markov, steps that decrease",
                () -> new MarkovFunctional(curve, 0.01, List.of(today.add(500), today.add(400)), threeVols, volatility,
                        steps(1), index));
        refused("markov, too many volatilities",
                () -> new MarkovFunctional(curve, 0.01, steps(1), threeVols, volatility, steps(1), index));
        refused("markov, no curve",
                () -> new MarkovFunctional(new Handle<>(), 0.01, steps(1), twoVols, volatility, steps(1), index));
        refused("markov, no caplet volatility", () -> new MarkovFunctional(curve, 0.01, steps(1), twoVols,
                new Handle< OptionletVolatilityStructure >(), steps(1), index));
        refused("markov, no swaption volatility", () -> new MarkovFunctional(curve, 0.01, steps(1), twoVols,
                new Handle< SwaptionVolatilityStructure >(), steps(1), List.of(four),
                new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), curve)));
        check.assertNoDifference();
    }

    @Test
    public void testMarkovFunctionalSettings() {
        final JSONObject expected = (JSONObject) cpp.getCase("settings, defaults").expectedRaw();
        final MarkovFunctional.ModelSettings s = settings();
        check.value("grid points", expected.get("yGridPoints"), () -> s.yGridPoints_);
        check.value("standard deviations", expected.get("yStdDevs"), () -> s.yStdDevs_);
        check.value("integration points", expected.get("gaussHermitePoints"), () -> s.gaussHermitePoints_);
        check.value("digital gap", expected.get("digitalGap"), () -> s.digitalGap_);
        check.value("accuracy", expected.get("marketRateAccuracy"), () -> s.marketRateAccuracy_);
        check.value("lower bound", expected.get("lowerRateBound"), () -> s.lowerRateBound_);
        check.value("upper bound", expected.get("upperRateBound"), () -> s.upperRateBound_);
        check.value("adjustments", expected.get("adjustments"), () -> s.adjustments_);
        final MarkovFunctional.ModelSettings given = new MarkovFunctional.ModelSettings(8, 5.0, 16, 1.0E-5, 1.0E-7,
                0.0, 2.0, MarkovFunctional.KAHALE_SMILE | MarkovFunctional.SMILE_EXPONENTIAL_EXTRAPOLATION,
                new double[] { 0.5, 1.0, 1.5 });
        final String messages = "markov, messages of a model";
        check.same(messages, cpp.getCase(messages).expectedRaw().toString(),
                () -> new JSONArray(markov(given).modelOutputs().messages_).toString());
        check.assertNoDifference();
    }
}
