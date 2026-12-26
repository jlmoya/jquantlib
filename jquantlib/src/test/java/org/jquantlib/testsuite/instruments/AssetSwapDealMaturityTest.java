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
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.instruments.AssetSwap;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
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
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Asset swaps that end before the bond, against C++. */
public class AssetSwapDealMaturityTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/asset_swap_deal_maturity");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Schedule yearly(final Date start, final BusinessDayConvention convention) {
        return new Schedule(start, new Date(10, Month.March, 2020), new Period(1, TimeUnit.Years), new Target(),
                convention, convention, DateGeneration.Rule.Backward, false);
    }

    @Test
    public void dealsShorterThanTheBond() {
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed()));
        final Date issue = new Date(10, Month.March, 2014);
        final FixedRateBond bond = new FixedRateBond(2, 100.0, yearly(issue, BusinessDayConvention.Unadjusted),
                new double[] {0.045}, new Thirty360(Thirty360.Convention.BondBasis), BusinessDayConvention.Following,
                100.0, issue);
        bond.setPricingEngine(new DiscountingBondEngine(curve));
        final PricingEngine engine = new DiscountingSwapEngine(curve, null, bond.settlementDate(), TODAY.clone());
        final IborIndex euribor = new Euribor6M(curve);
        final IborIndex eonia = new Eonia(curve);
        final Schedule overnightSchedule =
                yearly(new Date(18, Month.September, 2015), BusinessDayConvention.Following);
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject inputs = REFERENCE.getCase(name).inputs();
            final int k = Integer.parseInt(name.substring(name.length() - 1));
            final boolean overnight = inputs.getBoolean("overnight");
            final long serial = inputs.getLong("maturity");
            final java.util.function.Supplier<AssetSwap> deal = () -> {
                final AssetSwap swap = new AssetSwap(k != 1, bond, 103.0, overnight ? eonia : euribor, 0.001,
                        overnight ? overnightSchedule : null, new Actual365Fixed(), inputs.getBoolean("par"),
                        k == 3 ? 0.8 : 1.0, inputs.getBoolean("repayment") ? 97.5 : Constants.NULL_REAL,
                        serial == 0 ? new Date() : new Date(serial));
                swap.setPricingEngine(engine);
                return swap;
            };
            if (REFERENCE.getCase(name).expectedRaw() instanceof final String message) {
                check.error(name, message, deal::get);
                continue;
            }
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            final AssetSwap swap = deal.get();
            check.dates(name + " bond dates", cpp.get("bond dates"),
                    () -> swap.bondLeg().stream().map(CashFlow::date).toList());
            check.values(name + " bond amounts", cpp.get("bond amounts"), () -> amounts(swap.bondLeg()));
            check.dates(name + " floating dates", cpp.get("floating dates"),
                    () -> swap.floatingLeg().stream().map(CashFlow::date).toList());
            check.values(name + " floating amounts", cpp.get("floating amounts"), () -> amounts(swap.floatingLeg()));
            check.value(name + " NPV", cpp.get("NPV"), swap::NPV);
            check.value(name + " fair spread", cpp.get("fair spread"), swap::fairSpread);
            check.value(name + " fair clean price", cpp.get("fair clean price"), swap::fairCleanPrice);
            check.value(name + " fair repayment", cpp.get("fair repayment"), swap::fairNonParRepayment);
        }
        check.assertNoDifference();
    }

    private static double[] amounts(final Leg leg) {
        return leg.stream().mapToDouble(CashFlow::amount).toArray();
    }
}
