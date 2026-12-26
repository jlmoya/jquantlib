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

package org.jquantlib.testsuite.model.shortrate.onefactormodels.gaussian1d;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The rate that a {@link Gaussian1dModel} gives to an overnight coupon, for every way to observe the fixings.
 * Reference: {@code migration-harness/cpp/probes/models/shortrate/gaussian1d_compounded_rate_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class Gaussian1dCompoundedRateTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("models/shortrate/gaussian1d_compounded_rate");

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final int OWN = Constants.NULL_NATURAL;
    private static final RateAveraging.Type COMPOUND = RateAveraging.Type.Compound;

    /** What is said about the fixings of the coupon. */
    private record Terms(OvernightIndex index, int lookback, int lockout, boolean shift, boolean telescopic,
            RateAveraging.Type averaging, Date rateStart, Date rateEnd) {

        Terms(final OvernightIndex index, final int lookback, final int lockout, final boolean shift) {
            this(index, lookback, lockout, shift, false, COMPOUND, new Date(), new Date());
        }
    }

    private final String name;
    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;
    private Handle<YieldTermStructure> other;
    private Gaussian1dModel model;
    private Map<String, Terms> terms;

    public Gaussian1dCompoundedRateTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        other = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.025, new Actual360()));
        model = new Gsr(curve, List.of(new Date(16, Month.September, 2016)), new double[] { 0.012, 0.009 }, 0.02, 60.0);
        final OvernightIndex sofr = new Sofr(curve);
        final OvernightIndex lagged = new OvernightIndex("lagged", 2, new EURCurrency(), new Target(),
                new Thirty360(Thirty360.Convention.BondBasis), curve);
        terms = Map.ofEntries(
                Map.entry("plain", new Terms(sofr, OWN, 0, false)),
                Map.entry("running", new Terms(sofr, OWN, 0, false)),
                Map.entry("shift without lookback", new Terms(sofr, OWN, 0, true)),
                Map.entry("lookback of zero, shift", new Terms(sofr, 0, 0, true)),
                Map.entry("lookback", new Terms(sofr, 5, 0, false)),
                Map.entry("lookback, shift", new Terms(sofr, 5, 0, true)),
                Map.entry("lookback, shift, lockout", new Terms(sofr, 5, 2, true)),
                Map.entry("lookback, shift, telescopic",
                        new Terms(sofr, 5, 0, true, true, COMPOUND, new Date(), new Date())),
                Map.entry("lockout", new Terms(sofr, OWN, 3, false)),
                Map.entry("telescopic", new Terms(sofr, OWN, 0, false, true, COMPOUND, new Date(), new Date())),
                Map.entry("averaged",
                        new Terms(sofr, OWN, 0, false, false, RateAveraging.Type.Simple, new Date(), new Date())),
                Map.entry("rate of another period",
                        new Terms(sofr, OWN, 0, false, false, COMPOUND, new Date(16, Month.June, 2016),
                                new Date(14, Month.September, 2016))),
                Map.entry("lagged index", new Terms(lagged, OWN, 0, false)),
                Map.entry("lagged index, shift", new Terms(lagged, OWN, 0, true)),
                Map.entry("lagged index, lookback, shift", new Terms(lagged, 5, 0, true)));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static OvernightIndexedCoupon coupon(final Terms t, final Date start, final Date end) {
        return new OvernightIndexedCoupon(end.add(5), 1.0e6, start, end, t.index, 0.7, 0.001, new Date(), new Date(),
                new Actual365Fixed(), t.telescopic, t.averaging, t.lookback, t.lockout, t.shift, false, t.rateStart,
                t.rateEnd);
    }

    private void compare(final String what, final Object cpp, final DoubleSupplier rate) {
        if (cpp instanceof String) {
            check.error(what, cpp, rate::getAsDouble);
        } else {
            check.value(what, cpp, rate);
        }
    }

    @Test
    public void matchesCpp() {
        final Terms t = terms.get(name);
        assertNotNull("no case of this name in the test", t);
        final JSONArray expected = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray("rates");
        int i = 0;
        if (name.equals("running")) {
            final OvernightIndexedCoupon c =
                    coupon(t, new Date(1, Month.September, 2015), new Date(1, Month.December, 2015));
            for (final Date d : List.of(new Date(), TODAY, new Date(1, Month.October, 2015))) {
                compare(d.toString(), expected.get(i++), () -> model.compoundedRate(c, d));
            }
            compare("today", expected.get(0), () -> model.compoundedRate(c));
        } else {
            // The period starts on a Sunday and ends on a Saturday.
            final OvernightIndexedCoupon c =
                    coupon(t, new Date(18, Month.September, 2016), new Date(17, Month.December, 2016));
            for (final Date d : List.of(new Date(), TODAY, new Date(10, Month.June, 2016),
                    new Date(16, Month.September, 2016), new Date(20, Month.September, 2016),
                    new Date(15, Month.November, 2016), new Date(1, Month.February, 2017))) {
                for (final double y : new double[] { -1.5, 0.0, 2.0 }) {
                    compare(d + ", " + y, expected.get(i++), () -> model.compoundedRate(c, d, y));
                    compare(d + ", " + y + ", other curve", expected.get(i++),
                            () -> model.compoundedRate(c, d, y, other));
                }
            }
        }
        assertEquals("size", expected.length(), i);
        check.assertNoDifference();
    }
}
