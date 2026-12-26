package org.jquantlib.testsuite.pricingengines.swaption;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.shortrate.calibrationhelpers.SwaptionHelper;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.swaption.BasketGeneratingEngine.CalibrationBasketType;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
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
 * The calibration basket that matches the value, delta and gamma of an exotic swap, against C++. Reference:
 * {@code migration-harness/cpp/probes/python/pe_basketfit.cpp}.
 */
public class BasketGeneratingEngineReferenceTest {

    private static final Date TODAY = new Date(3, Month.March, 2025);
    private static final Calendar CALENDAR = new Target();

    private final Date savedDate = new Settings().evaluationDate().clone();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Schedule schedule(final int months) {
        final Date start = CALENDAR.advance(CALENDAR.advance(TODAY, 5, TimeUnit.Years), 2, TimeUnit.Days);
        return new Schedule(start, CALENDAR.advance(start, 5, TimeUnit.Years), new Period(months, TimeUnit.Months),
                CALENDAR, BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward, false);
    }

    private static SwapIndex swapIndex(final IborIndex index) {
        return new SwapIndex("EurSwap5Y", new Period(5, TimeUnit.Years), 2, new EURCurrency(), CALENDAR,
                new Period(1, TimeUnit.Years), BusinessDayConvention.ModifiedFollowing,
                new Thirty360(Thirty360.Convention.BondBasis), index);
    }

    private static double[] doubles(final JSONArray values) {
        final double[] result = new double[values.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.getDouble(i);
        }
        return result;
    }

    private static void compare(final ReferenceCheck check, final JSONObject c,
            final List<BlackCalibrationHelper> basket) {
        final String name = c.getString("name");
        check.same(name + " helpers", c.getJSONArray("expiries").length(), basket::size);
        for (int i = 0; i < basket.size(); i++) {
            final SwaptionHelper helper = (SwaptionHelper) basket.get(i);
            final String what = name + " helper " + i;
            check.date(what + " expiry", c.getJSONArray("expiries").get(i),
                    () -> helper.swaption().exercise().date(0));
            check.date(what + " maturity", c.getJSONArray("maturities").get(i),
                    () -> helper.underlying().maturityDate());
            check.value(what + " strike", c.getJSONArray("strikes").get(i), () -> helper.underlying().fixedRate());
            check.value(what + " nominal", c.getJSONArray("helper_nominals").get(i),
                    () -> helper.underlying().nominal());
            check.value(what + " volatility", c.getJSONArray("volatilities").get(i),
                    () -> helper.volatility().currentLink().value());
        }
    }

    @Test
    public void fitMatchesCpp() {
        final Handle<YieldTermStructure> curve = flat(0.03);
        final Euribor index = new Euribor(new Period(6, TimeUnit.Months), curve);
        final SwaptionVolatilityStructure volatility = new ConstantSwaptionVolatility(0, CALENDAR,
                BusinessDayConvention.Following, 0.20, new Actual365Fixed());
        final ReferenceCheck check = new ReferenceCheck();
        for (final Object o : (JSONArray) ReferenceReader.load("python/pe_basketfit").getCase("cases")
                .expectedRaw()) {
            final JSONObject c = (JSONObject) o;
            final double[] nominals = doubles(c.getJSONArray("nominals"));
            final double[] floatingNominals = new double[2 * nominals.length];
            for (int i = 0; i < floatingNominals.length; i++) {
                floatingNominals[i] = nominals[i / 2];
            }
            final NonstandardSwap swap = new NonstandardSwap(
                    c.getInt("type") == 1 ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver, nominals,
                    floatingNominals, schedule(12), doubles(c.getJSONArray("rates")),
                    new Thirty360(Thirty360.Convention.BondBasis), schedule(6), index, 1.0, 0.0, new Actual360(),
                    false, false);
            final Date[] dates = new Date[c.getJSONArray("exercise_dates").length()];
            for (int i = 0; i < dates.length; i++) {
                dates[i] = new Date(c.getJSONArray("exercise_dates").getInt(i));
            }
            final Exercise exercise = new BermudanExercise(dates);
            final NonstandardSwaption swaption = new NonstandardSwaption(swap, exercise);
            final Gaussian1dNonstandardSwaptionEngine engine = new Gaussian1dNonstandardSwaptionEngine(
                    new Gsr(curve, new ArrayList<Date>(), new double[] {0.01}, new double[] {0.01}, 60.0));
            swaption.setPricingEngine(engine);
            // Only the flat payer moves beyond tight in C++ (2.892e-12 relative across Linux and macOS).
            final String name = c.getString("name");
            check.value(name + " npv", c.get("npv"), name.equals("payer") ? 2.9e-12 : 1e-12, swaption::NPV);
            compare(check, c, engine.calibrationBasket(exercise, swapIndex(index), volatility,
                    CalibrationBasketType.MaturityStrikeByDeltaGamma));
        }
        check.assertNoDifference();
    }
}
