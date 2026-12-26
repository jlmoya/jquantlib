/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.basismodels.IborLegCashFlows;
import org.jquantlib.experimental.callablebonds.CallableBond;
import org.jquantlib.experimental.callablebonds.CallableBondVolatilityStructure;
import org.jquantlib.experimental.catbonds.BetaRisk;
import org.jquantlib.experimental.catbonds.FloatingCatBond;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.CdsOption;
import org.jquantlib.experimental.credit.GaussianLHPLossModel;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.NthToDefault;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.credit.SyntheticCdo;
import org.jquantlib.experimental.exoticoptions.EverestOption;
import org.jquantlib.experimental.exoticoptions.HimalayaOption;
import org.jquantlib.experimental.exoticoptions.PagodaOption;
import org.jquantlib.experimental.exoticoptions.PartialBarrier;
import org.jquantlib.experimental.exoticoptions.PartialTimeBarrierOption;
import org.jquantlib.experimental.exoticoptions.SoftBarrierOption;
import org.jquantlib.experimental.exoticoptions.TwoAssetCorrelationOption;
import org.jquantlib.experimental.finitedifferences.FdKlugeExtOUSpreadEngine;
import org.jquantlib.experimental.finitedifferences.FdmVPPStepCondition;
import org.jquantlib.experimental.finitedifferences.FdmVPPStepConditionFactory;
import org.jquantlib.experimental.finitedifferences.Glued1dMesher;
import org.jquantlib.experimental.finitedifferences.VanillaVPPOption;
import org.jquantlib.experimental.futures.PerpetualFutures;
import org.jquantlib.experimental.math.GaussNonCentralChiSquaredPolynomial;
import org.jquantlib.experimental.math.LaplaceInterpolation;
import org.jquantlib.experimental.processes.ExtOUWithJumpsProcess;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess;
import org.jquantlib.experimental.processes.KlugeExtOUProcess;
import org.jquantlib.experimental.varianceoption.VarianceOption;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MultiAssetOption;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Protection;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** What the experimental classes refuse, with the words of C++. */
public class ExperimentalMessagesTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private final ReferenceReader reference = ReferenceReader.load("experimental/experimental_messages");
    private final ReferenceCheck check = new ReferenceCheck();

    private final Date today = new Date(16, Month.September, 2015);
    private final Date inOneYear = today.add(years(1));
    private final Exercise exercise = new EuropeanExercise(inOneYear);
    private final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 100.0);
    private final List<Date> fixings = List.of(today.add(new Period(6, TimeUnit.Months)), inOneYear);

    private Handle<YieldTermStructure> curve;
    private Schedule schedule;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
        schedule = new MakeSchedule().from(today.add(5)).to(today.add(5).add(years(5)))
                .withTenor(new Period(3, TimeUnit.Months)).withCalendar(new Target()).schedule();
    }

    private static class OtherArguments implements Instrument.Arguments {
        @Override
        public void validate() {
            // everything is fine
        }
    }

    /** Calculates nothing. */
    private static final class ForeignEngine extends GenericEngine<Instrument.Arguments, Instrument.ResultsImpl> {
        private ForeignEngine(final Instrument.Arguments arguments, final Instrument.ResultsImpl results) {
            super(arguments, results);
        }

        @Override
        public void calculate() {
            results_.value = 1.0;
        }
    }

    private void refusesArguments(final String name, final Instrument instrument,
            final Instrument.Arguments foreign) {
        instrument.setPricingEngine(new ForeignEngine(foreign, new Instrument.ResultsImpl()));
        check.error("arguments, " + name, expected("arguments").get(name), instrument::NPV);
    }

    private void refusesResults(final String name, final Instrument instrument, final Instrument.Arguments arguments,
            final Instrument.ResultsImpl foreign) {
        instrument.setPricingEngine(new ForeignEngine(arguments, foreign));
        check.error("results, " + name, expected("results").get(name), instrument::NPV);
    }

    @Test
    public void argumentsAndResultsOfAnotherInstrument() {
        final Basket basket = basket();
        final NthToDefault ntd = new NthToDefault(basket, 1, Protection.Side.Seller, schedule, 0.0, 0.02,
                new Actual360(), 300.0, true);
        final SyntheticCdo cdo = new SyntheticCdo(basket, Protection.Side.Seller, schedule, 0.0, 0.02,
                new Actual360(), BusinessDayConvention.Following);
        final CdsOption cdsOption = new CdsOption(new CreditDefaultSwap(Protection.Side.Seller, 100.0, 0.01, schedule,
                BusinessDayConvention.Following, new Actual360()), exercise);
        final EverestOption everest = new EverestOption(100.0, 0.1, exercise);
        final FloatingCatBond catBond = new FloatingCatBond(0, 100.0, schedule, new Euribor3M(curve), new Actual360(),
                null);

        refusesArguments("NthToDefault", ntd, new OtherArguments());
        refusesArguments("SyntheticCDO", cdo, new OtherArguments());
        refusesArguments("CdsOption", cdsOption, new CreditDefaultSwap.ArgumentsImpl());
        refusesArguments("DoubleBarrierOption",
                new DoubleBarrierOption(DoubleBarrierType.KnockIn, 90.0, 110.0, 0.0, call, exercise),
                new OneAssetOption.ArgumentsImpl());
        refusesArguments("PerpetualFutures", new PerpetualFutures(PerpetualFutures.PayoffType.Linear),
                new OtherArguments());
        refusesArguments("SoftBarrierOption",
                new SoftBarrierOption(BarrierType.DownIn, 90.0, 95.0, call, exercise),
                new OneAssetOption.ArgumentsImpl());
        refusesArguments("PagodaOption", new PagodaOption(fixings, 0.2, 0.6), new MultiAssetOption.ArgumentsImpl());
        refusesArguments("TwoAssetCorrelationOption",
                new TwoAssetCorrelationOption(Option.Type.Call, 100.0, 110.0, exercise),
                new MultiAssetOption.ArgumentsImpl());
        refusesArguments("PartialTimeBarrierOption", new PartialTimeBarrierOption(BarrierType.DownOut,
                PartialBarrier.Start, 90.0, 0.0, fixings.get(0), call, exercise), new OneAssetOption.ArgumentsImpl());
        refusesArguments("EverestOption", everest, new MultiAssetOption.ArgumentsImpl());
        refusesArguments("HimalayaOption", new HimalayaOption(fixings, 100.0), new MultiAssetOption.ArgumentsImpl());
        refusesArguments("VarianceOption", new VarianceOption(call, 100.0, today, inOneYear), new OtherArguments());
        refusesArguments("VanillaVPPOption", new VanillaVPPOption(2.0, 8.0, 40.0, 2, 2, 20.0, 1000.0,
                new SwingExercise(today, today.add(1), 3600)), new MultiAssetOption.ArgumentsImpl());
        refusesArguments("CatBond", catBond, new Bond.ArgumentsImpl());

        refusesResults("NthToDefault", ntd, new NthToDefault.ArgumentsImpl() {
            @Override
            public void validate() {
                // everything is fine
            }
        }, new Instrument.ResultsImpl());
        refusesResults("SyntheticCDO", cdo, new SyntheticCdo.ArgumentsImpl() {
            @Override
            public void validate() {
                // everything is fine
            }
        }, new Instrument.ResultsImpl());
        refusesResults("CdsOption", cdsOption, new CdsOption.ArgumentsImpl() {
            @Override
            public void validate() {
                // everything is fine
            }
        }, new Instrument.ResultsImpl());
        refusesResults("EverestOption", everest, new EverestOption.ArgumentsImpl(),
                new MultiAssetOption.ResultsImpl());
        refusesResults("CatBond", catBond, new FloatingCatBond.ArgumentsImpl() {
            @Override
            public void validate() {
                // the bond has no notional risk
            }
        }, new Bond.ResultsImpl());
        check.assertNoDifference();
    }

    /** Ten years, bonds up to five years, strikes from 1% to 10%. */
    private static final class LimitedVolatility extends CallableBondVolatilityStructure {
        private LimitedVolatility(final Date referenceDate) {
            super(referenceDate, new NullCalendar(), new Actual365Fixed());
        }

        @Override
        public Date maxDate() {
            return referenceDate().add(years(10));
        }

        @Override
        public Period maxBondTenor() {
            return years(5);
        }

        @Override
        public double minStrike() {
            return 0.01;
        }

        @Override
        public double maxStrike() {
            return 0.1;
        }

        @Override
        protected double volatilityImpl(final double optionTime, final double bondLength, final double strike) {
            return 0.2;
        }

        @Override
        protected SmileSection smileSectionImpl(final double optionTime, final double bondLength) {
            return new FlatSmileSection(optionTime, 0.2, new Actual365Fixed());
        }
    }

    @Test
    public void callableBonds() {
        final JSONObject cpp = expected("callable bonds");
        final CallableBondVolatilityStructure vol = new LimitedVolatility(today);
        final CallableBond.CallableBondArgumentsImpl arguments = new CallableBond.CallableBondArgumentsImpl();
        arguments.settlementDate = today;
        arguments.redemption = -5.5;

        check.error("redemption", cpp.get("redemption"), arguments::validate);
        check.error("negative tenor", cpp.get("negative tenor"), () -> vol.volatility(inOneYear, years(-1), 0.05));
        check.error("long tenor", cpp.get("long tenor"), () -> vol.volatility(inOneYear, years(6), 0.05));
        check.error("strike", cpp.get("strike"), () -> vol.volatility(inOneYear, years(5), 0.12345678));
        check.error("negative length", cpp.get("negative length"), () -> vol.volatility(1.0, -0.25, 0.05));
        check.error("long length", cpp.get("long length"), () -> vol.volatility(1.0, 5.25, 0.05));
        check.error("strike by times", cpp.get("strike by times"), () -> vol.volatility(1.0, 5.0, 0.005));
        check.error("late option", cpp.get("late option"), () -> vol.volatility(10.5, 5.0, 0.05));
        check.error("smile of a negative tenor", cpp.get("smile of a negative tenor"),
                () -> vol.smileSection(inOneYear, new Period(-3, TimeUnit.Months)));
        check.value("extrapolated", cpp.get("extrapolated"), () -> vol.volatility(inOneYear, years(6), 0.5, true));
        check.assertNoDifference();
    }

    @Test
    public void catBonds() {
        final JSONObject cpp = expected("cat bonds");
        for (final DateGeneration.Rule rule : DateGeneration.Rule.values()) {
            if ("no error".equals(cpp.getString(rule.toString()))) {
                check.same(rule.toString(), Boolean.TRUE, () -> !catBond(rule).cashflows().isEmpty());
            } else {
                check.error(rule.toString(), cpp.get(rule.toString()), () -> catBond(rule));
            }
        }
        check.error("mean", cpp.get("mean"), () -> new BetaRisk(100.0, 50.0, 100.5, 10.0));
        check.error("standard deviation", cpp.get("standard deviation"),
                () -> new BetaRisk(100.0, 50.0, 50.0, 60.25));
        check.assertNoDifference();
    }

    private FloatingCatBond catBond(final DateGeneration.Rule rule) {
        return new FloatingCatBond(0, 100.0, today, today.add(years(5)), Frequency.Quarterly, new Target(),
                new Euribor3M(curve), new Actual360(), null, BusinessDayConvention.Following,
                BusinessDayConvention.Following, 2, new Array(new double[] {1.0}), new Array(new double[] {0.0}),
                new Array(0), new Array(0), false, 100.0, today, today.add(new Period(1, TimeUnit.Months)), rule,
                false);
    }

    @Test
    public void finiteDifferences() {
        final JSONObject cpp = expected("finite differences");
        final VanillaVPPOption.ArgumentsImpl both = new VanillaVPPOption.ArgumentsImpl();
        both.tMinUp = 2;
        both.tMinDown = 2;
        both.nStarts = 3;
        both.nRunningHours = 4;
        final VanillaVPPOption.ArgumentsImpl hours = new VanillaVPPOption.ArgumentsImpl();
        hours.tMinUp = 2;
        hours.tMinDown = 2;
        hours.nStarts = VanillaVPPOption.NULL_INT;
        hours.nRunningHours = 4;
        final FdmVPPStepConditionFactory factory = new FdmVPPStepConditionFactory(hours);

        final ExtendedOrnsteinUhlenbeckProcess ou = new ExtendedOrnsteinUhlenbeckProcess(1.0, 0.2, 3.0, x -> 3.0);
        final ExtOUWithJumpsProcess kluge = new ExtOUWithJumpsProcess(ou, 0.0, 5.0, 4.0, 4.0);
        final FdKlugeExtOUSpreadEngine engine = new FdKlugeExtOUSpreadEngine(new KlugeExtOUProcess(0.5, kluge, ou),
                curve.currentLink(), 5, 10, 5, 10);
        final BasketOption.ArgumentsImpl arguments = (BasketOption.ArgumentsImpl) engine.getArguments();
        arguments.payoff = call;
        arguments.exercise = exercise;

        check.error("starts and hours", cpp.get("starts and hours"), () -> new FdmVPPStepConditionFactory(both));
        check.error("mesher for hours", cpp.get("mesher for hours"), factory::stateMesher);
        check.error("condition for hours", cpp.get("condition for hours"),
                () -> factory.build(new FdmVPPStepCondition.Mesher(0, null), 0.0, null, null));
        check.error("glued", cpp.get("glued"),
                () -> new Glued1dMesher(new Uniform1dMesher(0.0, 1.5, 5), new Uniform1dMesher(1.25, 2.0, 5)));
        check.error("spread payoff", cpp.get("spread payoff"), engine::calculate);
        check.assertNoDifference();
    }

    @Test
    public void math() {
        final JSONObject cpp = expected("math");
        final LaplaceInterpolation interpolation = new LaplaceInterpolation(
                i -> i[0] == 1 ? Constants.NULL_REAL : (double) (i[0] + i[1]),
                new double[][] {{0.0, 1.0, 2.0}, {0.0, 1.0}});
        check.error("moment", cpp.get("moment"), () -> new GaussNonCentralChiSquaredPolynomial(4.0, 1.0).moment(28));
        check.error("coordinates", cpp.get("coordinates"), () -> interpolation.op(new int[] {1, 0, 0}));
        check.value("interpolated", cpp.get("interpolated"), () -> interpolation.op(new int[] {1, 0}));
        check.assertNoDifference();
    }

    @Test
    public void largeHomogeneousPool() {
        final JSONObject cpp = expected("large homogeneous pool");
        final Basket basket = basket();
        basket.setLossModel(new GaussianLHPLossModel(0.3, List.of(0.4, 0.4, 0.4)));
        check.error("percentile", cpp.get("percentile"), () -> basket.percentile(inOneYear, 1.5));
        check.error("expected shortfall", cpp.get("expected shortfall"),
                () -> basket.expectedShortfall(inOneYear, -0.5));
        check.assertNoDifference();
    }

    @Test
    public void swaptionCashFlows() {
        final Leg leg = new FixedRateLeg(schedule, new Actual360()).withNotionals(100.0).withCouponRates(0.02).Leg();
        leg.add(2, new SimpleCashFlow(1.0, leg.get(1).date()));
        check.error("no coupon", expected("swaption cash flows").get("no coupon"),
                () -> new IborLegCashFlows(leg, curve));
        check.assertNoDifference();
    }

    private JSONObject expected(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private Basket basket() {
        final Handle<DefaultProbabilityTermStructure> hazard = new Handle<>(
                new FlatHazardRate(today, 0.02, new Actual365Fixed()));
        final NorthAmericaCorpDefaultKey key = new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec,
                new Period(), 1.0);
        final Pool pool = new Pool();
        final List<String> names = List.of("a", "b", "c");
        final List<Double> notionals = new ArrayList<>();
        for (final String name : names) {
            pool.add(name, new Issuer(List.of(new Issuer.KeyCurvePair(key, hazard)),
                    new TreeSet<>(Issuer.EARLIER_THAN)), key);
            notionals.add(100.0);
        }
        return baskets.track(new Basket(today, names, notionals, pool, 0.0, 1.0));
    }
}
