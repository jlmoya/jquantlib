/*
 Copyright (C) 2026 Jose Moya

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
*/

package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyBasisSwap;
import org.jquantlib.instruments.ConstNotionalCrossCurrencyFixedVsFloatingSwap;
import org.jquantlib.instruments.ConstNotionalCrossCurrencySwap;
import org.jquantlib.instruments.CrossCurrencySwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingConstNotionalCrossCurrencySwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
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
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Indexed coupons, the payment lag on the notional exchanges and the indexes of stubs of the constant-notional
 * cross-currency swaps against C++. Reference:
 * {@code migration-harness/cpp/probes/instruments/const_notional_cross_currency_options_probe.cpp}.
 */
public class ConstNotionalCrossCurrencyOptionsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("instruments/const_notional_cross_currency_options");
    private static final Date TODAY = new Date(28, Month.January, 2026);
    private static final Calendar AMERICAN = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final Handle<YieldTermStructure> eur = curve(0.010, 0.025, 0.040);
    private final Handle<YieldTermStructure> usd = curve(0.030, 0.035, 0.045);
    private final PricingEngine engine = new DiscountingConstNotionalCrossCurrencySwapEngine(new USDCurrency(), usd,
            new EURCurrency(), eur, new Handle<Quote>(new SimpleQuote(1.17)));

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static Handle<YieldTermStructure> curve(final double... rates) {
        final Date[] dates =
                {TODAY, TODAY.add(new Period(3, TimeUnit.Years)), TODAY.add(new Period(40, TimeUnit.Years))};
        return new Handle<YieldTermStructure>(
                new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, new Actual365Fixed()));
    }

    /** The first period has two months. */
    private static Schedule schedule(final Calendar calendar) {
        return new Schedule(new Date(30, Month.January, 2026), new Date(29, Month.September, 2027),
                new Period(3, TimeUnit.Months), calendar, BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.Following, DateGeneration.Rule.Backward, false);
    }

    private IborIndex index(final int months, final boolean american) {
        final Period tenor = new Period(months, TimeUnit.Months);
        return american ? new USDLibor(tenor, usd) : new Euribor(tenor, eur);
    }

    private StubIndexSelection selection(final String kind, final boolean american) {
        final List<IborIndex> indexes = List.of(index(1, american), index(3, american));
        return switch (kind) {
            case "none" -> new StubIndexSelection();
            case "closest" -> new StubIndexSelection(StubIndexSelection.Convention.ClosestIndex, indexes);
            case "interpolated" -> new StubIndexSelection(StubIndexSelection.Convention.Interpolated, indexes);
            default -> throw new IllegalArgumentException(kind);
        };
    }

    private ConstNotionalCrossCurrencyBasisSwap basis(final Boolean indexed, final boolean lagOnExchanges,
            final String payStub, final String recStub) {
        final ConstNotionalCrossCurrencyBasisSwap swap = new ConstNotionalCrossCurrencyBasisSwap(100.0,
                new EURCurrency(), schedule(new Target()), index(3, false), 0.0015, 1.1, 117.0, new USDCurrency(),
                schedule(AMERICAN), index(3, true), 0.0005, 1.0, 2, 3, false, Constants.NULL_NATURAL, false, 0,
                RateAveraging.Type.Compound, false, Constants.NULL_NATURAL, false, 0, RateAveraging.Type.Compound,
                false, indexed, lagOnExchanges, selection(payStub, false), selection(recStub, true));
        swap.setPricingEngine(engine);
        return swap;
    }

    private ConstNotionalCrossCurrencyFixedVsFloatingSwap fixedFloat(final VanillaSwap.Type type,
            final Boolean indexed, final String stub) {
        final ConstNotionalCrossCurrencyFixedVsFloatingSwap swap = new ConstNotionalCrossCurrencyFixedVsFloatingSwap(
                type, 100.0, new EURCurrency(), schedule(new Target()), 0.022, new Actual365Fixed(),
                BusinessDayConvention.ModifiedFollowing, 1, new Target(), 117.0, new USDCurrency(),
                schedule(AMERICAN), index(3, true), 0.0005, BusinessDayConvention.Following, 4, AMERICAN, false, false,
                Constants.NULL_NATURAL, false, 0, RateAveraging.Type.Compound, indexed, selection(stub, true));
        swap.setPricingEngine(engine);
        return swap;
    }

    private static void check(final ReferenceCheck check, final String name, final CrossCurrencySwap swap,
            final JSONObject cpp) {
        check.value(name + ": NPV", cpp.get("npv"), swap::NPV);
        for (int i = 0; i < 2; i++) {
            final int legNo = i;
            final JSONObject leg = cpp.getJSONArray("legs").getJSONObject(i);
            final String what = name + ", leg " + i + ": ";
            final JSONArray flows = leg.getJSONArray("flows");
            check.same(what + "size", flows.length(), () -> swap.leg(legNo).size());
            for (int k = 0; k < Math.min(flows.length(), swap.leg(i).size()); k++) {
                final int flowNo = k;
                check.date(what + "date " + k, flows.getJSONArray(k).get(0), () -> swap.leg(legNo).get(flowNo).date());
                check.value(what + "amount " + k, flows.getJSONArray(k).get(1),
                        () -> swap.leg(legNo).get(flowNo).amount());
            }
            check.value(what + "NPV", leg.get("npv"), () -> swap.legNPV(legNo));
            check.value(what + "BPS", leg.get("bps"), () -> swap.legBPS(legNo));
            check.value(what + "NPV in its currency", leg.get("npv_in_currency"), () -> swap.inCcyLegNPV(legNo));
            check.value(what + "BPS in its currency", leg.get("bps_in_currency"), () -> swap.inCcyLegBPS(legNo));
        }
    }

    private static List<String> cases(final String prefix) {
        return REFERENCE.caseNames().stream().filter(name -> name.startsWith(prefix)).toList();
    }

    private static Boolean indexed(final JSONObject in) {
        return in.isNull("use_indexed_coupons") ? null : (Boolean) in.getBoolean("use_indexed_coupons");
    }

    @Test
    public void basisSwap() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : cases("basis/")) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final ConstNotionalCrossCurrencyBasisSwap swap = basis(indexed(in), in.getBoolean("lag_on_exchanges"),
                    in.getString("pay_stub"), in.getString("rec_stub"));
            check(check, name, swap, cpp);
            check.value(name + ": fair pay spread", cpp.getJSONArray("fair").get(0), swap::fairPaySpread);
            check.value(name + ": fair receive spread", cpp.getJSONArray("fair").get(1), swap::fairRecSpread);
        }
        check.assertNoDifference();
    }

    @Test
    public void fixedVsFloatingSwap() {
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : cases("fixed_float/")) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final ConstNotionalCrossCurrencyFixedVsFloatingSwap swap =
                    fixedFloat(in.getBoolean("payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver, indexed(in),
                            in.getString("stub"));
            check(check, name, swap, cpp);
            check.value(name + ": fair rate", cpp.getJSONArray("fair").get(0), swap::fairRate);
            check.value(name + ": fair spread", cpp.getJSONArray("fair").get(1), swap::fairSpread);
        }
        check.assertNoDifference();
    }

    @Test
    public void indexesOfStubsNeedIndexedCoupons() {
        final Map<String, Runnable> refused = Map.of(
                "error/basis, par coupons on the pay leg", () -> basis(false, false, "closest", "none").NPV(),
                "error/basis, par coupons by default", () -> basis(null, false, "none", "interpolated").NPV(),
                "error/fixed_float, par coupons", () -> fixedFloat(VanillaSwap.Type.Payer, false, "closest").NPV());
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : cases("error/")) {
            check.error(name, REFERENCE.getCase(name).expectedRaw(), refused.get(name));
        }
        check.assertNoDifference();
    }

    @Test
    public void inspectorsOfTheSelections() {
        final ConstNotionalCrossCurrencyBasisSwap basis = basis(true, false, "closest", "none");
        assertEquals(StubIndexSelection.Convention.ClosestIndex, basis.payStubIndexSelection().convention());
        assertEquals(2, basis.payStubIndexSelection().indices().size());
        assertTrue(basis.recStubIndexSelection().empty());
        assertEquals(StubIndexSelection.Convention.Interpolated,
                fixedFloat(VanillaSwap.Type.Payer, true, "interpolated").floatStubIndexSelection().convention());
    }

    /** Each shorter constructor takes the defaults of C++ for the rest. */
    @Test
    public void shorterConstructors() {
        final Schedule european = schedule(new Target());
        final Schedule american = schedule(AMERICAN);
        final RateAveraging.Type compound = RateAveraging.Type.Compound;
        final int none = Constants.NULL_NATURAL;
        final StubIndexSelection closest = selection("closest", false);
        final ConstNotionalCrossCurrencyBasisSwap[] basis = {
            new ConstNotionalCrossCurrencyBasisSwap(100.0, new EURCurrency(), european, index(3, false), 0.0015, 1.1,
                    117.0, new USDCurrency(), american, index(3, true), 0.0005, 1.0, 2, 3, false, none, false, 0,
                    compound, false, none, false, 0, compound, false),
            new ConstNotionalCrossCurrencyBasisSwap(100.0, new EURCurrency(), european, index(3, false), 0.0015, 1.1,
                    117.0, new USDCurrency(), american, index(3, true), 0.0005, 1.0, 2, 3, false, none, false, 0,
                    compound, false, none, false, 0, compound, false, true),
            new ConstNotionalCrossCurrencyBasisSwap(100.0, new EURCurrency(), european, index(3, false), 0.0015, 1.1,
                    117.0, new USDCurrency(), american, index(3, true), 0.0005, 1.0, 2, 3, false, none, false, 0,
                    compound, false, none, false, 0, compound, false, true, true),
            new ConstNotionalCrossCurrencyBasisSwap(100.0, new EURCurrency(), european, index(3, false), 0.0015, 1.1,
                    117.0, new USDCurrency(), american, index(3, true), 0.0005, 1.0, 2, 3, false, none, false, 0,
                    compound, false, none, false, 0, compound, false, true, true, closest)};
        final ConstNotionalCrossCurrencyBasisSwap[] same = {basis(null, false, "none", "none"),
            basis(true, false, "none", "none"), basis(true, true, "none", "none"), basis(true, true, "closest", "none")};
        for (int i = 0; i < basis.length; i++) {
            basis[i].setPricingEngine(engine);
            assertEquals(same[i].NPV(), basis[i].NPV(), 0.0);
        }
        final ConstNotionalCrossCurrencyFixedVsFloatingSwap[] fixedFloat = {
            new ConstNotionalCrossCurrencyFixedVsFloatingSwap(VanillaSwap.Type.Payer, 100.0, new EURCurrency(),
                    european, 0.022, new Actual365Fixed(), BusinessDayConvention.ModifiedFollowing, 1, new Target(),
                    117.0, new USDCurrency(), american, index(3, true), 0.0005, BusinessDayConvention.Following, 4,
                    AMERICAN, false, false, none, false, 0, compound),
            new ConstNotionalCrossCurrencyFixedVsFloatingSwap(VanillaSwap.Type.Payer, 100.0, new EURCurrency(),
                    european, 0.022, new Actual365Fixed(), BusinessDayConvention.ModifiedFollowing, 1, new Target(),
                    117.0, new USDCurrency(), american, index(3, true), 0.0005, BusinessDayConvention.Following, 4,
                    AMERICAN, false, false, none, false, 0, compound, true)};
        final ConstNotionalCrossCurrencyFixedVsFloatingSwap[] sameFixedFloat = {
            fixedFloat(VanillaSwap.Type.Payer, null, "none"), fixedFloat(VanillaSwap.Type.Payer, true, "none")};
        for (int i = 0; i < fixedFloat.length; i++) {
            fixedFloat[i].setPricingEngine(engine);
            assertEquals(sameFixedFloat[i].NPV(), fixedFloat[i].NPV(), 0.0);
        }
    }

    /** {@code CrossCurrencySwap::sortLegByDate} is a stable sort (crosscurrencyswap.cpp:147-150). */
    @Test
    public void cashFlowsOfTheSameDateKeepTheirOrder() {
        final class Sorter extends ConstNotionalCrossCurrencySwap {
            Sorter() {
                super(2);
            }

            static void sort(final Leg leg) {
                sortLegByDate(leg);
            }
        }
        final SimpleCashFlow first = new SimpleCashFlow(1.0, TODAY.add(9));
        final SimpleCashFlow second = new SimpleCashFlow(2.0, TODAY.add(9));
        final SimpleCashFlow third = new SimpleCashFlow(3.0, TODAY.add(4));
        final Leg leg = new Leg();
        leg.addAll(List.of(first, second, third));
        Sorter.sort(leg);
        assertSame(third, leg.get(0));
        assertSame(first, leg.get(1));
        assertSame(second, leg.get(2));
    }
}
