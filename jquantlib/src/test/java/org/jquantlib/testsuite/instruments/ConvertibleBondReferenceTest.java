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

package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.cashflow.FractionalDividend;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.bonds.ConvertibleBond;
import org.jquantlib.instruments.bonds.ConvertibleFixedCouponBond;
import org.jquantlib.instruments.bonds.ConvertibleFloatingRateBond;
import org.jquantlib.instruments.bonds.ConvertibleZeroCouponBond;
import org.jquantlib.instruments.bonds.SoftCallability;
import org.jquantlib.math.Constants;
import org.jquantlib.methods.lattices.AdditiveEQPBinomialTree;
import org.jquantlib.methods.lattices.BinomialTree;
import org.jquantlib.methods.lattices.CoxRossRubinstein;
import org.jquantlib.methods.lattices.JarrowRudd;
import org.jquantlib.methods.lattices.Joshi4;
import org.jquantlib.methods.lattices.LeisenReimer;
import org.jquantlib.methods.lattices.Tian;
import org.jquantlib.methods.lattices.Trigeorgis;
import org.jquantlib.pricingengines.BinomialConvertibleEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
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
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Convertible bonds against C++: calls, puts, triggers, dividends, all exercises, all trees and the refusals. */
public class ConvertibleBondReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/convertible_bonds");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date ISSUE = new Date(18, Month.September, 2013);
    private static final Date MATURITY = new Date(18, Month.September, 2020);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    private SimpleQuote spot;
    private SimpleQuote spread;
    private Handle<Quote> underlying;
    private Handle<Quote> creditSpread;
    private Handle<YieldTermStructure> q;
    private Handle<YieldTermStructure> r;
    private BlackScholesMertonProcess process;
    private IborIndex index;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        IndexManager.getInstance().clearHistories();
        spot = new SimpleQuote(40.0);
        spread = new SimpleQuote(0.015);
        underlying = new Handle<Quote>(spot);
        creditSpread = new Handle<Quote>(spread);
        q = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, new Actual360()));
        r = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.05, new Actual365Fixed()));
        process = process(0.25);
        index = new Euribor6M(r);
        index.addFixing(new Date(16, Month.March, 2015), 0.01);
        index.addFixing(new Date(16, Month.September, 2015), 0.012);
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    private BlackScholesMertonProcess process(final double volatility) {
        return new BlackScholesMertonProcess(underlying, q, r, new Handle<BlackVolTermStructure>(
                new BlackConstantVol(TODAY.clone(), new Target(), volatility, new Actual365Fixed())));
    }

    private static Callability call(final double price, final Callability.Price.Type type,
            final Callability.Type side, final Date date) {
        return new Callability(new Callability.Price(price, type), side, date);
    }

    private static CallabilitySchedule calls(final int kind) {
        final Callability.Price.Type clean = Callability.Price.Type.Clean;
        final Callability.Price.Type dirty = Callability.Price.Type.Dirty;
        final Callability.Type call = Callability.Type.Call;
        final Callability.Type put = Callability.Type.Put;
        final CallabilitySchedule result = new CallabilitySchedule();
        if (kind == 1) {
            result.add(call(99.0, clean, call, new Date(18, Month.March, 2015)));
            result.add(call(104.0, clean, call, new Date(20, Month.March, 2017)));
            result.add(call(103.0, dirty, call, new Date(18, Month.September, 2018)));
            result.add(call(101.0, clean, call, new Date(10, Month.December, 2019)));
        } else if (kind == 2) {
            result.add(new SoftCallability(new Callability.Price(101.5, clean), new Date(18, Month.September, 2017),
                    1.20));
            result.add(call(105.0, clean, put, new Date(18, Month.September, 2018)));
            result.add(new SoftCallability(new Callability.Price(100.85, dirty), new Date(18, Month.September, 2019),
                    1.10));
        } else if (kind == 3) {
            result.add(call(104.0, clean, call, new Date(21, Month.September, 2020)));
        } else if (kind == 4) {
            result.add(call(90.0, clean, call, new Date(18, Month.September, 2015)));
            result.add(call(112.0, clean, put, new Date(21, Month.September, 2015)));
        }
        return result;
    }

    private static DividendSchedule dividends(final int kind) {
        final DividendSchedule result = new DividendSchedule();
        if (kind == 1) {
            for (int i = 0; i < 5; ++i) {
                result.add(new FixedDividend(0.8, new Date(20, Month.November, 2015 + i)));
            }
        } else if (kind == 2) {
            result.add(new FractionalDividend(0.03, 40.0, new Date(20, Month.November, 2016)));
            result.add(new FixedDividend(1.0, new Date(20, Month.May, 2018)));
        } else if (kind == 3) {
            result.add(new FixedDividend(60.0, new Date(20, Month.May, 2018)));
        }
        return result;
    }

    private static Exercise exercise(final int kind) {
        return switch (kind) {
            case 0 -> new EuropeanExercise(MATURITY.clone());
            case 1 -> new AmericanExercise(ISSUE.clone(), MATURITY.clone());
            case 2 -> new BermudanExercise(new Date[] {new Date(18, Month.September, 2017),
                    new Date(20, Month.March, 2018), new Date(18, Month.September, 2019), MATURITY.clone()});
            case 3 -> new AmericanExercise(new Date(1, Month.July, 2019), MATURITY.clone());
            default -> null;
        };
    }

    private static Schedule schedule(final Period tenor) {
        return new Schedule(ISSUE.clone(), MATURITY.clone(), tenor, new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Backward, false);
    }

    private ConvertibleBond bond(final int bond, final int exercise, final int call, final double ratio,
            final int settlementDays, final double redemption) {
        final Schedule schedule = schedule(new Period(6, TimeUnit.Months));
        final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);
        return switch (bond) {
            case 0 -> new ConvertibleZeroCouponBond(exercise(exercise), ratio, calls(call), ISSUE.clone(),
                    settlementDays, thirty, schedule(new Period(Frequency.Once)), redemption);
            case 1 -> new ConvertibleFixedCouponBond(exercise(exercise), ratio, calls(call), ISSUE.clone(),
                    settlementDays, new double[] {0.04}, thirty, schedule, redemption);
            case 2 -> new ConvertibleFloatingRateBond(exercise(exercise), ratio, calls(call), ISSUE.clone(),
                    settlementDays, index, 2, new double[] {0.004}, new Actual360(), schedule, redemption);
            default -> new ConvertibleFixedCouponBond(exercise(exercise), ratio, calls(call), ISSUE.clone(),
                    settlementDays, new double[] {0.03, 0.035, 0.05}, thirty, schedule, redemption,
                    new Period(10, TimeUnit.Days), new Target(), BusinessDayConvention.Preceding, false);
        };
    }

    @Test
    public void bonds() {
        for (final String name : REFERENCE.caseNames()) {
            if (!name.startsWith("bond/")) {
                continue;
            }
            final JSONObject inputs = REFERENCE.getCase(name).inputs();
            spot.setValue(inputs.getDouble("spot"));
            final java.util.function.Supplier<ConvertibleBond> deal = () -> {
                final ConvertibleBond bond = bond(inputs.getInt("bond"), inputs.getInt("exercise"),
                        inputs.getInt("call"), inputs.isNull("ratio") ? Constants.NULL_REAL : inputs.getDouble("ratio"),
                        inputs.getInt("settlementDays"), inputs.getDouble("redemption"));
                bond.setPricingEngine(new BinomialConvertibleEngine<CoxRossRubinstein>(CoxRossRubinstein.class,
                        process, inputs.getInt("steps"), creditSpread, dividends(inputs.getInt("dividend"))));
                return bond;
            };
            if (REFERENCE.getCase(name).expectedRaw() instanceof final String message) {
                check.error(name, message, () -> deal.get().NPV());
                continue;
            }
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final ConvertibleBond bond = deal.get();
            check.value(name + " NPV", cpp.get("NPV"), bond::NPV);
            check.value(name + " settlement value", cpp.get("settlement value"), bond::settlementValue);
            check.value(name + " accrued", cpp.get("accrued"), bond::accruedAmount);
            check.value(name + " cash flows", cpp.get("cash flows"), () -> bond.cashflows().size());
        }
        check.assertNoDifference();
    }

    private <T extends BinomialTree> void tree(final ConvertibleBond bond, final Class<T> tree) {
        check.values(tree.getSimpleName(), REFERENCE.getCase("tree/" + tree.getSimpleName()).expectedRaw(), () -> {
            bond.setPricingEngine(
                    new BinomialConvertibleEngine<T>(tree, process, 41, creditSpread, dividends(1)));
            final double before = bond.NPV();
            spread.setValue(0.04);
            final double after = bond.NPV();
            spread.setValue(0.015);
            return new double[] {before, after};
        });
    }

    @Test
    public void trees() {
        final ConvertibleBond bond = bond(1, 1, 2, 2.2, 3, 100.0);
        tree(bond, JarrowRudd.class);
        tree(bond, CoxRossRubinstein.class);
        tree(bond, AdditiveEQPBinomialTree.class);
        tree(bond, Trigeorgis.class);
        tree(bond, Tian.class);
        tree(bond, LeisenReimer.class);
        tree(bond, Joshi4.class);
        bond.setPricingEngine(new BinomialConvertibleEngine<CoxRossRubinstein>(CoxRossRubinstein.class,
                process(0.001), 5, creditSpread));
        check.error("refused", REFERENCE.getCase("tree/refused").expectedRaw(), bond::NPV);
        check.assertNoDifference();
    }
}
