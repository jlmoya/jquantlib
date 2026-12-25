package org.jquantlib.testsuite.pricingengines.swaption.gaussian1d;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatFloatSwaption;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;

import org.jquantlib.pricingengines.swaption.BasketGeneratingEngine.CalibrationBasketType;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dFloatFloatSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.gaussian1d.Gaussian1dSmileSection;
import org.jquantlib.termstructures.volatilities.gaussian1d.Gaussian1dSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Gaussian one-factor models with swap indexes that have a discount curve of their own or an overnight index, and
 * exotic swaptions with rebates, against {@code pricingengines/swaption/gaussian1d_two_curves}.
 */
public class Gaussian1dTwoCurvesTest {

    private static final Date TODAY = new Date(3, Month.March, 2025);
    private static final Calendar CALENDAR = new Target();
    private static final Handle<YieldTermStructure> NONE = new Handle<YieldTermStructure>();

    private final ReferenceReader reference = ReferenceReader.load("pricingengines/swaption/gaussian1d_two_curves");
    private final ReferenceCheck check = new ReferenceCheck();

    private Date savedDate;
    private Handle<YieldTermStructure> forward;
    private Handle<YieldTermStructure> discount;
    private Handle<YieldTermStructure> own;
    private Gaussian1dModel model;
    private Map<String, SwapIndex> indexes;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        forward = flat(0.030);
        discount = flat(0.045);
        own = flat(0.038);
        model = new Gsr(own, Arrays.asList(new Date(3, Month.March, 2027), new Date(3, Month.March, 2029)),
                new double[] {0.008, 0.010, 0.012}, 0.02, 15.0);
        indexes = new LinkedHashMap<>();
        indexes.put("one", new EuriborSwapIsdaFixA(years(5), forward));
        indexes.put("two", new EuriborSwapIsdaFixA(years(5), forward, discount));
        indexes.put("no_forward", new EuriborSwapIsdaFixA(years(5), NONE, discount));
        indexes.put("empty", new EuriborSwapIsdaFixA(years(5), NONE));
        indexes.put("overnight",
                new OvernightIndexedSwapIndex("SofrSwap", years(5), 2, new USDCurrency(), new Sofr(forward)));
        indexes.put("overnight_empty",
                new OvernightIndexedSwapIndex("SofrSwap", years(5), 2, new USDCurrency(), new Sofr(NONE)));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Schedule schedule(final int months) {
        final Date start = CALENDAR.advance(CALENDAR.advance(TODAY, 2, TimeUnit.Years), 2, TimeUnit.Days);
        return new Schedule(start, CALENDAR.advance(start, 5, TimeUnit.Years), new Period(months, TimeUnit.Months),
                CALENDAR, BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward, false);
    }

    @Test
    public void ratesAndSmilesMatchCpp() {
        final Date fixing = CALENDAR.advance(TODAY, 3, TimeUnit.Years);
        final Date later = CALENDAR.advance(TODAY, 2, TimeUnit.Years);
        for (final Map.Entry<String, SwapIndex> entry : indexes.entrySet()) {
            final String name = entry.getKey();
            final SwapIndex index = entry.getValue();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            int n = 0;
            for (final Period tenor : new Period[] {years(5), new Period(18, TimeUnit.Months)}) {
                for (final Date date : new Date[] {null, later}) {
                    for (final double y : new double[] {-1.5, 0.0, 1.0}) {
                        final String what = name + " " + tenor + " from " + date + " at " + y;
                        check.value(what + " rate", cpp.getJSONArray("swap_rates").get(n),
                                () -> model.swapRate(fixing, tenor, date, y, index));
                        check.value(what + " annuity", cpp.getJSONArray("swap_annuities").get(n++),
                                () -> model.swapAnnuity(fixing, tenor, date, y, index));
                    }
                }
            }

            final JSONArray section = cpp.getJSONArray("section");
            n = 0;
            for (final Gaussian1dSwaptionEngine engine : new Gaussian1dSwaptionEngine[] {null,
                    new Gaussian1dSwaptionEngine(model, 32, 5.0, true, true, own)}) {
                final Gaussian1dSmileSection smile =
                        new Gaussian1dSmileSection(fixing, index, model, new Actual365Fixed(), engine);
                final String what = name + (engine == null ? " default engine" : " given engine");
                check.value(what + " at the money", section.get(n++), smile::atmLevel);
                for (final double strike : new double[] {0.02, 0.035, 0.05}) {
                    check.value(what + " call " + strike, section.get(n++),
                            () -> smile.optionPrice(strike, Option.Type.Call, 1.0));
                    check.value(what + " put " + strike, section.get(n++),
                            () -> smile.optionPrice(strike, Option.Type.Put, 0.9));
                    check.value(what + " volatility " + strike, section.get(n++), () -> smile.volatility(strike));
                }
            }
            check.value(name + " volatility of the surface", cpp.get("surface_volatility"),
                    () -> new Gaussian1dSwaptionVolatility(CALENDAR, BusinessDayConvention.ModifiedFollowing, index,
                            model, new Actual365Fixed()).volatility(fixing, years(2), 0.03));
        }
        check.assertNoDifference();
    }

