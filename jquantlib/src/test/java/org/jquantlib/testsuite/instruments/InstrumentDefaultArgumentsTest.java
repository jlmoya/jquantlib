/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Callability;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.callablebonds.CallableBondVolatilityStructure;
import org.jquantlib.experimental.callablebonds.CallableFixedRateBond;
import org.jquantlib.experimental.callablebonds.TreeCallableFixedRateBondEngine;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.instruments.CallabilitySchedule;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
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
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Arguments that a caller leaves out have the values of C++'s default arguments. The keys of the reference end with the
 * number of arguments given. Reference: {@code cpp/probes/instruments/instrument_default_arguments_probe.cpp}.
 */
public class InstrumentDefaultArgumentsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/instrument_default_arguments");
    private static final VanillaSwap.Type PAYER = VanillaSwap.Type.Payer;

    private final Date today = new Date(15, Month.September, 2025);
    private final DayCounter a360 = new Actual360();
    private final DayCounter t360 = new Thirty360(Thirty360.Convention.BondBasis);
    private final ReferenceCheck check = new ReferenceCheck();

    private Date savedDate;
    private Handle<YieldTermStructure> curve;
    private JSONObject cpp;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);
        curve = new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed()));
    }

    @After
    public void restoreSettings() {
        new Settings().setEvaluationDate(savedDate);
    }

    private void load(final String name) {
        cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private void swap(final String name, final Swap swap) {
        swap.setPricingEngine(new DiscountingSwapEngine(curve));
        final JSONArray expected = cpp.getJSONArray(name);
        check.value(name + ", first leg", expected.get(0), () -> swap.legNPV(0));
        check.value(name + ", second leg", expected.get(1), () -> swap.legNPV(1));
        check.same(name + ", first size", expected.get(2), () -> swap.leg(0).size());
        check.same(name + ", second size", expected.get(3), () -> swap.leg(1).size());
        check.date(name + ", maturity", expected.get(4), swap::maturityDate);
    }

    private static Schedule schedule(final int months) {
        return new Schedule(new Date(17, Month.October, 2025), new Date(17, Month.October, 2027),
                new Period(months, TimeUnit.Months), new Target(), BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Backward, false);
    }

    private static double[] n(final int size, final double value) {
        final double[] result = new double[size];
        Arrays.fill(result, value);
        return result;
    }

    @Test
    public void floatFloatSwap() {
        load("FloatFloatSwap");
        final double[] n1 = n(4, 100.0);
        final double[] n2 = n(8, 100.0);
        final double[] g1 = n(4, 1.1);
        final double[] s1 = n(4, 0.001);
        final double[] g2 = n(8, 0.9);
        final double[] s2 = n(8, 0.002);
        final double[] none = {};
        final Schedule a = schedule(6);
        final Schedule b = schedule(3);
        final IborIndex i = new Euribor6M(curve);
        final IborIndex j = new Euribor3M(curve);
        final DayCounter dc = a360;
        swap("9", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc));
        swap("10", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true));
        swap("11", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true));
        swap("12", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1));
        swap("13", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1));
        swap("14", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1, none));
        swap("15", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1, none, none));
        swap("16", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1, none, none, g2));
        swap("17", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1, none, none, g2, s2));
        swap("18", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1, none, none, g2, s2, none));
        swap("20", new FloatFloatSwap(PAYER, n1, n2, a, i, dc, b, j, dc, true, true, g1, s1, none, none, g2, s2, none,
                none, BusinessDayConvention.Preceding));
        check.assertNoDifference();
    }

    @Test
    public void nonstandardSwap() {
        load("NonstandardSwap");
        final double[] fixed = n(2, 100.0);
        final double[] floating = n(4, 100.0);
        final double[] rates = n(2, 0.03);
        final double[] g = n(4, 1.1);
        final double[] s = n(4, 0.001);
        final IborIndex i = new Euribor6M(curve);
        swap("12", new NonstandardSwap(PAYER, fixed, floating, schedule(12), rates, t360, schedule(6), i, g, s, a360,
                true));
        swap("13", new NonstandardSwap(PAYER, fixed, floating, schedule(12), rates, t360, schedule(6), i, g, s, a360,
                true, true));
        check.assertNoDifference();
    }

    @Test
    public void overnightIndexedSwap() {
        load("OvernightIndexedSwap");
        final double[] n = {100.0, 80.0};
        final Schedule s = schedule(12);
        final Estr estr = new Estr(curve);
        final BusinessDayConvention p = BusinessDayConvention.Preceding;
        final Calendar c = new NullCalendar();
        final RateAveraging.Type simple = RateAveraging.Type.Simple;
        final RateAveraging.Type compound = RateAveraging.Type.Compound;
        final double x = 0.001;
        swap("7", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x));
        swap("8", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2));
        swap("9", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2, p));
        swap("10", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2, p, c));
        swap("11", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2, p, c, true));
        swap("12", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2, p, c, true, simple));
        swap("13", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2, p, c, false, compound, 5));
        swap("14", new OvernightIndexedSwap(PAYER, n, s, 0.03, t360, estr, x, 2, p, c, false, compound, 5, 2));
        check.assertNoDifference();
    }

    @Test
    public void callableBond() {
        load("callable bonds");
        final Date issue = new Date(17, Month.March, 2025);
        final Schedule s = new Schedule(issue, new Date(17, Month.March, 2030), new Period(6, TimeUnit.Months),
                new Target(), BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted,
                DateGeneration.Rule.Backward, false);
        final CallabilitySchedule calls = new CallabilitySchedule();
        calls.add(new Callability(new Callability.Price(100.0, Callability.Price.Type.Clean), Callability.Type.Call,
                new Date(17, Month.September, 2027)));
        final CallableFixedRateBond bond = new CallableFixedRateBond(2, 100.0, s, new double[] {0.05}, t360,
                BusinessDayConvention.Following, 100.0, issue, calls);
        bond.setPricingEngine(new TreeCallableFixedRateBondEngine(new HullWhite(curve, 0.03, 0.01), 40));
        final Date settlement = new Date(1, Month.October, 2025);
        final Compounding c = Compounding.Compounded;
        final Frequency f = Frequency.Semiannual;
        check.value("OAS/6", cpp.get("OAS/6"), () -> bond.OAS(97.0, curve, a360, c, f, settlement));
        check.value("OAS/7", cpp.get("OAS/7"), () -> bond.OAS(97.0, curve, a360, c, f, settlement, 1.0e-4));
        check.value("OAS/8", cpp.get("OAS/8"), () -> bond.OAS(97.0, curve, a360, c, f, settlement, 1.0e-4, 50));
        check.value("duration", cpp.get("effectiveDuration/5"), () -> bond.effectiveDuration(0.01, curve, a360, c, f));
        check.value("convexity", cpp.get("effectiveConvexity/5"),
                () -> bond.effectiveConvexity(0.01, curve, a360, c, f));
        check.assertNoDifference();
    }

    private void volatility(final String name, final CallableBondVolatilityStructure v) {
        check.same(name, cpp.getJSONArray("volatility, " + name).toList(), () -> List.of(v.calendar().empty(),
                v.dayCounter().empty(), v.businessDayConvention() == BusinessDayConvention.Following));
    }

    @Test
    public void callableBondVolatility() {
        load("callable bonds");
        volatility("day counter/0", new NoVolatility());
        volatility("day counter/1", new NoVolatility(a360));
        volatility("date/1", new NoVolatility(today));
        volatility("date/2", new NoVolatility(today, new Target()));
        volatility("date/3", new NoVolatility(today, new Target(), a360));
        volatility("days/2", new NoVolatility(2, new Target()));
        volatility("days/3", new NoVolatility(2, new Target(), a360));
        check.assertNoDifference();
    }

    private static final class NoVolatility extends CallableBondVolatilityStructure {

        NoVolatility() {
        }

        NoVolatility(final DayCounter dc) {
            super(dc);
        }

        NoVolatility(final Date date) {
            super(date);
        }

        NoVolatility(final Date date, final Calendar calendar) {
            super(date, calendar);
        }

        NoVolatility(final Date date, final Calendar calendar, final DayCounter dc) {
            super(date, calendar, dc);
        }

        NoVolatility(final int days, final Calendar calendar) {
            super(days, calendar);
        }

        NoVolatility(final int days, final Calendar calendar, final DayCounter dc) {
            super(days, calendar, dc);
        }

        @Override
        public Date maxDate() {
            return Date.maxDate();
        }

        @Override
        public Period maxBondTenor() {
            return new Period(1, TimeUnit.Years);
        }

        @Override
        public double minStrike() {
            return 0.0;
        }

        @Override
        public double maxStrike() {
            return 1.0;
        }

        @Override
        protected SmileSection smileSectionImpl(final double optionTime, final double bondLength) {
            return null;
        }

        @Override
        protected double volatilityImpl(final double optionTime, final double bondLength, final double strike) {
            return 0.0;
        }
    }
}
