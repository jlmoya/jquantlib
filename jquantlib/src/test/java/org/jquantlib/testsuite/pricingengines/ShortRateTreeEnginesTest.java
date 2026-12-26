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
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.callablebonds.CallableBond;
import org.jquantlib.experimental.callablebonds.CallableFixedRateBond;
import org.jquantlib.experimental.callablebonds.CallableZeroCouponBond;
import org.jquantlib.experimental.callablebonds.TreeCallableFixedRateBondEngine;
import org.jquantlib.experimental.callablebonds.TreeCallableZeroCouponBondEngine;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.Cap;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Collar;
import org.jquantlib.instruments.Floor;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.BlackKarasinski;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.TreeCapFloorEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

/** The tree engines of short-rate models after a change of the model, against C++. */
public class ShortRateTreeEnginesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/short_rate_tree_engines");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Calendar CALENDAR = new Target();

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private Date savedDate;
    private RelinkableHandle<YieldTermStructure> curve;
    private IborIndex euribor;
    private Date expiry;
    private Date start;
    private Schedule semiannual;
    private TimeGrid grid;
    private CoxIngersollRoss cir;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new RelinkableHandle<>(flat(0.03));
        euribor = new Euribor6M(curve);
        expiry = CALENDAR.advance(TODAY, 1, TimeUnit.Years);
        start = CALENDAR.advance(expiry, 2, TimeUnit.Days);
        semiannual = schedule(new Period(6, TimeUnit.Months));
        final List<Double> times = new ArrayList<>(List.of(dc.yearFraction(TODAY, expiry)));
        for (final Date d : semiannual.dates()) {
            times.add(dc.yearFraction(TODAY, d));
        }
        grid = new TimeGrid(times, 40);
        cir = new CoxIngersollRoss(0.03, 0.04, 0.3, 0.05);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private YieldTermStructure flat(final double rate) {
        return new FlatForward(TODAY.clone(), rate, dc);
    }

    private Schedule schedule(final Period tenor) {
        return new Schedule(start, CALENDAR.advance(start, 5, TimeUnit.Years), tenor, CALENDAR,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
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

    @Test
    public void swaptions() {
        final Schedule annual = schedule(new Period(1, TimeUnit.Years));
        final VanillaSwap swap = new VanillaSwap(VanillaSwap.Type.Payer, 1.0e6, annual, 0.031,
                new Thirty360(Thirty360.Convention.BondBasis), semiannual, euribor, 0.0, new Actual360());
        final Map<String, Exercise> all = new LinkedHashMap<>();
        all.put("european swaption/", new EuropeanExercise(expiry));
        all.put("bermudan swaption/",
                new BermudanExercise(new Date[] {expiry, annual.date(1), annual.date(3)}));
        all.forEach((name, exercise) -> {
            final Swaption swaption = new Swaption(swap, exercise);
            final RelinkableHandle<ShortRateModel> model = new RelinkableHandle<>();
            swaption.setPricingEngine(new TreeSwaptionEngine(model, 40));
            compare(name + "empty handle", swaption::NPV);
            model.linkTo(new HullWhite(curve, 0.05, 0.008));
            compare(name + "first model", swaption::NPV);
            final HullWhite second = new HullWhite(curve, 0.1, 0.012);
            model.linkTo(second);
            compare(name + "second model", swaption::NPV);
            second.setParams(new Array(new double[] {0.02, 0.01}));
            compare(name + "other parameters", swaption::NPV);
            model.linkTo(new BlackKarasinski(curve, 0.1, 0.2));
            compare(name + "black-karasinski", swaption::NPV);
            model.linkTo(cir);
            compare(name + "cir without a curve", swaption::NPV);
            swaption.setPricingEngine(new TreeSwaptionEngine(model, 40, curve));
            compare(name + "cir", swaption::NPV);
            final HullWhite third = new HullWhite(curve, 0.05, 0.008);
            swaption.setPricingEngine(new TreeSwaptionEngine(third, grid));
            compare(name + "grid", swaption::NPV);
            third.setParams(new Array(new double[] {0.02, 0.01}));
            compare(name + "grid, other parameters", swaption::NPV);
        });
        check.error("no steps", REFERENCE.getCase("swaption/no steps").expectedRaw(),
                () -> new TreeSwaptionEngine(new Handle<ShortRateModel>(cir), 0));
        check.error("grid without a model", REFERENCE.getCase("swaption/grid without a model").expectedRaw(),
                () -> new TreeSwaptionEngine(null, grid));
        check.assertNoDifference();
    }

    @Test
    public void capsAndFloors() {
        final Leg leg = new IborLeg(semiannual, euribor).withNotionals(1.0e6).withPaymentDayCounter(new Actual360())
                .Leg();
        final Map<String, CapFloor> all = new LinkedHashMap<>();
        all.put("cap/", new Cap(leg, List.of(0.032)));
        all.put("floor/", new Floor(leg, List.of(0.028)));
        all.put("collar/", new Collar(leg, List.of(0.035), List.of(0.025)));
        all.forEach((type, instrument) -> {
            for (final boolean withGrid : new boolean[] {false, true}) {
                final String name = type + (withGrid ? "grid, " : "");
                final HullWhite model = new HullWhite(curve, 0.05, 0.008);
                instrument.setPricingEngine(withGrid ? new TreeCapFloorEngine(model, grid)
                        : new TreeCapFloorEngine(model, 40));
                compare(name + "model", instrument::NPV);
                model.setParams(new Array(new double[] {0.02, 0.01}));
                compare(name + "other parameters", instrument::NPV);
                curve.linkTo(flat(0.035));
                compare(name + "other curve", instrument::NPV);
                curve.linkTo(flat(0.03));
                compare(name + "first curve again", instrument::NPV);
            }
            instrument.setPricingEngine(new TreeCapFloorEngine(cir, 40, curve));
            compare(type + "cir", instrument::NPV);
            instrument.setPricingEngine(new TreeCapFloorEngine(cir, 40));
            compare(type + "cir without a curve", instrument::NPV);
            instrument.setPricingEngine(new TreeCapFloorEngine(null, 40));
            compare(type + "without a model", instrument::NPV);
        });
        check.error("no steps", REFERENCE.getCase("cap/no steps").expectedRaw(), () -> new TreeCapFloorEngine(cir, 0));
        check.error("grid without a model", REFERENCE.getCase("cap/grid without a model").expectedRaw(),
                () -> new TreeCapFloorEngine(null, grid));
        check.assertNoDifference();
    }

    @Test
    public void callableBonds() {
        final Schedule annual = schedule(new Period(1, TimeUnit.Years));
        final CallabilitySchedule calls = new CallabilitySchedule();
        for (final int i : new int[] {2, 3, 4}) {
            calls.add(new Callability(new Callability.Price(101.0, Callability.Price.Type.Clean),
                    Callability.Type.Call, annual.date(i)));
        }
        final CallableBond fixedRate = new CallableFixedRateBond(3, 100.0, annual, new double[] {0.045},
                new Thirty360(Thirty360.Convention.BondBasis), BusinessDayConvention.Following, 100.0, TODAY, calls);
        final CallableBond zeroCoupon = new CallableZeroCouponBond(3, 100.0, CALENDAR,
                annual.dates().get(annual.size() - 1), dc, BusinessDayConvention.Following, 100.0, TODAY, calls);
        callableBond("callable bond/", fixedRate, TreeCallableFixedRateBondEngine::new,
                TreeCallableFixedRateBondEngine::new);
        callableBond("callable zero/", zeroCoupon, TreeCallableZeroCouponBondEngine::new,
                TreeCallableZeroCouponBondEngine::new);
        check.assertNoDifference();
    }

    private interface Engine<T> {
        PricingEngine of(ShortRateModel model, T steps, Handle<YieldTermStructure> termStructure);
    }

    private void callableBond(final String type, final CallableBond bond, final Engine<Integer> withSteps,
            final Engine<TimeGrid> withGrid) {
        final Handle<YieldTermStructure> none = new Handle<>();
        for (final boolean onGrid : new boolean[] {false, true}) {
            final String name = type + (onGrid ? "grid, " : "");
            final HullWhite model = new HullWhite(curve, 0.05, 0.008);
            bond.setPricingEngine(onGrid ? withGrid.of(model, grid, none) : withSteps.of(model, 40, none));
            compare(name + "model", bond::NPV);
            model.setParams(new Array(new double[] {0.02, 0.01}));
            compare(name + "other parameters", bond::NPV);
            compare(name + "settlement value", bond::settlementValue);
            curve.linkTo(flat(0.035));
            compare(name + "other curve", bond::NPV);
            curve.linkTo(flat(0.03));
            compare(name + "first curve again", bond::NPV);
            compare(name + "clean price with a spread",
                    () -> bond.cleanPriceOAS(0.01, curve, dc, Compounding.Compounded, Frequency.Annual));
            bond.recalculate();
            compare(name + "after the spread", bond::NPV);
            model.setParams(new Array(new double[] {0.05, 0.008}));
            compare(name + "first parameters again", bond::NPV);
        }
        bond.setPricingEngine(withSteps.of(cir, 40, curve));
        compare(type + "cir", bond::NPV);
        bond.setPricingEngine(withGrid.of(cir, grid, curve));
        compare(type + "grid, cir", bond::NPV);
        bond.setPricingEngine(withSteps.of(cir, 40, none));
        compare(type + "cir without a curve", bond::NPV);
        bond.setPricingEngine(withSteps.of(null, 40, none));
        compare(type + "without a model", bond::NPV);
        check.error(type + "no steps", REFERENCE.getCase(type + "no steps").expectedRaw(),
                () -> withSteps.of(cir, 0, none));
        check.error(type + "grid without a model", REFERENCE.getCase(type + "grid without a model").expectedRaw(),
                () -> withGrid.of(null, grid, none));
    }
}
