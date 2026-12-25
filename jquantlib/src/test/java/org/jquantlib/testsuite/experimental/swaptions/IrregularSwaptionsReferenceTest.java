/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.swaptions;

import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.swaptions.HaganIrregularSwaptionEngine;
import org.jquantlib.experimental.swaptions.IrregularSettlement;
import org.jquantlib.experimental.swaptions.IrregularSwap;
import org.jquantlib.experimental.swaptions.IrregularSwaption;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/** Swaptions on swaps with nominals and rates that change, against the values and the refusals of C++. */
public class IrregularSwaptionsReferenceTest {

    private static final double[] RATES = {0.02, 0.022, 0.025, 0.03, 0.032};
    private static final double[] AMORTIZING = {100.0, 80.0, 60.0, 40.0, 20.0};

    private final ReferenceReader reference = ReferenceReader.load("experimental/swaptions/irregular_swaptions");
    private final ReferenceCheck check = new ReferenceCheck();

    private Date today;
    private Date start;
    private Handle<YieldTermStructure> curve;
    private IborIndex index;

    @Before
    public void setUp() {
        today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        final Date[] dates = {today, today.add(new Period(1, TimeUnit.Years)), today.add(new Period(3, TimeUnit.Years)),
                today.add(new Period(5, TimeUnit.Years)), today.add(new Period(12, TimeUnit.Years))};
        curve = new Handle<>(new InterpolatedZeroCurve<>(Linear.class, dates,
                new double[] {0.010, 0.013, 0.018, 0.022, 0.030}, new Actual365Fixed()));
        index = new Euribor(new Period(6, TimeUnit.Months), curve);
        start = new Target().advance(today, new Period(2, TimeUnit.Years));
    }

    @Test
    public void pricesAndBasketsAreThoseOfCpp() {
        for (final String name : reference.caseNames()) {
            final JSONObject inputs = reference.getCase(name).inputs();
            if (!inputs.has("nominals")) {
                continue;
            }
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final double[] nominals = toArray(inputs.getJSONArray("nominals"));
            final VanillaSwap.Type type =
                    inputs.getInt("type") == 1 ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver;
            final IrregularSwap swap =
                    new IrregularSwap(type, fixed(nominals), floating(nominals, inputs.getDouble("spread"), false));

            final double[] volatilities = {0.003, 0.008};
            for (int i = 0; i < volatilities.length; i++) {
                final Handle<SwaptionVolatilityStructure> volatility =
                        volatility(volatilities[i], VolatilityType.Normal);
                check.value(name + ", price with " + volatilities[i], cpp.getJSONArray("prices").get(i),
                        () -> price(swap, new EuropeanExercise(start), volatility));
            }

            final HaganIrregularSwaptionEngine.Basket basket = new HaganIrregularSwaptionEngine.Basket(swap, curve,
                    volatility(0.003, VolatilityType.Normal));
            check.values(name + ", weights", cpp.getJSONArray("weights"), () -> toArray(basket.compute(0.001)));
            check.value(name + ", defect", cpp.get("defect"), () -> basket.op(0.001));
            check.value(name + ", lambda", cpp.get("lambda"), basket::lambda);
            for (int i = 0; i < RATES.length; i++) {
                final int member = i;
                check.value(name + ", fixed rate " + i, cpp.getJSONArray("fixed rates").get(i),
                        () -> basket.component(member).fixedRate());
                check.date(name + ", maturity " + i, cpp.getJSONArray("maturities").get(i),
                        () -> basket.component(member).maturityDate());
            }

            swap.setPricingEngine(new DiscountingSwapEngine(curve));
            check.values(name + ", swap", cpp.getJSONArray("swap"),
                    () -> new double[] {swap.NPV(), swap.fixedLegNPV(), swap.floatingLegNPV(), swap.fixedLegBPS(),
                            swap.floatingLegBPS(), swap.fairRate(), swap.fairSpread()});
        }
        check.assertNoDifference();
    }

