/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.callablebonds;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.callablebonds.CallableFixedRateBond;
import org.jquantlib.experimental.callablebonds.TreeCallableFixedRateBondEngine;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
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
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Callable bonds with rights close to a coupon. Reference:
 * {@code migration-harness/cpp/probes/experimental/callablebonds/callable_bond_risk_probe.cpp}.
 */
public class CallableBondRiskReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/callablebonds/callable_bond_risk");

    private static final Calendar CALENDAR = new Target();
    private static final DayCounter ACT_365 = new Actual365Fixed();
    private static final DayCounter BOND_BASIS = new Thirty360(Thirty360.Convention.BondBasis);
    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;
    private static final Date TODAY = new Date(3, Month.June, 2004);
    private static final Date ISSUE = new Date(24, Month.February, 2004);
    private static final Date MATURITY = new Date(24, Month.February, 2009);
    private static final Schedule SCHEDULE = new Schedule(ISSUE, MATURITY, new Period(6, TimeUnit.Months), CALENDAR,
            MODIFIED, MODIFIED, DateGeneration.Rule.Backward, false);
    private static final Date COUPON = SCHEDULE.date(4);

    private static final Callability.Type CALL = Callability.Type.Call;
    private static final Callability.Type PUT = Callability.Type.Put;
    private static final Callability.Price.Type CLEAN = Callability.Price.Type.Clean;

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;
    private Handle<YieldTermStructure> curve;
    private PricingEngine engine;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.04, ACT_365));
        engine = new TreeCallableFixedRateBondEngine(new HullWhite(curve, 0.05, 0.01), 60, curve);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Callability right(final double price, final Callability.Price.Type quote,
            final Callability.Type type, final Date date) {
        return new Callability(new Callability.Price(price, quote), type, date);
    }

    private static CallabilitySchedule rights(final Callability... rights) {
        final CallabilitySchedule result = new CallabilitySchedule();
        for (final Callability right : rights) {
            result.add(right);
        }
        return result;
    }

    private static CallableFixedRateBond bond(final double face, final CallabilitySchedule rights) {
        return new CallableFixedRateBond(3, face, SCHEDULE, new double[] { 0.05 }, BOND_BASIS, MODIFIED, 100.0, ISSUE,
                rights);
    }

    private void price(final String what, final Object cpp, final double face, final Callability... rights) {
        final CallableFixedRateBond bond = bond(face, rights(rights));
        bond.setPricingEngine(engine);
        check.value(what, cpp, bond::cleanPrice);
    }

    @Test
    public void rightsBeforeACouponMatchCpp() {
        final int[] daysBefore = { 0, 1, 2, 5, 7, 8, 30 };
        for (final Callability.Type type : new Callability.Type[] { CALL, PUT }) {
            final boolean call = type == CALL;
            for (final Callability.Price.Type quote : Callability.Price.Type.values()) {
                final String name = "rights/" + (call ? "call" : "put") + (quote == CLEAN ? "/clean" : "/dirty");
                final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                final Callability onTheDay = right(100.5, quote, type, COUPON);
                price(name + ", on the day", cpp.get("on the day"), 100.0, onTheDay);
                for (int i = 0; i < daysBefore.length; ++i) {
                    final Date date = COUPON.sub(daysBefore[i]);
                    final Callability early = right(call ? 101.0 : 100.0, quote, type, date);
                    final Callability unreachable = right(call ? 200.0 : 0.0, quote, type, date);
                    final Callability second = right(call ? 100.75 : 100.25, quote, type, COUPON.sub(3));
                    final String what = name + ", " + daysBefore[i] + " days before, ";
                    price(what + "alone", cpp.getJSONArray("early").get(i), 100.0, early);
                    price(what + "unreachable", cpp.getJSONArray("unreachable").get(i), 100.0, unreachable, onTheDay);
                    price(what + "both", cpp.getJSONArray("both").get(i), 1000.0, early, onTheDay);
                    price(what + "reversed", cpp.getJSONArray("reversed").get(i), 1000.0, onTheDay, early);
                    price(what + "two before", cpp.getJSONArray("two before").get(i), 100.0, early, second, onTheDay);
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void rightsAroundEachCouponMatchCpp() {
        final Callability[] rights = new Callability[14];
        for (int i = 2; i < 9; ++i) {
            rights[2 * (i - 2)] = right(101.0, CLEAN, CALL, SCHEDULE.date(i).sub(2 * (i % 3)));
            rights[2 * (i - 2) + 1] = right(99.0, CLEAN, PUT, SCHEDULE.date(i));
        }
        price("around each coupon", REFERENCE.getCase("rights/around each coupon").expectedRaw(), 100.0, rights);
        check.assertNoDifference();
    }
}
