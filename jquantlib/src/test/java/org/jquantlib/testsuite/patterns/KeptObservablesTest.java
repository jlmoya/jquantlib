/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.patterns;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.CmsCouponPricer;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.currencies.America;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.callablebonds.CallableBondConstantVolatility;
import org.jquantlib.experimental.callablebonds.CallableBondVolatilityStructure;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.Index;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.indexes.inflation.YYUKRPI;
import org.jquantlib.instruments.Claim;
import org.jquantlib.instruments.FaceValueClaim;
import org.jquantlib.instruments.FixedVsFloatingSwap;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Ops;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.AffineModel;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorAffineModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.SpreadedSmileSection;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.CompositeZeroYieldStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * In C++ an observer owns what it observes. Here an observable knows its observers weakly and nothing holds the
 * observable itself, so an object must keep all that lies between it and a quote. This test makes an object with each
 * constructor of the observable classes that can be called with quotes of its own, forgets the arguments, collects the
 * garbage and changes the quotes: each object must still hear of those that it hears of while the arguments are kept.
 */
public class KeptObservablesTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final int DEPTH = 5;

    private final Settings settings = new Settings();
    private final Set<String> lost = new TreeSet<>();
    private final Set<String> tested = new TreeSet<>();

    @Before
    public void setUp() {
        settings.setEvaluationDate(TODAY.clone());
        LazyObject.Defaults.instance().alwaysForwardNotifications();
    }

    @After
    public void tearDown() {
        LazyObject.Defaults.instance().forwardFirstNotificationOnly();
    }

    /** Makes arguments of any type, and the quotes that they come from. */
    private static final class Arguments {

        private final List<SimpleQuote> quotes = new ArrayList<>();
        private int dates = 0;
        private int periods = 0;
        private int numbers = 0;
        private int currencies = 0;

        private final Map<Class<?>, Supplier<Object>> known = new HashMap<>();

        /**
         * @param second another choice of numbers, for constructors that refuse the first one: every other integer is
         *            missing, and tables start at 1
         */
        private Arguments(final boolean second) {
            final DayCounter dc = new Actual365Fixed();
            final Calendar calendar = new Target();
            known.put(double.class, () -> 0.05);
            known.put(Double.class, () -> 0.05);
            known.put(int.class, () -> second && numbers++ % 2 == 1 ? McSimulation.NULL_SAMPLES : 2);
            known.put(Integer.class, () -> 2);
            known.put(double[].class, () -> second ? new double[] {1.0, 0.98} : new double[] {0.05, 0.05});
            known.put(Matrix.class, () -> new Matrix(2, 2).fill(second ? 1.0 : 0.05));
            known.put(long.class, () -> 42L);
            known.put(boolean.class, () -> false);
            known.put(Boolean.class, () -> false);
            known.put(String.class, () -> "name");
            known.put(Date.class, () -> TODAY.add(182 * dates++ + (second ? 182 : 0)));
            known.put(DayCounter.class, () -> dc);
            known.put(Calendar.class, () -> calendar);
            known.put(Period.class, () -> new Period(6 * ++periods, TimeUnit.Months));
            known.put(BusinessDayConvention.class, () -> BusinessDayConvention.Following);
            known.put(Interpolation.Interpolator.class, Linear::new);
            known.put(Schedule.class, () -> new Schedule(TODAY.add(2), TODAY.add(2 + 731),
                    new Period(6, TimeUnit.Months), calendar, BusinessDayConvention.Following,
                    BusinessDayConvention.Following, DateGeneration.Rule.Backward, false));
            known.put(Quote.class, this::quote);
            known.put(SimpleQuote.class, this::quote);
            known.put(YieldTermStructure.class, () -> new FlatForward(TODAY, handle(), dc));
            known.put(BlackVolTermStructure.class, () -> new BlackConstantVol(TODAY, calendar, handle(), dc));
            known.put(LocalVolTermStructure.class, () -> new LocalConstantVol(TODAY, handle(), dc));
            known.put(OptionletVolatilityStructure.class, () -> new ConstantOptionletVolatility(TODAY, calendar,
                    BusinessDayConvention.Following, handle(), dc));
            known.put(SwaptionVolatilityStructure.class, () -> new ConstantSwaptionVolatility(TODAY, calendar,
                    BusinessDayConvention.Following, handle(), dc));
            known.put(CallableBondVolatilityStructure.class,
                    () -> new CallableBondConstantVolatility(TODAY, handle(), dc));
            known.put(DefaultProbabilityTermStructure.class, () -> new FlatHazardRate(TODAY, handle(), dc));
            known.put(IborIndex.class, () -> new Euribor6M(curve()));
            known.put(InterestRateIndex.class, () -> new Euribor6M(curve()));
            known.put(OvernightIndex.class, () -> new Estr(curve()));
            known.put(SwapIndex.class, () -> new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), curve()));
            known.put(GeneralizedBlackScholesProcess.class, () -> new BlackScholesMertonProcess(handle(), curve(),
                    curve(), new Handle<>((BlackVolTermStructure) known.get(BlackVolTermStructure.class).get())));
            known.put(Exercise.class, () -> new EuropeanExercise(TODAY.add(365)));
            known.put(PricingEngine.class, () -> new DiscountingSwapEngine(curve()));
            more(calendar, dc);
            for (Class<?> c = PlainVanillaPayoff.class; c != Object.class; c = c.getSuperclass()) {
                known.put(c, () -> new PlainVanillaPayoff(Option.Type.Call, 0.05));
            }
        }

        private void more(final Calendar calendar, final DayCounter dc) {
            known.put(Index.class, () -> new Euribor6M(curve()));
            known.put(ZeroInflationTermStructure.class, this::zeroInflation);
            known.put(YoYInflationTermStructure.class, this::yearOnYearInflation);
            known.put(ZeroInflationIndex.class, () -> new UKRPI(new Handle<>(zeroInflation())));
            known.put(YoYInflationIndex.class, () -> new YYUKRPI(new Handle<>(yearOnYearInflation())));
            known.put(StochasticProcess1D.class, known.get(GeneralizedBlackScholesProcess.class));
            for (final Class<?> model : List.of(ShortRateModel.class, AffineModel.class, OneFactorAffineModel.class)) {
                known.put(model, () -> new HullWhite(curve()));
            }
            known.put(Gaussian1dModel.class,
                    () -> new Gsr(curve(), new ArrayList<>(), new double[] {0.01}, 0.02));
            known.put(VanillaSwap.class, this::swap);
            known.put(FixedVsFloatingSwap.class, this::swap);
            known.put(SmileSection.class, () -> new SpreadedSmileSection(
                    new FlatSmileSection(TODAY.add(365), 0.2, dc, TODAY.clone()), handle()));
            known.put(Claim.class, FaceValueClaim::new);
            known.put(Leg.class, this::leg);
            known.put(FloatingRateCouponPricer.class, () -> new BlackIborCouponPricer(new Handle<>(
                    (OptionletVolatilityStructure) known.get(OptionletVolatilityStructure.class).get())));
            known.put(CmsCouponPricer.class, () -> new LinearTsrPricer(new Handle<>(
                    (SwaptionVolatilityStructure) known.get(SwaptionVolatilityStructure.class).get()), handle()));
            known.put(RateHelper.class, () -> new DepositRateHelper(handle(), new Euribor6M()));
            known.put(DoubleUnaryOperator.class, () -> (DoubleUnaryOperator) x -> x);
            known.put(DoubleBinaryOperator.class, () -> (DoubleBinaryOperator) Double::sum);
            known.put(Ops.DoubleOp.class, () -> (Ops.DoubleOp) x -> x);
            known.put(CompositeZeroYieldStructure.BinaryFunction.class,
                    () -> (CompositeZeroYieldStructure.BinaryFunction) Double::sum);
            known.put(Currency.class,
                    () -> currencies++ % 2 == 0 ? new Europe.EURCurrency() : new America.USDCurrency());
        }

        private VanillaSwap swap() {
            return new MakeVanillaSwap(new Period(5, TimeUnit.Years), new Euribor6M(curve()), 0.03).value();
        }

        private Leg leg() {
            final Leg leg = new Leg();
            leg.add(new IborCoupon(TODAY.add(400), 100.0, TODAY.add(200), TODAY.add(380), 2, new Euribor6M(curve())));
            return leg;
        }

        private ZeroInflationTermStructure zeroInflation() {
            final Handle<Quote> level = handle();
            final class Quoted extends InterpolatedZeroInflationCurve<Linear> {
                private final Handle<Quote> kept = level;

                private Quoted() {
                    super(Linear.class, TODAY, new Date[] {TODAY.sub(90), TODAY.add(3650)}, new double[] {0.02, 0.02},
                            Frequency.Monthly, new Actual365Fixed());
                    kept.addObserver(this);
                }
            }
            return new Quoted();
        }

        private YoYInflationTermStructure yearOnYearInflation() {
            final Handle<Quote> level = handle();
            final class Quoted extends InterpolatedYoYInflationCurve<Linear> {
                private final Handle<Quote> kept = level;

                private Quoted() {
                    super(Linear.class, TODAY, new Date[] {TODAY.sub(90), TODAY.add(3650)}, new double[] {0.02, 0.02},
                            Frequency.Monthly, new Actual365Fixed());
                    kept.addObserver(this);
                }
            }
            return new Quoted();
        }

        private SimpleQuote quote() {
            quotes.add(new SimpleQuote(0.03));
            return quotes.get(quotes.size() - 1);
        }

        private Handle<Quote> handle() {
            return new Handle<>(quote());
        }

        private Handle<YieldTermStructure> curve() {
            return new Handle<>(new FlatForward(TODAY, handle(), new Actual365Fixed()));
        }

        private Object make(final Type type, final int depth) throws ReflectiveOperationException {
            if (type instanceof final ParameterizedType p) {
                final Class<?> raw = (Class<?>) p.getRawType();
                if (Handle.class.isAssignableFrom(raw)) {
                    return raw.getConstructor(Observable.class)
                            .newInstance(make(p.getActualTypeArguments()[0], depth));
                }
                if (raw == List.class) {
                    final List<Object> list = new ArrayList<>();
                    list.add(make(p.getActualTypeArguments()[0], depth));
                    list.add(make(p.getActualTypeArguments()[0], depth));
                    return list;
                }
                return raw == Class.class ? Linear.class : make(raw, depth);
            }
            if (type instanceof final WildcardType w) {
                return make(w.getUpperBounds()[0], depth);
            }
            if (type instanceof final TypeVariable<?> v) {
                return make(v.getBounds()[0], depth);
            }
            if (type instanceof final GenericArrayType a) {
                return array(a.getGenericComponentType(), depth);
            }
            return make((Class<?>) type, depth);
        }

        private Object array(final Type component, final int depth) throws ReflectiveOperationException {
            final Object first = make(component, depth);
            final Class<?> raw = component instanceof final Class<?> c ? c
                    : (Class<?>) ((ParameterizedType) component).getRawType();
            final Object array = Array.newInstance(raw, 2);
            Array.set(array, 0, first);
            Array.set(array, 1, make(component, depth));
            return array;
        }

        private Object make(final Class<?> type, final int depth) throws ReflectiveOperationException {
            final Supplier<Object> maker = known.get(type);
            if (maker != null) {
                return maker.get();
            }
            if (type.isArray()) {
                return array(type.getComponentType(), depth);
            }
            if (type.isEnum()) {
                return type.getEnumConstants()[0];
            }
            if (depth == 0 || Modifier.isAbstract(type.getModifiers())) {
                throw new NoSuchMethodException(type.getName());
            }
            ReflectiveOperationException failure = new NoSuchMethodException(type.getName());
            for (final Constructor<?> c : constructors(type)) {
                final int before = quotes.size();
                try {
                    return c.newInstance(all(c, depth - 1));
                } catch (final ReflectiveOperationException e) {
                    failure = e;
                    while (quotes.size() > before) {
                        quotes.remove(quotes.size() - 1);
                    }
                }
            }
            throw failure;
        }

        private Object[] all(final Constructor<?> c, final int depth) throws ReflectiveOperationException {
            final Type[] types = c.getGenericParameterTypes();
            final Object[] arguments = new Object[types.length];
            for (int i = 0; i < types.length; ++i) {
                arguments[i] = make(types[i], depth);
            }
            return arguments;
        }
    }

    private static List<Constructor<?>> constructors(final Class<?> type) {
        final List<Constructor<?>> all = new ArrayList<>(Arrays.asList(type.getConstructors()));
        all.sort(Comparator.<Constructor<?>>comparingInt(Constructor::getParameterCount)
                .thenComparing(Constructor::toString));
        return all;
    }

    /** An object, the quotes behind it and how often it called. */
    private static final class Made implements Observer {
        private final Observable object;
        private final List<SimpleQuote> quotes;
        private int calls = 0;

        private Made(final Observable object, final List<SimpleQuote> quotes) {
            this.object = object;
            this.quotes = quotes;
            object.addObserver(this);
        }

        @Override
        public void update() {
            calls++;
        }

        /** For each quote whether the object tells of a change. */
        private List<Boolean> hears() {
            final List<Boolean> heard = new ArrayList<>();
            for (final SimpleQuote q : quotes) {
                calls = 0;
                try {
                    q.setValue(q.value() + 0.001);
                } catch (final RuntimeException e) {
                    // another observer could not follow; this one may have been told
                }
                heard.add(calls > 0);
            }
            return heard;
        }
    }

    private static Made make(final Constructor<?> c, final boolean second, final List<Object[]> keep) {
        final Arguments arguments = new Arguments(second);
        try {
            final Object[] all = arguments.all(c, DEPTH);
            keep.add(all);
            return new Made((Observable) c.newInstance(all), arguments.quotes);
        } catch (final ReflectiveOperationException | RuntimeException e) {
            return null; // it refuses these arguments, or takes something that cannot be made here
        }
    }

    private static List<Class<?>> observables() throws Exception {
        final Path root = Path.of(Date.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final List<Class<?>> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path p : files.filter(f -> f.toString().endsWith(".class")).sorted().toList()) {
                final String name = root.relativize(p).toString().replace('/', '.').replace('\\', '.');
                final Class<?> c = Class.forName(name.substring(0, name.length() - ".class".length()), false,
                        Date.class.getClassLoader());
                if (Modifier.isPublic(c.getModifiers()) && !Modifier.isAbstract(c.getModifiers())
                        && Observable.class.isAssignableFrom(c) && !c.isEnum()) {
                    found.add(c);
                }
            }
        }
        return found;
    }

    private static void collectGarbage() throws InterruptedException {
        final WeakReference<Object> garbage = new WeakReference<>(new Object());
        for (int i = 0; i < 100 && garbage.get() != null; i++) {
            System.gc();
            Thread.sleep(10);
        }
        assertNull("garbage collected", garbage.get());
    }

    @Test
    public void everyObjectKeepsWhatItObserves() throws Exception {
        final Map<Constructor<?>, List<Boolean>> expected = new HashMap<>();
        final Map<Constructor<?>, Made> objects = new HashMap<>();
        for (final Class<?> type : observables()) {
            for (final Constructor<?> c : constructors(type)) {
                for (final boolean second : new boolean[] {false, true}) {
                    final List<Object[]> keep = new ArrayList<>();
                    final Made control = make(c, second, keep);
                    final List<Boolean> heard = control == null ? List.of() : control.hears();
                    if (heard.contains(true) && !keep.isEmpty()) {
                        expected.put(c, heard);
                        objects.put(c, make(c, second, new ArrayList<>()));
                        break;
                    }
                }
            }
        }
        collectGarbage();
        objects.forEach((c, made) -> {
            final List<Boolean> heard = made.hears();
            final List<Boolean> before = expected.get(c);
            tested.add(c.getDeclaringClass().getName());
            for (int i = 0; i < before.size(); ++i) {
                if (before.get(i) && !heard.get(i)) {
                    lost.add(c + ": quote " + (i + 1) + " of " + before.size());
                }
            }
        });
        assertTrue(tested.size() + " classes were tested", tested.size() > 500);
        assertEquals(lost.size() + " quotes are not heard any more", "", String.join("\n", lost));
    }
}
