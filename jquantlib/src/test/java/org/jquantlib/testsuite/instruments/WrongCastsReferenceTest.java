/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.function.DoubleSupplier;
import java.util.function.ToDoubleFunction;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.callablebonds.CallableBond;
import org.jquantlib.instruments.ContinuousPartialFixedLookbackOption;
import org.jquantlib.instruments.ContinuousPartialFloatingLookbackOption;
import org.jquantlib.instruments.FloatingTypePayoff;
import org.jquantlib.instruments.Forward;
import org.jquantlib.instruments.ForwardTypePayoff;
import org.jquantlib.instruments.ImpliedVolatilityHelper;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MultiAssetOption;
import org.jquantlib.instruments.NullPayoff;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.instruments.TypePayoff;
import org.jquantlib.instruments.VanillaForwardPayoff;
import org.jquantlib.instruments.VanillaSwingOption;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.Before;
import org.junit.Test;

/**
 * Instruments with a payoff or an exercise of another class than the one they cast it to, and engines that give the
 * results of another instrument. Reference: {@code migration-harness/cpp/probes/instruments/wrong_casts_probe.cpp}.
 */
public class WrongCastsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/wrong_casts");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date YEAR = TODAY.add(365);
    private static final DayCounter DC = new Actual365Fixed();

    private final ReferenceCheck check = new ReferenceCheck();
    private final PlainVanillaPayoff plain = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private final FloatingTypePayoff floating = new FloatingTypePayoff(Option.Type.Call);
    private final Exercise european = new EuropeanExercise(YEAR);
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<>(new FlatForward(TODAY, 0.03, DC));
    }

    /** Accepts everything and gives the value 1.5, and a delta if there is one. */
    private static final class TestEngine<A extends Instrument.Arguments, R extends Instrument.Results>
            extends GenericEngine<A, R> {
        TestEngine(final A arguments, final R results) {
            super(arguments, results);
        }

        @Override
        public void calculate() {
            if (results_ instanceof Instrument.ResultsImpl results) {
                results.value = 1.5;
            }
            if (results_ instanceof OneAssetOption.ResultsImpl results) {
                results.greeks().delta = 0.25;
            } else if (results_ instanceof MultiAssetOption.ResultsImpl results) {
                results.greeks().delta = 0.25;
            }
        }
    }

    private static final class OtherResults implements Instrument.Results {
        @Override
        public void reset() {
            // nothing
        }
    }

    private static final class TestForward extends Forward {
        TestForward(final Payoff payoff, final Handle<YieldTermStructure> curve) {
            super(DC, new NullCalendar(), BusinessDayConvention.Following, 0, payoff, new Date(16, 9, 2015),
                    new Date(16, 9, 2016), curve);
        }

        @Override
        public double spotValue() {
            return 100.0;
        }

        @Override
        public double spotIncome(final Handle<YieldTermStructure> incomeDiscountCurve) {
            return 4.0;
        }

        @Override
        public void performCalculations() {
            underlyingSpotValue = spotValue();
            underlyingIncome = spotIncome(incomeDiscountCurve);
            super.performCalculations();
        }
    }

    private static final class SpreadResultsEngine
            extends GenericEngine<CallableBond.CallableBondArgumentsImpl, Instrument.ResultsImpl> {
        SpreadResultsEngine() {
            super(new CallableBond.CallableBondArgumentsImpl(), new Instrument.ResultsImpl());
        }

        @Override
        public void calculate() {
            results_.value = 100.0 - 1000.0 * arguments_.spread;
        }
    }

    private static final class TestCallableBond extends CallableBond {
        TestCallableBond(final Date issue, final Date maturity) {
            super(0, maturity, new NullCalendar(), DC, 100.0, issue);
            frequency_ = Frequency.Once;
            setSingleRedemption(100.0, 100.0, maturity);
        }
    }

    @Test
    public void swingOptions() {
        swing("plain payoff", plain, 2);
        swing("forward payoff", new VanillaForwardPayoff(Option.Type.Call, 100.0), 2);
        swing("floating payoff", floating, 2);
        swing("null payoff", new NullPayoff(), 2);
        swing("no payoff", null, 2);
        swing("null payoff, too many rights", new NullPayoff(), 3);
        swing("plain payoff, too many rights", plain, 3);
        check.assertNoDifference();
    }

    private void swing(final String name, final Payoff payoff, final int rights) {
        compare("swing option, " + name, () -> {
            final VanillaSwingOption option = new VanillaSwingOption(payoff,
                    new SwingExercise(new Date[] {TODAY.add(100), YEAR}), 0, rights);
            option.setPricingEngine(
                    new TestEngine<>(new VanillaSwingOption.ArgumentsImpl(), new VanillaSwingOption.ResultsImpl()));
            return option.NPV();
        });
    }

    @Test
    public void lookbackOptions() {
        lookback("European", european);
        lookback("American", new AmericanExercise(TODAY, YEAR));
        lookback("Bermudan", new BermudanExercise(new Date[] {TODAY.add(100), YEAR}));
        check.assertNoDifference();
    }

    private void lookback(final String name, final Exercise exercise) {
        for (final boolean late : new boolean[] {false, true}) {
            final String when = name + (late ? ", late" : "");
            final Date date = late ? YEAR.add(1) : TODAY.add(100);
            compare("partial fixed lookback, " + when, () -> {
                final ContinuousPartialFixedLookbackOption option =
                        new ContinuousPartialFixedLookbackOption(date, plain, exercise);
                option.setPricingEngine(new TestEngine<>(new ContinuousPartialFixedLookbackOption.ArgumentsImpl(),
                        new ContinuousPartialFixedLookbackOption.ResultsImpl()));
                return option.NPV();
            });
            for (final TypePayoff payoff : new TypePayoff[] {floating, plain}) {
                compare("partial floating lookback, " + when + (payoff == plain ? ", plain payoff" : ""), () -> {
                    final ContinuousPartialFloatingLookbackOption option =
                            new ContinuousPartialFloatingLookbackOption(100.0, 1.5, date, payoff, exercise);
                    option.setPricingEngine(
                            new TestEngine<>(new ContinuousPartialFloatingLookbackOption.ArgumentsImpl(),
                                    new ContinuousPartialFloatingLookbackOption.ResultsImpl()));
                    return option.NPV();
                });
            }
        }
    }

    @Test
    public void forwards() {
        forward("forward payoff", new ForwardTypePayoff(Position.Long, 95.0));
        forward("plain payoff", plain);
        forward("no payoff", null);
        check.assertNoDifference();
    }

    private void forward(final String name, final Payoff payoff) {
        compare("forward, " + name + ", NPV", () -> new TestForward(payoff, curve).NPV());
        compare("forward, " + name + ", forward value", () -> new TestForward(payoff, curve).forwardValue());
        compare("forward, " + name + ", no curve", () -> new TestForward(payoff, new Handle<>()).NPV());
        compare("forward, " + name + ", implied yield", () -> new TestForward(payoff, curve)
                .impliedYield(100.0, 99.0, TODAY, Compounding.Continuous, DC).rate());
    }

    @Test
    public void resultsOfOtherInstruments() {
        results("results for one asset", new OneAssetOption.ResultsImpl());
        results("results for many assets", new MultiAssetOption.ResultsImpl());
        results("results of an instrument", new Instrument.ResultsImpl());
        results("other results", new OtherResults());
        check.assertNoDifference();
    }

    private void results(final String name, final Instrument.Results results) {
        final PricingEngine engine = new TestEngine<>(new Option.ArgumentsImpl(), results);
        one(name + ", NPV", engine, OneAssetOption::NPV);
        one(name + ", delta", engine, OneAssetOption::delta);
        one(name + ", elasticity", engine, OneAssetOption::elasticity);
        many(name + ", NPV", engine, MultiAssetOption::NPV);
        many(name + ", delta", engine, MultiAssetOption::delta);
    }

    private void one(final String name, final PricingEngine engine, final ToDoubleFunction<OneAssetOption> result) {
        compare("one asset, " + name, () -> {
            final OneAssetOption option = new OneAssetOption(plain, european);
            option.setPricingEngine(engine);
            return result.applyAsDouble(option);
        });
    }

    private void many(final String name, final PricingEngine engine, final ToDoubleFunction<MultiAssetOption> result) {
        compare("many assets, " + name, () -> {
            final MultiAssetOption option = new MultiAssetOption(plain, european);
            option.setPricingEngine(engine);
            return result.applyAsDouble(option);
        });
    }

    @Test
    public void impliedVolatility() {
        volatility("results of an instrument", new Instrument.ResultsImpl());
        volatility("other results", new OtherResults());
        check.assertNoDifference();
    }

    private void volatility(final String name, final Instrument.Results results) {
        compare("implied volatility, " + name,
                () -> ImpliedVolatilityHelper.calculate(new OneAssetOption(plain, european),
                        new TestEngine<>(new Option.ArgumentsImpl(), results), new SimpleQuote(0.2), 1.5, 1.0e-4, 100,
                        0.1, 0.3));
    }

    @Test
    public void spreadOfACallableBond() {
        compare("callable bond, spread with the results of an instrument", () -> {
            final TestCallableBond bond = new TestCallableBond(TODAY, YEAR);
            bond.setPricingEngine(new SpreadResultsEngine());
            return bond.OAS(98.0, curve, DC, Compounding.Continuous, Frequency.NoFrequency, TODAY);
        });
        check.assertNoDifference();
    }

    private void compare(final String name, final DoubleSupplier calculated) {
        final Object expected = REFERENCE.getCase(name).expectedRaw();
        if (expected instanceof String) {
            check.error(name, expected, calculated::getAsDouble);
        } else {
            check.value(name, expected, calculated);
        }
    }
}
