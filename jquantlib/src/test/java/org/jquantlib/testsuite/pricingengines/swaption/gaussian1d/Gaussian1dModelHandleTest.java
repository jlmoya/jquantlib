/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.swaption.gaussian1d;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatFloatSwaption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swaption.BasketGeneratingEngine.CalibrationBasketType;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dFloatFloatSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Function;

/**
 * The engines for swaptions in a Gaussian one-factor model that is given in a handle. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/swaption/gaussian1d_model_handle_probe.cpp}.
 */
public class Gaussian1dModelHandleTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/swaption/gaussian1d_model_handle");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Calendar CALENDAR = new Target();

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
    private final Date last = CALENDAR.advance(TODAY, 4, TimeUnit.Years);
    private final Exercise bermudan = new BermudanExercise(new Date[] {CALENDAR.advance(TODAY, 2, TimeUnit.Years),
            CALENDAR.advance(TODAY, 3, TimeUnit.Years), last});
    private final SimpleQuote volatility = new SimpleQuote(0.012);
    private Handle<YieldTermStructure> forward;
    private Handle<YieldTermStructure> discount;
    private Euribor index;
    private Gaussian1dModel first;
    private Gaussian1dModel second;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        forward = flat(0.030);
        discount = flat(0.045);
        index = new Euribor(new Period(6, TimeUnit.Months), forward);
        first = new Gsr(flat(0.038), List.of(), new double[] {0.008}, 0.03, 15.0);
        second = new Gsr(flat(0.033), List.of(), List.of(new Handle<Quote>(volatility)),
                new Handle<Quote>(new SimpleQuote(0.02)), 15.0);
    }

    @Test
    public void swaption() {
        final VanillaSwap swap = new VanillaSwap(VanillaSwap.Type.Payer, 1.0, schedule(12), 0.032, thirty360,
                schedule(6), index, 0.0, new Actual360());
        final Swaption option = new Swaption(swap, bermudan);
        final Swaption cash =
                new Swaption(swap, bermudan, Settlement.Type.Cash, Settlement.Method.ParYieldCurve);
        engine("swaption/", option, cash, Gaussian1dSwaptionEngine::new);
        engine("swaption, discount/", option, cash, model -> new Gaussian1dSwaptionEngine(model, 32, 5.0, false,
                false, discount, Gaussian1dSwaptionEngine.Probabilities.Naive));
        check.assertNoDifference();
    }

    @Test
    public void nonstandardSwaption() {
        final NonstandardSwap swap = new NonstandardSwap(VanillaSwap.Type.Payer,
                new double[] {1.0, 0.9, 0.8, 0.7, 0.6},
                new double[] {1.0, 1.0, 0.9, 0.9, 0.8, 0.8, 0.7, 0.7, 0.6, 0.6}, schedule(12),
                new double[] {0.032, 0.032, 0.032, 0.032, 0.032}, thirty360, schedule(6), index, 1.0, 0.0,
                new Actual360(), false, false);
        final NonstandardSwaption option = new NonstandardSwaption(swap, bermudan);
        final NonstandardSwaption cash =
                new NonstandardSwaption(swap, bermudan, Settlement.Type.Cash, Settlement.Method.ParYieldCurve);
        engine("nonstandard/", option, cash, Gaussian1dNonstandardSwaptionEngine::new);
        engine("nonstandard, discount/", option, cash,
                model -> new Gaussian1dNonstandardSwaptionEngine(model, 32, 5.0, false, false, new Handle<Quote>(),
                        discount));
        check.assertNoDifference();
    }

    @Test
    public void floatFloatSwaption() {
        final FloatFloatSwap swap = new FloatFloatSwap(VanillaSwap.Type.Receiver, 1.0, 1.0, schedule(3),
                new Euribor(new Period(3, TimeUnit.Months), forward), new Actual360(), schedule(6), index,
                new Actual360(), false, false, 1.0, 0.001, Constants.NULL_REAL, Constants.NULL_REAL, 1.0, 0.0,
                Constants.NULL_REAL, Constants.NULL_REAL);
        final FloatFloatSwaption option = new FloatFloatSwaption(swap, bermudan);
        final FloatFloatSwaption cash =
                new FloatFloatSwaption(swap, bermudan, Settlement.Type.Cash, Settlement.Method.ParYieldCurve);
        engine("float float/", option, cash, Gaussian1dFloatFloatSwaptionEngine::new);
        engine("float float, discount/", option, cash,
                model -> new Gaussian1dFloatFloatSwaptionEngine(model, 32, 5.0, false, false, new Handle<Quote>(),
                        discount));
        check.assertNoDifference();
    }

    private void engine(final String name, final Instrument option, final Instrument cash,
            final Function<Handle<Gaussian1dModel>, PricingEngine> create) {
        final RelinkableHandle<Gaussian1dModel> model = new RelinkableHandle<>();
        final PricingEngine engine = create.apply(model);
        option.setPricingEngine(engine);
        cash.setPricingEngine(engine);
        compare(name + "no model", option::NPV);
        compare(name + "no model, par yield curve", cash::NPV);
        model.linkTo(first);
        prices(name + "first", option, engine);
        model.linkTo(second);
        prices(name + "second", option, engine);
        volatility.setValue(0.009);
        prices(name + "other volatility", option, engine);
        volatility.setValue(0.012);
        prices(name + "second again", option, engine);
        option.setPricingEngine(create.apply(new Handle<>((Gaussian1dModel) null)));
        compare(name + "null pointer", option::NPV);
    }

    private void prices(final String name, final Instrument option, final PricingEngine engine) {
        compare(name, option::NPV);
        if (engine instanceof final Gaussian1dNonstandardSwaptionEngine basket) {
            compare(name + ", basket", () -> nominal(basket));
        }
    }

    /** The nominal of the calibration instrument for the last exercise date. */
    private double nominal(final Gaussian1dNonstandardSwaptionEngine engine) {
        final SwapIndex swapIndex = new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), forward, discount);
        final SwaptionHelper helper = (SwaptionHelper) engine.calibrationBasket(new EuropeanExercise(last), swapIndex,
                new ConstantSwaptionVolatility(0, CALENDAR, BusinessDayConvention.Following, 0.20,
                        new Actual365Fixed()),
                CalibrationBasketType.MaturityStrikeByDeltaGamma).get(0);
        return helper.underlying().nominal();
    }

    /** A price, or the message of the exception. */
    private void compare(final String name, final DoubleSupplier calculated) {
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if (cpp instanceof String) {
            check.error(name, cpp, calculated::getAsDouble);
        } else {
            check.value(name, cpp, calculated);
        }
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Schedule schedule(final int months) {
        final Date start = CALENDAR.advance(CALENDAR.advance(TODAY, 2, TimeUnit.Years), 2, TimeUnit.Days);
        return new Schedule(start, CALENDAR.advance(start, 5, TimeUnit.Years), new Period(months, TimeUnit.Months),
                CALENDAR, BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward, false);
    }
}
