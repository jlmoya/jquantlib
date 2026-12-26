/*
 Copyright (C) 2008 Richard Gomes
 Copyright (C) 2009 John Nichol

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

/*
 Copyright (C) 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2005 StatPro Italia srl
 Copyright (C) 2005 Joseph Wang

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

/**
 *
 * Ported from
 * <ul>
 * <li>test-suite/americanoption.cpp</li>
 * </ul>
 *
 * @author <Richard Gomes>
 *
 */

package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.jquantlib.QL;
import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.BlackIborCouponPricer;
import org.jquantlib.cashflow.FixedRateLeg;
import org.jquantlib.cashflow.IborCouponPricer;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.PricerSetter;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.Business252;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.FloatingRateBond;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.DateGeneration.Rule;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Brazil;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

public class BondTest {
    private class CommonVars {
        // common data
        Calendar calendar;
        Date today;
        double /*Real*/ faceAmount;

        // cleanup
        SavedSettings backup = new SavedSettings();

        // setup
        public CommonVars() {
            calendar = new Target();
            today = calendar.adjust(Date.todaysDate());
            new Settings().setEvaluationDate(today);
            faceAmount = 1000000.0;
        }
    }

    public BondTest() {
		QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
	}


	@Test
	public void testYield() {
		QL.info("Testing consistency of bond price/yield calculation....");

        final Calendar calendar = new org.jquantlib.time.calendars.Target();
        final Date today = calendar.adjust(Date.todaysDate());
        final double faceAmount = 1000000.0;

		final double tolerance = 1.0e-7;
		final int maxEvaluations = 100;

		final int issueMonths[] = { -24, -18, -12, -6, 0, 6, 12, 18, 24 };
		final int lengths[] = { 3, 5, 10, 15, 20 };
		final int settlementDays = 3;
		final double coupons[] = { 0.02, 0.05, 0.08 };
		final Frequency frequencies[] = { Frequency.Semiannual, Frequency.Annual };
		final DayCounter bondDayCount = new Thirty360();
		final BusinessDayConvention accrualConvention = BusinessDayConvention.Unadjusted;
		final BusinessDayConvention paymentConvention = BusinessDayConvention.ModifiedFollowing;
		final double redemption = 100.0;

		final double yields[] = { 0.03, 0.04, 0.05, 0.06, 0.07 };
		final Compounding compounding[] = { Compounding.Compounded, Compounding.Continuous };

		for (int i = 0; i < (issueMonths).length; i++) {
			for (int j = 0; j < (lengths).length; j++) {
				for (int k = 0; k < (coupons).length; k++) {
					for (int l = 0; l < (frequencies).length; l++) {
						for (int n = 0; n < (compounding).length; n++) {
							final Date dated = calendar.advance(today, issueMonths[i], TimeUnit.Months);
							final Date issue = dated;
							final Date maturity = calendar.advance(issue, lengths[j], TimeUnit.Years);

							final Schedule sch = new Schedule(
							        dated,
									maturity,
									new Period(frequencies[l]),
									calendar,
									accrualConvention,
									accrualConvention,
									DateGeneration.Rule.Backward,
									false,
									new Date(),
									new Date());

							final FixedRateBond bond = new FixedRateBond(
							        settlementDays,
							        faceAmount,
							        sch,
									new double[] { coupons[k] }, bondDayCount, paymentConvention, redemption, issue);

							for (int m = 0; m < (yields).length; m++) {
								final double price = bond.cleanPrice(yields[m], bondDayCount, compounding[n], frequencies[l]);
								final double calculated = bond.yield(
								        price,
								        bondDayCount,
								        compounding[n],
								        frequencies[l],
								        new Date(),
								        tolerance,
								        maxEvaluations);

								if (Math.abs(yields[m] - calculated) > tolerance) {
									// the difference might not matter
									final double price2 = bond.cleanPrice(calculated, bondDayCount, compounding[n], frequencies[l]);
									if (Math.abs(price - price2) / price > tolerance) {
			                            fail(
										        "yield recalculation failed:\n" + "    issue:     " + issue + "\n"
												+ "    maturity:  " + maturity + "\n" + "    coupon:    " + coupons[k] + "\n"
												+ "    frequency: " + frequencies[l] + "\n\n" + "    yield:  " + yields[m] + " "
												+ (compounding[n] == Compounding.Continuous ? "compounded" : "continuous") + "\n"
												+ "    price:  " + price + "\n" + "    yield': " + (calculated) + "\n"
												+ "    price': " + price2);
									}
								}
							}
						}
					}
				}
			}
		}
	}

