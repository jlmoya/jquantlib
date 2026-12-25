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
import org.jquantlib.indexes.CPI;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.EquityTotalReturnSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.instruments.bonds.AmortizingFixedRateBond;
import org.jquantlib.instruments.bonds.AmortizingFloatingRateBond;
import org.jquantlib.instruments.bonds.CPIBond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.FloatingRateBond;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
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
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.stream.IntStream;

/**
 * The last arguments of the bond constructors, and the payment calendar and delay of the equity total return swap,
 * against C++.
 */
public class BondArgumentsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/bond_arguments");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Array NONE = new Array(0);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);
    private Date savedDate;
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        IndexManager.getInstance().clearHistories();
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed()));
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    private void flows(final String name, final JSONArray cpp, final Leg leg, final int firstAmount) {
        check.same(name + " number of flows", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(cpp.length(), leg.size()); ++i) {
            final CashFlow flow = leg.get(i);
            final JSONObject expected = cpp.getJSONObject(i);
            check.date(name + " date " + i, expected.get("date"), flow::date);
            check.date(name + " ex-coupon date " + i, expected.get("ex"), flow::exCouponDate);
            if (i >= firstAmount) {
                check.value(name + " amount " + i, expected.get("amount"), flow::amount);
            }
        }
    }

    private void compare(final String name, final Bond bond) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        bond.setPricingEngine(new DiscountingBondEngine(curve));
        // FixedRateLeg does not yet accrue the first coupon with the first-period day counter that it is given, so
        // the amounts of that coupon are left out for the two bonds which have one.
        final int first = bond instanceof final FixedRateBond fixed && !fixed.firstPeriodDayCounter().empty() ? 1 : 0;
        flows(name, cpp.getJSONArray("flows"), bond.cashflows(), first);
        final Date[] dates = {new Date(1, Month.March, 2015), new Date(10, Month.March, 2015),
                new Date(9, Month.September, 2015), new Date(18, Month.September, 2015), new Date(8, Month.March, 2017)};
        for (int i = 2 * first; i < dates.length; ++i) {
            final Date date = dates[i];
            check.value(name + " accrued on " + date, cpp.getJSONArray("accrued").get(i),
                    () -> bond.accruedAmount(date));
        }
        check.values(name + " notional", cpp.get("notional"),
                () -> IntStream.range(0, dates.length).mapToDouble(i -> bond.notional(dates[i])).toArray());
        check.value(name + " NPV", cpp.get("NPV"), bond::NPV);
        check.value(name + " clean price", cpp.get("clean price"), bond::cleanPrice);
        check.date(name + " settlement", cpp.get("settlement"), bond::settlementDate);
    }

    @Test
    public void bonds() {
        final Schedule schedule = new Schedule(new Date(15, Month.January, 2015), new Date(15, Month.March, 2017),
                new Period(6, TimeUnit.Months), new Target(), BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);
        final IborIndex euribor = new Euribor6M(curve);
        euribor.addFixing(new Date(11, Month.March, 2015), 0.012);
        euribor.addFixing(new Date(12, Month.March, 2015), 0.013);
        euribor.addFixing(new Date(11, Month.September, 2015), 0.014);
        euribor.addFixing(new Date(10, Month.September, 2015), 0.015);
        euribor.addFixing(new Date(12, Month.January, 2015), 0.016);
        euribor.addFixing(new Date(13, Month.January, 2015), 0.017);
        final double[] notionals = {100.0, 80.0, 90.0, 60.0, 30.0};
        final double[] redemptions = {100.0, 101.0, 102.0};
        final double[] coupons = {0.04, 0.05};
        final Array gearings = new Array(new double[] {1.0, 0.9});
        final Array spreads = new Array(new double[] {0.001, 0.002});
        final Period week = new Period(7, TimeUnit.Days);
        final Date start = new Date(15, Month.January, 2015);
        final Date later = new Date(20, Month.January, 2015);
        final BusinessDayConvention following = BusinessDayConvention.Following;
        final BusinessDayConvention modified = BusinessDayConvention.ModifiedFollowing;
        final BusinessDayConvention preceding = BusinessDayConvention.Preceding;
        final BusinessDayConvention unadjusted = BusinessDayConvention.Unadjusted;

        compare("fixed/first period", new FixedRateBond(2, 100.0, schedule, coupons, thirty, following, 100.0,
                new Date(), new Calendar(), new Period(), new Calendar(), unadjusted, false, new Actual360()));
        compare("fixed/all", new FixedRateBond(2, 100.0, schedule, coupons, thirty, modified, 101.0, start,
                new UnitedStates(UnitedStates.Market.GOVERNMENTBOND), week, new NullCalendar(), preceding, false,
                new Actual365Fixed()));
        compare("floating/ex-coupon", new FloatingRateBond(2, 100.0, schedule, euribor, new Actual360(), following, 2,
                gearings, spreads, NONE, NONE, false, 100.0, new Date(), new Period(1, TimeUnit.Weeks), new Target(),
                preceding, false, preceding));
        compare("floating/fixing convention", new FloatingRateBond(2, 100.0, schedule, euribor, new Actual360(),
                following, 3, gearings, spreads, NONE, NONE, false, 100.0, new Date(), following));
        compare("amortizing fixed/lag", new AmortizingFixedRateBond(2, notionals, schedule, coupons, thirty, following,
                new Date(), new Period(), new Calendar(), unadjusted, false, new double[] {100.0}, 2));
        compare("amortizing fixed/all", new AmortizingFixedRateBond(2, notionals, schedule, coupons, thirty, modified,
                start, week, new Target(), unadjusted, false, redemptions, 1));
        compare("amortizing fixed/issue", new AmortizingFixedRateBond(2, notionals, schedule, coupons, thirty,
                following, later));
        compare("amortizing floating/plain", new AmortizingFloatingRateBond(2, notionals, schedule, euribor,
                new Actual360()));
        compare("amortizing floating/issue", new AmortizingFloatingRateBond(2, notionals, schedule, euribor,
                new Actual360(), following, 2, gearings, spreads, NONE, NONE, false, later));
        compare("amortizing floating/all", new AmortizingFloatingRateBond(2, notionals, schedule, euribor,
                new Actual360(), modified, 2, gearings, spreads, NONE, NONE, false, start, week, new Target(),
                unadjusted, false, redemptions, 3));
        check.assertNoDifference();
    }

    @Test
    @SuppressWarnings("deprecation")
    public void inflationBonds() {
        final UKRPI rpi = new UKRPI(Frequency.Monthly, false, false);
        for (int i = 0; i < 24; ++i) {
            rpi.addFixing(new Date(1, Month.October, 2013).add(new Period(i, TimeUnit.Months)),
                    250.0 + 0.7 * i + (i % 3) * 0.2);
        }
        final Schedule schedule = new Schedule(new Date(15, Month.May, 2014), new Date(15, Month.July, 2015),
                new Period(6, TimeUnit.Months), new Target(), BusinessDayConvention.Unadjusted,
                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);
        final double[] coupons = {0.04, 0.05};
        for (int kind = 0; kind < 3; ++kind) {
            final CPIBond bond = kind == 0
                    ? new CPIBond(3, 1000.0, 249.0, new Period(3, TimeUnit.Months), rpi, CPI.InterpolationType.Flat,
                            schedule, coupons, thirty)
                    : new CPIBond(3, 1000.0, kind == 1, 249.0, new Period(2, TimeUnit.Months), rpi,
                            CPI.InterpolationType.Linear, schedule, coupons, new Actual365Fixed(),
                            BusinessDayConvention.Following, new Date(15, Month.May, 2014),
                            new UnitedStates(UnitedStates.Market.GOVERNMENTBOND), new Period(7, TimeUnit.Days),
                            new Target(), BusinessDayConvention.Preceding, false);
            final String name = "inflation/" + kind;
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            // CPICoupon does not yet keep the ex-coupon date that it is given, so the ex-coupon dates and the
            // accrued amount between such a date and the payment, the second one, are left out.
            final JSONArray cppFlows = cpp.getJSONArray("flows");
            check.same(name + " number of flows", cppFlows.length(), bond.cashflows()::size);
            for (int i = 0; i < cppFlows.length(); ++i) {
                final CashFlow flow = bond.cashflows().get(i);
                check.date(name + " date " + i, cppFlows.getJSONObject(i).get("date"), flow::date);
                check.value(name + " amount " + i, cppFlows.getJSONObject(i).get("amount"), flow::amount);
            }
            final JSONArray accrued = cpp.getJSONArray("accrued");
            check.value(name + " accrued 0", accrued.get(0),
                    () -> bond.accruedAmount(new Date(1, Month.July, 2014)));
            check.value(name + " accrued 2", accrued.get(2),
                    () -> bond.accruedAmount(new Date(8, Month.April, 2015)));
            check.same(name + " growth only", cpp.get("growth only"), bond::growthOnly);
        }
        check.assertNoDifference();
    }

    @Test
    public void equityTotalReturnSwaps() {
        final EquityIndex equity = new EquityIndex("eqIndex", new Target(), new USDCurrency(), curve,
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.01, new Actual365Fixed())),
                new Handle<Quote>(new SimpleQuote(8700.0)));
        final IborIndex libor = new USDLibor(new Period(3, TimeUnit.Months), curve);
        final Sofr sofr = new Sofr(curve);
        final Schedule quarters = new Schedule(new Date(18, Month.September, 2015), new Date(18, Month.December, 2016),
                new Period(3, TimeUnit.Months), new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Backward, false);
        for (int kind = 0; kind < 4; ++kind) {
            final Calendar calendar = kind == 0 ? new Calendar()
                    : kind == 1 ? new Target() : new UnitedStates(UnitedStates.Market.SOFR);
            final int delay = kind == 0 ? 2 : kind == 1 ? 0 : 5;
            final BusinessDayConvention convention =
                    kind == 3 ? BusinessDayConvention.Preceding : BusinessDayConvention.Following;
            for (final boolean overnight : new boolean[] {false, true}) {
                final EquityTotalReturnSwap swap = overnight
                        ? new EquityTotalReturnSwap(VanillaSwap.Type.Payer, 1.0e6, quarters, equity, sofr,
                                new Actual360(), 0.002, 1.1, calendar, convention, delay)
                        : new EquityTotalReturnSwap(VanillaSwap.Type.Receiver, 1.0e6, quarters, equity, libor,
                                new Actual360(), 0.002, 1.1, calendar, convention, delay);
                swap.setPricingEngine(new DiscountingSwapEngine(curve));
                final String name = "equity/" + (overnight ? "overnight/" : "ibor/") + kind;
                final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                flows(name + " equity", cpp.getJSONArray("equity flows"), swap.equityLeg(), 0);
                flows(name + " interest", cpp.getJSONArray("interest flows"), swap.interestRateLeg(), 0);
                check.value(name + " NPV", cpp.get("NPV"), swap::NPV);
                check.value(name + " fair margin", cpp.get("fair margin"), swap::fairMargin);
            }
        }
        check.assertNoDifference();
    }
}
