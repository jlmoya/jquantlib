/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.pricingengines;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.AverageBasketPayoff;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Protection;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.ZeroCouponSwap;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.FloatingRateBond;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.equity.BatesModel;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.BlackFormula;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.ChoiAsianEngine;
import org.jquantlib.pricingengines.asian.FdBlackScholesAsianEngine;
import org.jquantlib.pricingengines.barrier.FdBlackScholesBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdBlackScholesRebateEngine;
import org.jquantlib.pricingengines.barrier.FdHestonBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonDoubleBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdHestonRebateEngine;
import org.jquantlib.pricingengines.basket.ChoiBasketEngine;
import org.jquantlib.pricingengines.basket.Fd2dBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.basket.FdndimBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.credit.IsdaCdsEngine;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdG2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdHullWhiteSwaptionEngine;
import org.jquantlib.pricingengines.vanilla.COSHestonEngine;
import org.jquantlib.pricingengines.vanilla.FdBatesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesShoutEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdCEVVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdCIRVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonHullWhiteVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdHestonVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdSabrVanillaEngine;
import org.jquantlib.processes.BatesProcess;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.CoxIngersollRossProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.HullWhiteProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;

/** Engines, instruments and formulas that are called with fewer arguments than they have, against C++. */
public class ShorterArgumentsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/shorter_arguments");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);
    private Date savedDate;
    private Handle<YieldTermStructure> r;
    private Handle<YieldTermStructure> q;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        r = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.05, dc));
        q = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, dc));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Object cpp(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private void price(final String name, final Instrument instrument, final PricingEngine engine) {
        instrument.setPricingEngine(engine);
        check.value(name, cpp(name), instrument::NPV);
    }

    private GeneralizedBlackScholesProcess process(final double spot, final double vol) {
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(spot)), q, r,
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), vol, dc)));
    }

    @Test
    public void optionEngines() {
        final GeneralizedBlackScholesProcess bs = process(100.0, 0.25);
        final GeneralizedBlackScholesProcess other = process(95.0, 0.3);
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final HestonModel heston = new HestonModel(new HestonProcess(r, q, spot, 0.06, 1.5, 0.05, 0.4, -0.6));
        final BatesModel bates =
                new BatesModel(new BatesProcess(r, q, spot, 0.06, 1.5, 0.05, 0.4, -0.6, 0.2, -0.1, 0.1));
        final HullWhiteProcess hullWhite = new HullWhiteProcess(r, 0.05, 0.01);
        final CoxIngersollRossProcess cir = new CoxIngersollRossProcess(0.3, 0.1, 0.05, 0.05);
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 105.0);
        final Exercise european = new EuropeanExercise(TODAY.add(365));
        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(3.0, TODAY.add(100)));

        final VanillaOption vanilla = new VanillaOption(payoff, european);
        final VanillaOption early = new VanillaOption(payoff, new AmericanExercise(TODAY, TODAY.add(365)));
        price("fd bs 2", early, new FdBlackScholesVanillaEngine(bs, 40));
        price("fd bs 4", early, new FdBlackScholesVanillaEngine(bs, 40, 60, 1));
        price("fd bs dividends 3", early, new FdBlackScholesVanillaEngine(bs, dividends, 40));
        price("fd heston 3", early, new FdHestonVanillaEngine(heston, 20, 40));
        price("fd heston dividends 4", early, new FdHestonVanillaEngine(heston, dividends, 20, 40));
        price("fd bates 3", vanilla, new FdBatesVanillaEngine(bates, 20, 40));
        price("fd heston hw 6", vanilla, new FdHestonHullWhiteVanillaEngine(heston, hullWhite, 0.2, 10, 20, 10));
        price("fd cir 7", vanilla, new FdCIRVanillaEngine(cir, bs, 10, 30, 10, 0, 0.2));
        price("fd shout 2", early, new FdBlackScholesShoutEngine(bs, 40));
        price("cos 2", vanilla, new COSHestonEngine(heston, 12.0));
        final VanillaOption forward = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 1.05), european);
        price("fd cev 5", forward, new FdCEVVanillaEngine(1.0, 0.3, 0.7, r, 30));
        price("fd sabr 7", forward, new FdSabrVanillaEngine(1.0, 0.3, 0.7, 0.4, -0.3, r, 5));

        final BarrierOption barrier = new BarrierOption(BarrierType.DownOut, 80.0, 2.0, payoff, european);
        price("fd barrier 2", barrier, new FdBlackScholesBarrierEngine(bs, 40));
        price("fd barrier dividends 3", barrier, new FdBlackScholesBarrierEngine(bs, dividends, 40));
        price("fd rebate 3", barrier, new FdBlackScholesRebateEngine(bs, 40, 60));
        price("fd heston barrier 3", barrier, new FdHestonBarrierEngine(heston, 20, 40));
        price("fd heston rebate 3", barrier, new FdHestonRebateEngine(heston, 20, 40));
        price("fd heston double barrier 3",
                new DoubleBarrierOption(DoubleBarrierType.KnockOut, 70.0, 140.0, 0.0, payoff, european),
                new FdHestonDoubleBarrierEngine(heston, 20, 40));

        final List<Date> dates = List.of(TODAY.add(90), TODAY.add(180), TODAY.add(270), TODAY.add(365));
        final DiscreteAveragingAsianOption asian =
                new DiscreteAveragingAsianOption(AverageType.Arithmetic, 0.0, 0, dates, payoff, european);
        price("choi asian 2", asian, new ChoiAsianEngine(bs, 10.0));
        price("fd asian 3", asian, new FdBlackScholesAsianEngine(bs, 20, 40));
        final BasketOption basket = new BasketOption(
                new AverageBasketPayoff(new PlainVanillaPayoff(Option.Type.Call, 100.0), 2), european);
        final Matrix rho = new Matrix(new double[][] {{1.0, 0.4}, {0.4, 1.0}});
        final List<GeneralizedBlackScholesProcess> both = List.of(bs, other);
        price("choi basket 2", basket, new ChoiBasketEngine(both, rho));
        price("fd 2d 5", basket, new Fd2dBlackScholesVanillaEngine(bs, other, 0.4, 20, 20));
        price("fd n-dim 3", basket, new FdndimBlackScholesVanillaEngine(both, rho, 20));
        check.assertNoDifference();
    }

    private Schedule schedule(final int months) {
        return new Schedule(new Date(20, Month.October, 2015), new Date(20, Month.October, 2019),
                new Period(months, TimeUnit.Months), new Target(), BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Backward, false);
    }

    @Test
    public void swaps() {
        final IborIndex euribor = new Euribor(new Period(6, TimeUnit.Months), r);
        final Eonia eonia = new Eonia(r);
        final Date start = new Date(20, Month.October, 2015);
        final Date end = new Date(20, Month.October, 2019);
        final Schedule annual = schedule(12);
        final Schedule semi = schedule(6);
        final DayCounter act360 = new Actual360();
        final PricingEngine discounting = new DiscountingSwapEngine(q);
        final VanillaSwap underlying = new MakeVanillaSwap(new Period(4, TimeUnit.Years), euribor, 0.05)
                .withEffectiveDate(start).value();
        final Swaption swaption = new Swaption(underlying, new EuropeanExercise(TODAY.add(30)));
        price("fd g2 2", swaption, new FdG2SwaptionEngine(new G2(r), 10));
        price("fd hull-white 2", swaption, new FdHullWhiteSwaptionEngine(new HullWhite(r), 20));
        price("black swaption 3", swaption, new BlackSwaptionEngine(r, 0.2, act360));
        price("discounting swap 3", underlying,
                new DiscountingSwapEngine(q, null, new Date(18, Month.September, 2015)));

        final VanillaSwap.Type payer = VanillaSwap.Type.Payer;
        price("ois 8", new OvernightIndexedSwap(payer, 100.0, annual, 0.04, act360, eonia, 0.001, 2), discounting);
        price("ois 11", new OvernightIndexedSwap(payer, 100.0, annual, 0.04, act360, eonia, 0.001, 2,
                BusinessDayConvention.Following, new Target(), true), discounting);
        price("float-float 9",
                new FloatFloatSwap(payer, 100.0, 90.0, semi, euribor, act360, semi, euribor, thirty), discounting);
        final double[] four = new double[4];
        final double[] eight = new double[8];
        final double[] rates = new double[4];
        Arrays.fill(four, 100.0);
        Arrays.fill(eight, 90.0);
        Arrays.fill(rates, 0.04);
        price("nonstandard 12", new NonstandardSwap(payer, four, eight, annual, rates, thirty, semi, euribor, 1.0,
                0.002, act360, true), discounting);
        price("zero-coupon 7", new ZeroCouponSwap(payer, 100.0, start, end, 20.0, euribor, new Target()),
                discounting);
        price("zero-coupon 8", new ZeroCouponSwap(payer, 100.0, start, end, 0.05, thirty, euribor, new Target()),
                discounting);
        check.assertNoDifference();
    }

    @Test
    public void creditDefaultSwaps() {
        final Handle<DefaultProbabilityTermStructure> credit =
                new Handle<DefaultProbabilityTermStructure>(new FlatHazardRate(TODAY.clone(), 0.02, dc));
        final Schedule quarterly = new Schedule(new Date(20, Month.September, 2015),
                new Date(20, Month.December, 2020), new Period(3, TimeUnit.Months), new WeekendsOnly(),
                BusinessDayConvention.Following, BusinessDayConvention.Unadjusted, DateGeneration.Rule.CDS, false);
        price("cds 7", new CreditDefaultSwap(Protection.Side.Buyer, 100.0, 0.01, quarterly,
                BusinessDayConvention.Following, new Actual360(), false), new MidPointCdsEngine(credit, 0.4, r));
        final CreditDefaultSwap upfront = new CreditDefaultSwap(Protection.Side.Buyer, 100.0, 0.03, 0.01, quarterly,
                BusinessDayConvention.Following, new Actual360());
        price("cds upfront 7", upfront, new MidPointCdsEngine(credit, 0.4, r));
        price("isda 4", upfront, new IsdaCdsEngine(credit, 0.4, r, false));
        check.value("implied hazard rate 4", cpp("implied hazard rate 4"),
                () -> upfront.impliedHazardRate(1.0, r, dc, 0.3));
        check.assertNoDifference();
    }

    @Test
    public void bonds() {
        final FixedRateBond bond = new FixedRateBond(3, 100.0, schedule(6), new double[] {0.04}, thirty,
                BusinessDayConvention.ModifiedFollowing, 101.0, new Date(20, Month.October, 2015), new Target());
        price("fixed-rate bond 9", bond, new DiscountingBondEngine(r));
        price("floater 9", new FloatingRateBond(3, 100.0, schedule(6),
                new Euribor(new Period(6, TimeUnit.Months), r), new Actual360(), BusinessDayConvention.Following, 3,
                new Array(new double[] {1.1}), new Array(new double[] {0.002})), new DiscountingBondEngine(r));

        new Settings().setEvaluationDate(new Date(14, Month.March, 2016));
        final Bond.Price clean = new Bond.Price(98.0, Bond.Price.Type.Clean);
        final Compounding comp = Compounding.Compounded;
        final Frequency freq = Frequency.Semiannual;
        final YieldTermStructure curve = r.currentLink();
        final List<DoubleSupplier> functions = List.of(
                () -> BondFunctions.previousCashFlow(bond) < 0 ? 0.0 : 1.0,
                () -> BondFunctions.nextCashFlow(bond),
                () -> BondFunctions.nextCashFlowAmount(bond),
                () -> BondFunctions.accrualPeriod(bond),
                () -> BondFunctions.accrualDays(bond),
                () -> BondFunctions.accruedPeriod(bond),
                () -> BondFunctions.accruedDays(bond),
                () -> BondFunctions.dirtyPrice(bond, 0.045, thirty, comp, freq),
                () -> BondFunctions.cleanPrice(bond, curve, 0.01, comp, freq),
                () -> BondFunctions.dirtyPrice(bond, curve, 0.01, comp, freq),
                () -> BondFunctions.bps(bond, 0.045, thirty, comp, freq),
                () -> BondFunctions.yield(bond, clean, thirty, comp, freq, new Date(), 1e-12),
                () -> BondFunctions.duration(bond, 0.045, thirty, comp, freq),
                () -> BondFunctions.duration(bond, 0.045, thirty, comp, freq, Duration.Macaulay),
                () -> BondFunctions.convexity(bond, 0.045, thirty, comp, freq),
                () -> BondFunctions.basisPointValue(bond, 0.045, thirty, comp, freq),
                () -> BondFunctions.yieldValueBasisPoint(bond, 0.045, thirty, comp, freq),
                () -> BondFunctions.zSpread(bond, clean, curve, comp, freq),
                () -> bond.yield(clean, thirty, comp, freq),
                () -> bond.yield(clean, thirty, comp, freq, new Date(), 1e-12));
        compare("bond functions", functions);
        check.dates("bond dates", cpp("bond dates"), () -> List.of(BondFunctions.nextCashFlowDate(bond),
                BondFunctions.accrualStartDate(bond), BondFunctions.accrualEndDate(bond),
                BondFunctions.referencePeriodStart(bond), BondFunctions.referencePeriodEnd(bond)));
        check.assertNoDifference();
    }

    private void compare(final String name, final List<DoubleSupplier> functions) {
        final JSONArray expected = (JSONArray) cpp(name);
        check.same(name + " number", expected.length(), functions::size);
        for (int i = 0; i < functions.size(); ++i) {
            check.value(name + " " + i, expected.get(i), functions.get(i));
        }
    }

    @Test
    public void blackFormulas() {
        final double k = 0.045;
        final double f = 0.05;
        final double sd = 0.3;
        final double df = 0.9;
        final Option.Type type = Option.Type.Call;
        final PlainVanillaPayoff call = new PlainVanillaPayoff(type, k);
        final double value = BlackFormula.blackFormula(type, k, f, sd);
        final double atm = BlackFormula.blackFormula(type, f, f, sd);
        compare("black formulas", List.of(
                () -> BlackFormula.blackFormulaForwardDerivative(type, k, f, sd),
                () -> BlackFormula.blackFormulaForwardDerivative(type, k, f, sd, df),
                () -> BlackFormula.blackFormulaForwardDerivative(call, f, sd),
                () -> BlackFormula.blackFormulaForwardDerivative(call, f, sd, df),
                () -> BlackFormula.blackFormulaImpliedStdDevChambers(type, k, f, value, atm),
                () -> BlackFormula.blackFormulaImpliedStdDevChambers(type, k, f, df * value, df * atm, df),
                () -> BlackFormula.blackFormulaImpliedStdDevChambers(call, f, value, atm),
                () -> BlackFormula.blackFormulaImpliedStdDevChambers(call, f, df * value, df * atm, df),
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(type, k, f, value),
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(type, k, f, df * value, df),
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(call, f, value),
                () -> BlackFormula.blackFormulaImpliedStdDevApproximationRS(call, f, df * value, df),
                () -> BlackFormula.blackFormulaImpliedStdDevLiRS(type, k, f, value, 1.0, 0.0, 0.25),
                () -> BlackFormula.blackFormulaImpliedStdDevLiRS(call, f, value),
                () -> BlackFormula.blackFormulaImpliedStdDevLiRS(call, f, df * value, df),
                () -> BlackFormula.blackFormulaImpliedStdDevLiRS(call, f, value, 1.0, 0.0, 0.25),
                () -> BlackFormula.blackFormulaCashItmProbability(call, f, sd),
                () -> BlackFormula.blackFormulaAssetItmProbability(call, f, sd),
                () -> BlackFormula.blackFormulaVolDerivative(k, f, sd, 2.0, df),
                () -> BlackFormula.blackFormulaStdDevSecondDerivative(call, f, sd),
                () -> BlackFormula.blackFormulaStdDevSecondDerivative(call, f, sd, df),
                () -> BlackFormula.bachelierBlackFormulaForwardDerivative(type, k, f, 0.01),
                () -> BlackFormula.bachelierBlackFormulaForwardDerivative(call, f, 0.01),
                () -> BlackFormula.bachelierBlackFormulaStdDevDerivative(k, f, 0.01),
                () -> BlackFormula.bachelierBlackFormulaStdDevDerivative(call, f, 0.01)));
        check.assertNoDifference();
    }
}