    @Test
    public void refusesWhatCppRefuses() {
        final Handle<SwaptionVolatilityStructure> normal = volatility(0.005, VolatilityType.Normal);
        final Supplier<IrregularSwap> swap = () -> new IrregularSwap(VanillaSwap.Type.Payer, fixed(AMORTIZING),
                floating(AMORTIZING, 0.0, false));
        final JSONObject cpp = (JSONObject) reference.getCase("refusals").expectedRaw();
        final Date yesterday = today.sub(1);

        check.error("bermudan", cpp.get("bermudan"), () -> price(swap.get(),
                new BermudanExercise(new Date[] {start, start.add(new Period(1, TimeUnit.Years))}), normal));
        check.error("lognormal volatility", cpp.get("lognormal volatility"), () -> price(swap.get(),
                new EuropeanExercise(start), volatility(0.2, VolatilityType.ShiftedLognormal)));
        check.error("in arrears", cpp.get("in arrears"),
                () -> price(new IrregularSwap(VanillaSwap.Type.Payer, fixed(AMORTIZING),
                        floating(AMORTIZING, 0.0, true)), new EuropeanExercise(start), normal));
        check.error("no swap", cpp.get("no swap"), () -> {
            final IrregularSwaption.ArgumentsImpl arguments = new IrregularSwaption.ArgumentsImpl();
            arguments.validate();
        });
        check.error("fixed leg of a basket", cpp.get("fixed leg of a basket"),
                () -> new HaganIrregularSwaptionEngine.Basket(new IrregularSwap(VanillaSwap.Type.Payer,
                        floating(AMORTIZING, 0.0, false), floating(AMORTIZING, 0.0, false)), curve, normal));
        check.error("floating leg of a basket", cpp.get("floating leg of a basket"),
                () -> new HaganIrregularSwaptionEngine.Basket(
                        new IrregularSwap(VanillaSwap.Type.Payer, fixed(AMORTIZING), fixed(AMORTIZING)), curve,
                        normal));
        check.error("implied volatility", cpp.get("implied volatility"), () -> {
            final IrregularSwaption swaption = new IrregularSwaption(swap.get(), new EuropeanExercise(start));
            swaption.setPricingEngine(new HaganIrregularSwaptionEngine(normal, curve));
            swaption.impliedVolatility(1.0, curve, 0.1);
        });
        check.error("implied volatility after the exercise", cpp.get("implied volatility after the exercise"),
                () -> new IrregularSwaption(swap.get(), new EuropeanExercise(yesterday)).impliedVolatility(1.0, curve,
                        0.1));
        check.assertNoDifference();
    }

    @Test
    public void settlementsAndExpiryAreThoseOfCpp() {
        final JSONArray settlements = (JSONArray) reference.getCase("settlements").expectedRaw();
        check.same("physical", settlements.get(0), IrregularSettlement.Type.Physical::toString);
        check.same("cash", settlements.get(1), IrregularSettlement.Type.Cash::toString);
        check.value("after the exercise", reference.getCase("after the exercise").expectedRaw(),
                () -> price(new IrregularSwap(VanillaSwap.Type.Payer, fixed(AMORTIZING),
                        floating(AMORTIZING, 0.0, false)), new EuropeanExercise(today.sub(1)),
                        volatility(0.005, VolatilityType.Normal)));
        check.assertNoDifference();
    }

    private double price(final IrregularSwap swap, final Exercise exercise,
            final Handle<SwaptionVolatilityStructure> volatility) {
        final IrregularSwaption swaption = new IrregularSwaption(swap, exercise);
        swaption.setPricingEngine(new HaganIrregularSwaptionEngine(volatility, curve));
        return swaption.NPV();
    }

    private Schedule schedule(final Period tenor) {
        return new Schedule(start, start.add(new Period(5, TimeUnit.Years)), tenor, new Target(),
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Backward, false);
    }

    private Leg fixed(final double[] nominals) {
        return new FixedRateLeg(schedule(new Period(1, TimeUnit.Years)), new Thirty360(Thirty360.Convention.BondBasis))
                .withNotionals(nominals).withCouponRates(RATES).Leg();
    }

    private Leg floating(final double[] nominals, final double spread, final boolean inArrears) {
        final double[] each = new double[2 * nominals.length];
        for (int i = 0; i < each.length; i++) {
            each[i] = nominals[i / 2];
        }
        final Leg leg = new IborLeg(schedule(new Period(6, TimeUnit.Months)), index).withNotionals(new Array(each))
                .withSpreads(spread).withPaymentDayCounter(new Actual360()).inArrears(inArrears).Leg();
        if (inArrears) {
            PricerSetter.setCouponPricer(leg, new BlackIborCouponPricer(new Handle<OptionletVolatilityStructure>(
                    new ConstantOptionletVolatility(0, new Target(), BusinessDayConvention.ModifiedFollowing, 0.20,
                            new Actual365Fixed()))));
        }
        return leg;
    }

    private static Handle<SwaptionVolatilityStructure> volatility(final double value, final VolatilityType type) {
        return new Handle<>(new ConstantSwaptionVolatility(0, new Target(), BusinessDayConvention.ModifiedFollowing,
                new Handle<Quote>(new SimpleQuote(value)), new Actual365Fixed(), type, 0.0));
    }

    private static double[] toArray(final JSONArray values) {
        final double[] result = new double[values.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.getDouble(i);
        }
        return result;
    }

    private static double[] toArray(final Array values) {
        final double[] result = new double[values.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.get(i);
        }
        return result;
    }
}