	@Test
	public void testTheoretical() {
		QL.info("Testing theoretical bond price/yield calculation...");

        final Calendar calendar = new org.jquantlib.time.calendars.Target();
        final Date today = calendar.adjust(Date.todaysDate());
        final double faceAmount = 1000000.0;

		final double tolerance = 1.0e-7;
		final int maxEvaluations = 100;

		final int lengths[] = { 3, 5, 10, 15, 20 };
		final int settlementDays = 3;
		final double coupons[] = { 0.02, 0.05, 0.08 };
		final Frequency frequencies[] = { Frequency.Semiannual, Frequency.Annual };
		final DayCounter bondDayCount = new Actual360();
		final BusinessDayConvention accrualConvention = BusinessDayConvention.Unadjusted;
		final BusinessDayConvention paymentConvention = BusinessDayConvention.ModifiedFollowing;
		final double redemption = 100.0;

		final double yields[] = { 0.03, 0.04, 0.05, 0.06, 0.07 };

		for (final int length : lengths) {
			for (final double coupon : coupons) {
				for (final Frequency frequency : frequencies) {

					final Date dated = today;
					final Date issue = dated;
					final Date maturity = calendar.advance(issue, length, TimeUnit.Years);

					final SimpleQuote rate = new SimpleQuote(0.0);
					final Handle<YieldTermStructure> discountCurve = new Handle<YieldTermStructure>(Utilities.flatRate(today, rate, bondDayCount));

					final Schedule sch = new Schedule(
					        dated, maturity,
							new Period(frequency), calendar,
							accrualConvention, accrualConvention,
							Rule.Backward, false);

					final FixedRateBond bond = new FixedRateBond(
					        settlementDays, faceAmount, sch,
							new double[] { coupon },
							bondDayCount, paymentConvention,
							redemption, issue);

					final PricingEngine bondEngine = new DiscountingBondEngine(discountCurve);
					bond.setPricingEngine(bondEngine);

					for (final double yield : yields) {

						rate.setValue(yield);

						final double price = bond.cleanPrice(yield, bondDayCount, Compounding.Continuous, frequency);
						final double calculatedPrice = bond.cleanPrice();

						if (Math.abs(price-calculatedPrice) > tolerance) {
							fail(
									"price calculation failed:"
									+ "\n    issue:     " + issue
									+ "\n    maturity:  " + maturity
									+ "\n    coupon:    " + coupon
									+ "\n    frequency: " + frequency + "\n"
									+ "\n    yield:  " + yield
									+ "\n    expected:    " + price
									+ "\n    calculated': " + calculatedPrice
									+ "\n    error':      " + (price-calculatedPrice));
						}

						final double calculatedYield = bond.yield(
								bondDayCount, Compounding.Continuous, frequency,
								tolerance, maxEvaluations);
						if (Math.abs(yield-calculatedYield) > tolerance) {
                            fail(
									"yield calculation failed:"
									+ "\n    issue:     " + issue
									+ "\n    maturity:  " + maturity
									+ "\n    coupon:    " + coupon
									+ "\n    frequency: " + frequency + "\n"
									+ "\n    yield:  " + yield
									+ "\n    price:    " + price
									+ "\n    yield': " + calculatedYield);
						}
					}
				}
			}
		}
	}

