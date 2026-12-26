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

package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RangeAccrualFloatersCoupon;
import org.jquantlib.cashflow.RangeAccrualPricer;
import org.jquantlib.cashflow.RangeAccrualPricerByBgm;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.InterpolatedSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** Port of {@code test-suite/rangeaccrual.cpp}; the prices are compared with those of C++ as well. */
public class RangeAccrualTest {

    private static final double RATE_TOLERANCE = 2.0e-8;
    /**
     * The pricer divides the difference of two option prices at strikes 1e-8 apart by that distance, so that the last
     * digit of one of them moves the coupon by about 1e-13; the largest difference to C++ is 2.6e-12.
     */
    private static final double CALL_SPREAD_TOLERANCE = 5.0e-12;
    private static final double INFINITE_LOWER_STRIKE = 1.0e-9;
    private static final double INFINITE_UPPER_STRIKE = 1.0;
    private static final String[] SMILES = { "flat", "interpolated" };

    private static final class Vars {
        final ReferenceReader reference = ReferenceReader.load("cashflows/rangeaccrual_smiles");
        final Date startDate = new Date(6, Month.March, 2017);
        final Date endDate = new Date(6, Month.September, 2017);
        final Handle<YieldTermStructure> termStructure;
        final IborIndex iborIndex;
        final DayCounter dayCounter;
        final Schedule observationSchedule;
        final SmileSection[] smilesOnExpiry;
        final SmileSection[] smilesOnPayment;

        Vars() {
            final Date today = new Date(6, Month.March, 2007);
            new Settings().setEvaluationDate(today);

            final JSONObject market = reference.getCase("market").inputs();
            final JSONArray serials = market.getJSONArray("dates");
            final Date[] dates = new Date[serials.length()];
            for (int i = 0; i < dates.length; i++) {
                dates[i] = new Date(serials.getLong(i));
            }
            termStructure = new Handle<>(new InterpolatedZeroCurve<>(Linear.class, dates,
                    doubles(market.getJSONArray("zeroRates")), new Actual365Fixed()));
            iborIndex = new Euribor6M(termStructure);
            dayCounter = iborIndex.dayCounter();
            observationSchedule = new Schedule(startDate, endDate, new Period(Frequency.Daily), new Target(),
                    BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                    DateGeneration.Rule.Forward, false);

            final double[] strikes = new double[1000];
            for (int i = 0; i < strikes.length; i++) {
                strikes[i] = 0.003 + i / 1000.0;
            }
            smilesOnExpiry = smiles(startDate, today, strikes, market.getJSONArray("stdDevsOnExpiry"));
            smilesOnPayment = smiles(endDate, today, strikes, market.getJSONArray("stdDevsOnPayment"));
        }

        private SmileSection[] smiles(final Date date, final Date today, final double[] strikes,
                final JSONArray stdDevs) {
            return new SmileSection[] { new FlatSmileSection(date, 0.1, dayCounter, today),
                    new InterpolatedSmileSection(date, strikes, doubles(stdDevs), 0.0, dayCounter, new Linear(), today,
                            VolatilityType.ShiftedLognormal, 0.0, false) };
        }

        private static double[] doubles(final JSONArray values) {
            final double[] result = new double[values.length()];
            for (int i = 0; i < result.length; i++) {
                result[i] = values.getDouble(i);
            }
            return result;
        }

        RangeAccrualPricer pricer(final int smile, final boolean byCallSpread) {
            return new RangeAccrualPricerByBgm(1.0, smilesOnExpiry[smile], smilesOnPayment[smile], true, byCallSpread);
        }

        JSONObject expected(final int smile, final boolean byCallSpread) {
            return (JSONObject) reference.getCase(name(smile, byCallSpread)).expectedRaw();
        }

        static String name(final int smile, final boolean byCallSpread) {
            return SMILES[smile] + (byCallSpread ? ", call spread" : ", digital");
        }