    private void compareBasket(final String what, final Object cpp, final Gaussian1dNonstandardSwaptionEngine engine,
            final Exercise exercise, final SwapIndex index, final CalibrationBasketType type) {
        final SwaptionVolatilityStructure surface = new ConstantSwaptionVolatility(0, CALENDAR,
                BusinessDayConvention.Following, 0.20, new Actual365Fixed());
        if (cpp instanceof JSONObject failure) {
            check.error(what, failure.getString("error"),
                    () -> engine.calibrationBasket(exercise, index, surface, type));
            return;
        }
        final JSONArray helpers = (JSONArray) cpp;
        final List<BlackCalibrationHelper> basket = engine.calibrationBasket(exercise, index, surface, type);
        check.same(what + " helpers", helpers.length(), basket::size);
        for (int i = 0; i < basket.size(); i++) {
            final JSONObject c = helpers.getJSONObject(i);
            final SwaptionHelper helper = (SwaptionHelper) basket.get(i);
            final String w = what + " helper " + i;
            check.date(w + " expiry", c.get("expiry"), () -> helper.swaption().exercise().date(0));
            check.date(w + " maturity", c.get("maturity"), () -> helper.underlying().maturityDate());
            check.value(w + " volatility", c.get("volatility"), () -> helper.volatility().currentLink().value());
            // the reference leaves these out where the last bit of an input moves them by more than 1e-8 in C++
            if (c.has("strike")) {
                check.value(w + " strike", c.get("strike"), () -> helper.underlying().fixedRate());
                check.value(w + " nominal", c.get("nominal"), () -> helper.underlying().nominal());
                check.value(w + " market value", c.get("market_value"), helper::marketValue);
            }
        }
    }

    @Test
    public void rebatesAndBasketsMatchCpp() {
        final Euribor index6m = new Euribor(new Period(6, TimeUnit.Months), forward);
        final Euribor index3m = new Euribor(new Period(3, TimeUnit.Months), forward);
        final double[] nominals = {1.0, 0.9, 0.8, 0.7, 0.6};
        final double[] floatingNominals = {1.0, 1.0, 0.9, 0.9, 0.8, 0.8, 0.7, 0.7, 0.6, 0.6};
        final double[] rates = {0.032, 0.032, 0.032, 0.032, 0.032};
        final Exercise bermudan = new BermudanExercise(new Date[] {CALENDAR.advance(TODAY, 2, TimeUnit.Years),
                CALENDAR.advance(TODAY, 3, TimeUnit.Years), CALENDAR.advance(TODAY, 4, TimeUnit.Years)});
        final Exercise european = new EuropeanExercise(CALENDAR.advance(TODAY, 4, TimeUnit.Years));
        final Map<String, Exercise> exercises = new LinkedHashMap<>();
        exercises.put("plain", bermudan);
        exercises.put("one_rebate",
                new RebatedExercise(european, 0.01, 5, CALENDAR, BusinessDayConvention.Following));
        exercises.put("rebates", new RebatedExercise(bermudan, Arrays.asList(0.01, -0.02, 0.03), 60, CALENDAR,
                BusinessDayConvention.Following));

        for (final Map.Entry<String, Exercise> entry : exercises.entrySet()) {
            for (final boolean spread : new boolean[] {false, true}) {
                final String name = entry.getKey() + (spread ? "_spread" : "");
                final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
                final Exercise exercise = entry.getValue();
                final Handle<Quote> oas = spread ? new Handle<Quote>(new SimpleQuote(0.004)) : new Handle<Quote>();

                final NonstandardSwap swap = new NonstandardSwap(VanillaSwap.Type.Payer, nominals, floatingNominals,
                        schedule(12), rates, new Thirty360(Thirty360.Convention.BondBasis), schedule(6), index6m, 1.0,
                        0.0, new Actual360(), false, false);
                final NonstandardSwaption swaption = new NonstandardSwaption(swap, exercise);
                final Gaussian1dNonstandardSwaptionEngine engine = new Gaussian1dNonstandardSwaptionEngine(model, 64,
                        7.0, true, false, oas, discount, Gaussian1dNonstandardSwaptionEngine.Probabilities.None);
                swaption.setPricingEngine(engine);
                check.value(name + " nonstandard", cpp.get("nonstandard"), swaption::NPV);

                final FloatFloatSwap legs = new FloatFloatSwap(VanillaSwap.Type.Receiver, 1.0, 1.0, schedule(3),
                        index3m, new Actual360(), schedule(6), index6m, new Actual360(), false, false, 1.0, 0.001,
                        Constants.NULL_REAL, Constants.NULL_REAL, 1.0, 0.0, Constants.NULL_REAL, Constants.NULL_REAL);
                final FloatFloatSwaption second = new FloatFloatSwaption(legs, exercise);
                second.setPricingEngine(new Gaussian1dFloatFloatSwaptionEngine(model, 64, 7.0, true, false, oas,
                        discount, false, Gaussian1dFloatFloatSwaptionEngine.Probabilities.None));
                check.value(name + " float float", cpp.get("float_float"), second::NPV);

                indexes.put("no_discount", new EuriborSwapIsdaFixA(years(5), forward, NONE));
                for (final Map.Entry<String, SwapIndex> i : indexes.entrySet()) {
                    if (cpp.has("naive_" + i.getKey())) {
                        compareBasket(name + " naive " + i.getKey(), cpp.get("naive_" + i.getKey()), engine, exercise,
                                i.getValue(), CalibrationBasketType.Naive);
                    }
                    if (cpp.has("fitted_" + i.getKey())) {
                        compareBasket(name + " fitted " + i.getKey(), cpp.get("fitted_" + i.getKey()), engine,
                                exercise, i.getValue(), CalibrationBasketType.MaturityStrikeByDeltaGamma);
                    }
                }
            }
        }
        check.assertNoDifference();
    }
}