	@Test
	public void testCached() {

		QL.info("Testing bond price/yield calculation against cached values...");

		final Date today = new Date(22, Month.November, 2004);
		new Settings().setEvaluationDate(today);

		final double faceAmount = 1000000.0;
		final int settlementDays = 1;
		final Frequency freq = Frequency.Semiannual;
		final PricingEngine bondEngine = new DiscountingBondEngine(
				new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.03, new Actual360())));

		// The first bond has a short first coupon unless the schedule keeps the end of month.
		final Schedule sch1 = new Schedule(new Date(31, Month.October, 2004), new Date(31, Month.October, 2006),
				new Period(freq), new NullCalendar(), BusinessDayConvention.Unadjusted,
				BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, true);
		final Schedule sch2 = new Schedule(new Date(15, Month.November, 2004), new Date(15, Month.November, 2009),
				new Period(freq), new NullCalendar(), BusinessDayConvention.Unadjusted,
				BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);
		final Schedule sch3 = new Schedule(new Date(30, Month.November, 2004), new Date(30, Month.November, 2006),
				new Period(freq), new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
				BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward,
				false);
		final Schedule[] schedules = { sch1, sch2, sch3 };
		final double[] coupons = { 0.025, 0.035, 0.02875 };
		final Date[] issueDates = { new Date(1, Month.November, 2004), new Date(15, Month.November, 2004),
				new Date(30, Month.November, 2004) };

		// market values from the evaluation date
		final double[] marketPrice = { 99.203125, 99.6875 };
		final double[] marketYield = { 0.02925, 0.03569, 0.02997 };

		// price from the yield, price from the curve, three yields
		final double[][] cached = { { 99.204505, 98.943393, 0.029257, 0.029045, 0.030423 },
				{ 99.687192, 101.986794, 0.035689, 0.035375, 0.030432 }, { 99.764759 } };

		for (int i = 0; i < schedules.length; i++) {
			for (final DayCounter dc : new DayCounter[] {
					new ActualActual(ActualActual.Convention.ISMA, schedules[i]),
					new ActualActual(ActualActual.Convention.ISMA) }) {
				final FixedRateBond bond = new FixedRateBond(settlementDays, faceAmount, schedules[i],
						new double[] { coupons[i] }, dc, BusinessDayConvention.ModifiedFollowing, 100.0,
						issueDates[i]);
				bond.setPricingEngine(bondEngine);
				final String name = "bond " + (i + 1) + ", " + dc.name();
				checkCached(name + ": price from yield", cached[i][0],
						bond.cleanPrice(marketYield[i], dc, Compounding.Compounded, freq));
				if (i == 2) {
					// the same with an explicit settlement date, since the issue date is the earliest possible one
					checkCached(name + ": price on the issue date", cached[i][0],
							bond.cleanPrice(marketYield[i], dc, Compounding.Compounded, freq, issueDates[i]));
					continue;
				}
				checkCached(name + ": price", cached[i][1], bond.cleanPrice());
				checkCached(name + ": compounded yield", cached[i][2],
						bond.yield(marketPrice[i], dc, Compounding.Compounded, freq));
				checkCached(name + ": continuous yield", cached[i][3],
						bond.yield(marketPrice[i], dc, Compounding.Continuous, freq));
				checkCached(name + ": continuous yield at the curve price", cached[i][4],
						bond.yield(bond.cleanPrice(), dc, Compounding.Continuous, freq, bond.settlementDate()));
			}
		}
	}

	private static void checkCached(final String name, final double expected, final double calculated) {
		// the cached values have six decimals
		assertEquals("failed to reproduce cached " + name, expected, calculated, 1.0e-6);
	}

	@Test
	public void testCachedZero() {

	    QL.info("Testing zero-coupon bond prices against cached values...");

        final Date today = new Date(22, Month.November, 2004);
	    final Settings settings = new Settings();
	    settings.setEvaluationDate(today);

        final double faceAmount = 1000000.0;

	    final int settlementDays = 1;

		final Handle<YieldTermStructure> discountCurve = new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.03, new Actual360()));

	    final double tolerance = 1.0e-6;

	    // plain

	    final ZeroCouponBond bond1 = new ZeroCouponBond(settlementDays,
	                         new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	                         faceAmount,
	                         new Date(30,Month.November,2008),
	                         BusinessDayConvention.ModifiedFollowing,
	                         100.0, new Date(30,Month.November,2004));

		final PricingEngine bondEngine = new DiscountingBondEngine(discountCurve);
	    bond1.setPricingEngine(bondEngine);

	    final double cachedPrice1 = 88.551726;

	    double price = bond1.cleanPrice();
	    if (Math.abs(price-cachedPrice1) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice1 + "\n"
	                   + "    error:      " + (price-cachedPrice1));
	    }

	    final ZeroCouponBond bond2 = new ZeroCouponBond(settlementDays,
	                         new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	                         faceAmount,
	                         new Date(30,Month.November,2007),
	                         BusinessDayConvention.ModifiedFollowing,
	                         100.0, new Date(30,Month.November,2004));

	    bond2.setPricingEngine(bondEngine);

	    final double cachedPrice2 = 91.278949;

	    price = bond2.cleanPrice();
	    if (Math.abs(price-cachedPrice2) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice2 + "\n"
	                   + "    error:      " + (price-cachedPrice2));
	    }

	    final ZeroCouponBond bond3 = new ZeroCouponBond(settlementDays,
	                         new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	                         faceAmount,
	                         new Date(30,Month.November,2006),
	                         BusinessDayConvention.ModifiedFollowing,
	                         100.0, new Date(30,Month.November,2004));

	    bond3.setPricingEngine(bondEngine);

	    final double cachedPrice3 = 94.098006;

	    price = bond3.cleanPrice();
	    if (Math.abs(price-cachedPrice3) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice3 + "\n"
	                   + "    error:      " + (price-cachedPrice3));
	    }
	}

	@Test
	public void testCachedFixed() {

	    QL.info("Testing fixed-coupon bond prices against cached values...");

        final Date today = new Date(22, Month.November, 2004);
	    final Settings settings = new Settings();
        settings.setEvaluationDate(today);

        final double faceAmount = 1000000.0;

	    final int settlementDays = 1;

		final Handle<YieldTermStructure> discountCurve = new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.03, new Actual360()));

	    final double tolerance = 1.0e-6;

	    // plain

	    final Schedule sch = new Schedule(new Date(30,Month.November,2004),
	                 new Date(30,Month.November,2008), new Period(Frequency.Semiannual),
	                 new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	                 BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted, DateGeneration.Rule.Backward, false);

	    final FixedRateBond bond1 = new FixedRateBond(settlementDays, faceAmount, sch,
	                        new double [] { 0.02875 },
	                        new ActualActual(ActualActual.Convention.ISMA),
	                        BusinessDayConvention.ModifiedFollowing,
	                        100.0, new Date(30,Month.November,2004));

	    final PricingEngine bondEngine = new DiscountingBondEngine(discountCurve);
	    bond1.setPricingEngine(bondEngine);

	    final double cachedPrice1 = 99.298100;

	    double price = bond1.cleanPrice();
	    if (Math.abs(price-cachedPrice1) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice1 + "\n"
	                   + "    error:      " + (price-cachedPrice1));
	    }

	    // varying coupons

	    final double [] couponRates = new double[] { 0.02875, 0.03, 0.03125, 0.0325 };

	    final FixedRateBond bond2 = new FixedRateBond(settlementDays, faceAmount, sch,
	                          couponRates,
	                          new ActualActual(ActualActual.Convention.ISMA),
	                          BusinessDayConvention.ModifiedFollowing,
	                          100.0, new Date(30,Month.November,2004));

	    bond2.setPricingEngine(bondEngine);

	    final double cachedPrice2 = 100.334149;

	    price = bond2.cleanPrice();
	    if (Math.abs(price-cachedPrice2) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice2 + "\n"
	                   + "    error:      " + (price-cachedPrice2));
	    }

	    // stub date

	    final Schedule sch3 = new Schedule(new Date(30,Month.November,2004),
	                  new Date(30,Month.March,2009), new Period(Frequency.Semiannual),
	                  new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	                  BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted,
	                  DateGeneration.Rule.Backward, false,
	                  new Date(), new Date(30,Month.November,2008));

	    final FixedRateBond bond3 = new FixedRateBond(settlementDays, faceAmount, sch3,
	                          couponRates, new ActualActual(ActualActual.Convention.ISMA),
	                          BusinessDayConvention.ModifiedFollowing,
	                          100.0, new Date(30,Month.November,2004));

	    bond3.setPricingEngine(bondEngine);

	    final double cachedPrice3 = 100.382794;

	    price = bond3.cleanPrice();
	    if (Math.abs(price-cachedPrice3) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice3 + "\n"
	                   + "    error:      " + (price-cachedPrice3));
	    }
	}


	@Test
	public void testCachedFloating() {

	    QL.info("Testing floating-rate bond prices against cached values...");

	    final CommonVars vars = new CommonVars();

	    final Date today = new Date(22,Month.November,2004);
	    final Settings settings = new Settings();
	    settings.setEvaluationDate(today);

	    final int settlementDays = 1;

		final Handle<YieldTermStructure> riskFreeRate = new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.025, new Actual360()));
		final Handle<YieldTermStructure> discountCurve = new Handle<YieldTermStructure>(Utilities.flatRate(today, 0.03, new Actual360()));

		final IborIndex index = new USDLibor(new Period(6,TimeUnit.Months), riskFreeRate);
	    final int fixingDays = 1;

	    final double tolerance = 1.0e-6;

	    final IborCouponPricer pricer = new BlackIborCouponPricer(new Handle<OptionletVolatilityStructure>());

	    // plain

	    final Schedule sch = new Schedule(new Date(30,Month.November,2004),
	    							new Date(30,Month.November,2008),
	    							new Period(Frequency.Semiannual),
	    							new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	    							BusinessDayConvention.ModifiedFollowing, 
	    							BusinessDayConvention.ModifiedFollowing,
	    							DateGeneration.Rule.Backward, false);

	    final FloatingRateBond bond1 = new FloatingRateBond(settlementDays, vars.faceAmount, sch,
	                           index, new ActualActual(ActualActual.Convention.ISMA),
	                           BusinessDayConvention.ModifiedFollowing, fixingDays,
	                           new Array(0), new Array(0),
	                           new Array(0), new Array(0),
	                           false,
	                           100.0, new Date(30,Month.November,2004));

	    final PricingEngine bondEngine = new DiscountingBondEngine(riskFreeRate);
	    bond1.setPricingEngine(bondEngine);

	    PricerSetter.setCouponPricer(bond1.cashflows(),pricer);

	    final boolean indexedCoupon = new Settings().isUseIndexedCoupon();
	    
	    final double cachedPrice1 = indexedCoupon ? 99.874645 : 99.874646;

	    double price = bond1.cleanPrice();
	    if (Math.abs(price-cachedPrice1) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice1 + "\n"
	                   + "    error:      " + (price-cachedPrice1));
	    }

	    // different risk-free and discount curve

	    final FloatingRateBond bond2 = new FloatingRateBond(settlementDays, vars.faceAmount, sch,
	                           index, new ActualActual(ActualActual.Convention.ISMA),
	                           BusinessDayConvention.ModifiedFollowing, fixingDays,
	                           new Array(0), new Array(0),
	                           new Array(0), new Array(0),
	                           false,
	                           100.0, new Date(30,Month.November,2004));

	    final PricingEngine bondEngine2 = new DiscountingBondEngine(discountCurve);
	    bond2.setPricingEngine(bondEngine2);

	    PricerSetter.setCouponPricer(bond2.cashflows(),pricer);

        final double cachedPrice2 = indexedCoupon ? 97.955904 : 97.955904; // yes, they are the same, according to QuantLib/C++

	    price = bond2.cleanPrice();
	    if (Math.abs(price-cachedPrice2) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice2 + "\n"
	                   + "    error:      " + (price-cachedPrice2));
	    }

	    // varying spread
	    final double [] spreads = new double[] { 0.001, 0.0012, 0.0014, 0.0016 };

	    final FloatingRateBond bond3 = new FloatingRateBond(settlementDays, vars.faceAmount, sch,
	                           index, new ActualActual(ActualActual.Convention.ISMA),
	                           BusinessDayConvention.ModifiedFollowing, fixingDays,
	                           new Array(0), new Array(spreads),
	                           new Array(0), new Array(0),
	                           false,
	                           100.0, new Date(30,Month.November,2004));

	    bond3.setPricingEngine(bondEngine2);

	    PricerSetter.setCouponPricer(bond3.cashflows(),pricer);

        final double cachedPrice3 = indexedCoupon ? 98.495458 : 98.495459;
        
	    price = bond3.cleanPrice();
	    if (Math.abs(price-cachedPrice3) > tolerance) {
	        fail("failed to reproduce cached price:\n"
	                   + "    calculated: " + price + "\n"
	                   + "    expected:   " + cachedPrice3 + "\n"
	                   + "    error:      " + (price-cachedPrice3));
	    }

	    final Schedule sch2 = new Schedule(new Date(26, Month.November, 2003), new Date(26, Month.November, 2007),
	                           new Period(Frequency.Semiannual),
	                           new UnitedStates(UnitedStates.Market.GOVERNMENTBOND),
	                           BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
	                           DateGeneration.Rule.Backward, false);
	    final FloatingRateBond bond4 = new FloatingRateBond(settlementDays, vars.faceAmount, sch2,
	                           index, new ActualActual(ActualActual.Convention.ISMA),
	                           BusinessDayConvention.ModifiedFollowing, fixingDays,
	                           new Array(0), new Array(spreads),
	                           new Array(0), new Array(0),
	                           false,
	                           100.0, new Date(29, Month.October, 2004),
	                           new Period(6, TimeUnit.Days));

	    index.addFixing(new Date(25, Month.May, 2004), 0.0402);
	    bond4.setPricingEngine(bondEngine2);

	    PricerSetter.setCouponPricer(bond4.cashflows(), pricer);

	    final double cachedPrice4 = indexedCoupon ? 98.892346 : 98.892055;
	    assertEquals("cached price 4", cachedPrice4, bond4.cleanPrice(), tolerance);
	}

	@Test
	public void testBrazilianCached() {

	    QL.info("Testing Brazilian public bond prices against cached values...");

        final Calendar calendar = new Target();
        // final Date today = calendar.adjust(Date.todaysDate());
	    final Date today = calendar.adjust(new Date(6,Month.June,2007));
	    final Settings settings = new Settings();
	    settings.setEvaluationDate(today);

        //final double faceAmount = 1000000.0;
        final double faceAmount = 1000.0;
        final int settlementDays = 1;

	    // NTN-F maturity dates
	    final Date [] maturityDates = new Date[6];
	    maturityDates[0] = new Date(1,Month.January,2008);
	    maturityDates[1] = new Date(1,Month.January,2010);
	    maturityDates[2] = new Date(1,Month.July,2010);
	    maturityDates[3] = new Date(1,Month.January,2012);
	    maturityDates[4] = new Date(1,Month.January,2014);
	    maturityDates[5] = new Date(1,Month.January,2017);

	    // NTN-F yields
	    final double [] yields = new double[6];
	    yields[0] = 0.114614;
	    yields[1] = 0.105726;
	    yields[2] = 0.105328;
	    yields[3] = 0.104283;
	    yields[4] = 0.103218;
	    yields[5] = 0.102948;

	    // NTN-F prices
	    final double [] prices = new double[6];
	    prices[0] = 1034.63031372;
	    prices[1] = 1030.09919487;
	    prices[2] = 1029.98307160;
	    prices[3] = 1028.13585068;
	    prices[4] = 1028.33383817;
	    prices[5] = 1026.19716497;


	    // The tolerance is high because Andima truncate yields
	    final double tolerance = 1.0e-4;

	    final InterestRate [] couponRates = new InterestRate[1];
	    couponRates[0] = new InterestRate(0.1,new Thirty360(),Compounding.Compounded,Frequency.Annual);

	    for (int bondIndex = 0; bondIndex < maturityDates.length; bondIndex++) {

	        // plain
	        final InterestRate yield = new InterestRate(yields[bondIndex],
	                           new Business252(new Brazil()),
	                           Compounding.Compounded, Frequency.Annual);

	        final Schedule schedule = new Schedule(new Date(1,Month.January,2007),
	                          maturityDates[bondIndex], new Period(Frequency.Semiannual),
	                          new Brazil(Brazil.Market.SETTLEMENT),
	                          BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted,
	                          DateGeneration.Rule.Backward, false);

	        // fixed coupons
	        final Leg cashflows =
	            new FixedRateLeg(schedule, new Actual360())
	            .withNotionals(faceAmount)
	            .withCouponRates(couponRates)
	            .withPaymentAdjustment(BusinessDayConvention.ModifiedFollowing).Leg();
	        // redemption
	        cashflows.add(new SimpleCashFlow(faceAmount, cashflows.last().date()));

	        final Bond bond = new Bond(settlementDays, new Brazil(Brazil.Market.SETTLEMENT),
	                  faceAmount, cashflows.last().date(),
	                  new Date(1,Month.January,2007), cashflows);

	        final double cachedPrice = prices[bondIndex];

	        final double price = faceAmount*bond.dirtyPrice(yield.rate(),
	                                                     yield.dayCounter(),
	                                                     yield.compounding(),
	                                                     yield.frequency(),
	                                                     today)/100;
	        if (Math.abs(price-cachedPrice) > tolerance) {
	            fail("failed to reproduce cached price:\n"
	                        + "    calculated: " + price + "\n"
	                        + "    expected:   " + cachedPrice + "\n"
	                        + "    error:      " + (price-cachedPrice)  + "\n"
	                        );
	        }
	    }
	}

}