        RangeAccrualFloatersCoupon coupon(final double lower, final double upper, final RangeAccrualPricer pricer) {
            final RangeAccrualFloatersCoupon coupon = new RangeAccrualFloatersCoupon(endDate, 1.0, iborIndex, startDate,
                    endDate, 2, dayCounter, 1.0, 0.0, startDate, endDate, observationSchedule, lower, upper);
            coupon.setPricer(pricer);
            return coupon;
        }
    }

    private static void checkPrices(final ReferenceCheck check, final String name, final JSONArray cpp,
            final double[] prices, final boolean byCallSpread) {
        if (byCallSpread) {
            assertArrayEquals(name, Vars.doubles(cpp), prices, CALL_SPREAD_TOLERANCE);
        } else {
            check.values(name, cpp, () -> prices);
        }
    }

    @Test
    public void testInfiniteRange() {
        final Vars vars = new Vars();
        final ReferenceCheck check = new ReferenceCheck();
        for (int z = 0; z < SMILES.length; z++) {
            for (final boolean byCallSpread : new boolean[] { true, false }) {
                final String name = Vars.name(z, byCallSpread);
                final RangeAccrualFloatersCoupon coupon = vars.coupon(INFINITE_LOWER_STRIKE, INFINITE_UPPER_STRIKE,
                        vars.pricer(z, byCallSpread));
                final double rate = coupon.rate();
                final double indexFixing = vars.iborIndex.fixing(coupon.fixingDate());

                assertEquals(name, indexFixing, rate, RATE_TOLERANCE);
                check.value(name + " rate", vars.expected(z, byCallSpread).get("infiniteRangeRate"), () -> rate);
                check.value(name + " fixing", vars.expected(z, byCallSpread).get("indexFixing"), () -> indexFixing);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void testPriceMonotonicityWithRespectToLowerStrike() {
        final Vars vars = new Vars();
        final ReferenceCheck check = new ReferenceCheck();
        for (int z = 0; z < SMILES.length; z++) {
            for (final boolean byCallSpread : new boolean[] { true, false }) {
                final String name = Vars.name(z, byCallSpread);
                final RangeAccrualPricer pricer = vars.pricer(z, byCallSpread);
                final double[] prices = new double[99];
                double previousPrice = 100.0;
                for (int k = 1; k < 100; k++) {
                    final double lower = 0.005 + k * 0.001;
                    final double price = vars.coupon(lower, INFINITE_UPPER_STRIKE, pricer).price(vars.termStructure);
                    assertTrue(name + ": price at lower strike " + lower + " is " + price + " after " + previousPrice,
                            previousPrice > price);
                    previousPrice = price;
                    prices[k - 1] = price;
                }
                checkPrices(check, name, vars.expected(z, byCallSpread).getJSONArray("lowerStrikePrices"), prices,
                        byCallSpread);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void testPriceMonotonicityWithRespectToUpperStrike() {
        final Vars vars = new Vars();
        final ReferenceCheck check = new ReferenceCheck();
        for (int z = 0; z < SMILES.length; z++) {
            for (final boolean byCallSpread : new boolean[] { true, false }) {
                final String name = Vars.name(z, byCallSpread);
                final RangeAccrualPricer pricer = vars.pricer(z, byCallSpread);
                final double[] prices = new double[94];
                double previousPrice = 0.0;
                for (int k = 1; k < 95; k++) {
                    final double upper = 0.006 + k * 0.001;
                    final double price = vars.coupon(0.004, upper, pricer).price(vars.termStructure);
                    assertTrue(name + ": price at upper strike " + upper + " is " + price + " after " + previousPrice,
                            previousPrice <= price);
                    previousPrice = price;
                    prices[k - 1] = price;
                }
                checkPrices(check, name, vars.expected(z, byCallSpread).getJSONArray("upperStrikePrices"), prices,
                        byCallSpread);
            }
        }
        check.assertNoDifference();
    }
}
