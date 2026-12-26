/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link InterestRate} with every compounding convention, and the yield measures of {@link CashFlows} with them.
 * Reference: {@code migration-harness/cpp/probes/termstructures/interest_rate_probe.cpp}.
 */
public class InterestRateReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/interest_rate");

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private Date savedDate;
    private int values;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    private void check(final String name, final Object expected, final Supplier<Object> f) {
        values++;
        Object actual;
        try {
            actual = f.get();
        } catch (final LibraryException e) {
            actual = e.getMessage();
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void assertNoFailures(final int count) {
        assertTrue(failures.size() + " of " + values + " differ: " + failures.subList(0, Math.min(12, failures.size())),
                failures.isEmpty());
        assertEquals(count, values);
    }

    @Test
    public void factors() {
        final DayCounter dc = new Actual360();
        final JSONArray expected = REFERENCE.getCase("factors").expectedArray();
        for (int i = 0; i < expected.length(); i++) {
            final JSONObject e = expected.getJSONObject(i);
            final Supplier<Compounding> comp = () -> Compounding.valueOf(e.getString("compounding"));
            final Frequency freq = Frequency.valueOf(e.getInt("frequency"));
            final double t = e.getDouble("time");
            final String at = " of " + e.getString("compounding") + " " + freq + " at " + t;
            check("compoundFactor" + at, e.get("compoundFactor"),
                    () -> new InterestRate(0.04, dc, comp.get(), freq).compoundFactor(t));
            check("discountFactor" + at, e.get("discountFactor"),
                    () -> new InterestRate(-0.01, dc, comp.get(), freq).discountFactor(t));
            check("firstDerivative" + at, e.get("firstDerivative"),
                    () -> new InterestRate(0.04, dc, comp.get(), freq).discountFactorFirstDerivative(t));
            check("secondDerivative" + at, e.get("secondDerivative"),
                    () -> new InterestRate(0.04, dc, comp.get(), freq).discountFactorSecondDerivative(t));
            check("firstDerivativeOfNegativeRate" + at, e.get("firstDerivativeOfNegativeRate"),
                    () -> new InterestRate(-0.01, dc, comp.get(), freq).discountFactorFirstDerivative(t));
            check("secondDerivativeOfNegativeRate" + at, e.get("secondDerivativeOfNegativeRate"),
                    () -> new InterestRate(-0.01, dc, comp.get(), freq).discountFactorSecondDerivative(t));
            check("impliedRate" + at, e.get("impliedRate"),
                    () -> InterestRate.impliedRate(1.03, dc, comp.get(), freq, t).rate());
            check("impliedFromOne" + at, e.get("impliedFromOne"),
                    () -> InterestRate.impliedRate(1.0, dc, comp.get(), freq, t).rate());
        }
        assertNoFailures(8 * 240);
    }

    @Test
    public void dates() {
        final JSONObject e = (JSONObject) REFERENCE.getCase("dates").expectedRaw();
        final Date d1 = new Date(15, Month.January, 2026);
        final Date d2 = new Date(20, Month.May, 2026);
        final Date r1 = new Date(1, Month.January, 2026);
        final Date r2 = new Date(1, Month.July, 2026);
        final DayCounter isma = new ActualActual(ActualActual.Convention.ISMA);
        final DayCounter a360 = new Actual360();
        final InterestRate act = new InterestRate(0.05, isma, Compounding.Compounded, Frequency.Semiannual);
        check("compoundFactor", e.get("compoundFactor"), () -> act.compoundFactor(d1, d2, r1, r2));
        check("compoundFactorOfNoTime", e.get("compoundFactorOfNoTime"), () -> act.compoundFactor(d1, d1, r1, r2));
        check("compoundFactorBackwards", e.get("compoundFactorBackwards"), () -> act.compoundFactor(d2, d1, r1, r2));
        check("discountFactor", e.get("discountFactor"), () -> act.discountFactor(d1, d2, r1, r2));
        check("discountFactorBackwards", e.get("discountFactorBackwards"), () -> act.discountFactor(d2, d1, r1, r2));
        check("impliedRate", e.get("impliedRate"), () -> InterestRate.impliedRate(1.02, isma,
                Compounding.Compounded, Frequency.Quarterly, d1, d2, r1, r2).rate());
        check("impliedRateBackwards", e.get("impliedRateBackwards"),
                () -> InterestRate.impliedRate(1.02, a360, Compounding.Simple, Frequency.Annual, d2, d1).rate());
        check("equivalentRate", e.get("equivalentRate"), () -> act.equivalentRate(isma,
                Compounding.Continuous, Frequency.Annual, d1, d2, r1, r2).rate());
        check("equivalentRateOfNoTime", e.get("equivalentRateOfNoTime"),
                () -> act.equivalentRate(a360, Compounding.Simple, Frequency.Annual, d1, d1).rate());
        check("equivalentRateBackwards", e.get("equivalentRateBackwards"),
                () -> act.equivalentRate(a360, Compounding.Simple, Frequency.Annual, d2, d1).rate());
        check("nullRateHasNoFactor", e.get("nullRateHasNoFactor"), () -> new InterestRate().compoundFactor(1.0));
        check("nullRateIsZero", e.get("nullRateIsZero"), () -> new InterestRate().rate() == 0.0);
        assertNoFailures(12);
    }

    @Test
    public void texts() {
        final JSONArray e = REFERENCE.getCase("texts").expectedArray();
        check("null", e.get(0), () -> new InterestRate().toString());
        check("zero", e.get(1),
                () -> new InterestRate(0.0, new Actual360(), Compounding.Simple, Frequency.Annual).toString());
        final List<String> names = Arrays.asList("Simple", "Compounded", "Continuous", "SimpleThenCompounded",
                "CompoundedThenSimple");
        for (int i = 0; i < names.size(); i++) {
            final String name = names.get(i);
            check(name, e.get(i + 2), () -> new InterestRate(0.0312345678, new Actual365Fixed(),
                    Compounding.valueOf(name), Frequency.Quarterly).toString());
        }
        assertNoFailures(7);
    }

    @Test
    public void frequencies() {
        for (final Object x : REFERENCE.getCase("frequencies").expectedArray()) {
            final JSONObject e = (JSONObject) x;
            check("frequency", e.get("name"), () -> Frequency.valueOf(e.getInt("value")).toString());
        }
        assertNoFailures(13);
    }

    @Test
    public void refused() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("refused").expectedRaw();
        final ReferenceCheck texts = new ReferenceCheck();
        final Date d1 = new Date(15, Month.January, 2026);
        final Date d2 = new Date(20, Month.May, 2026);
        final DayCounter dc = new Actual360();
        final InterestRate simple = new InterestRate(0.05, dc, Compounding.Simple, Frequency.Annual);
        final FlatForward curve = new FlatForward(new Date(15, Month.May, 2026), 0.03, new Actual365Fixed());
        final Map<String, Runnable> calls = new HashMap<>();
        calls.put("frequency", () -> new InterestRate(0.05, dc, Compounding.Compounded, Frequency.Once));
        calls.put("factor of a negative time", () -> simple.compoundFactor(-0.12345678901));
        calls.put("factor of a null rate", () -> new InterestRate().compoundFactor(1.0));
        calls.put("factor of a null rate for dates", () -> new InterestRate().compoundFactor(d1, d2));
        calls.put("factor backwards", () -> simple.compoundFactor(d2, d1));
        calls.put("discount backwards", () -> simple.discountFactor(d2, d1));
        calls.put("implied by no factor",
                () -> InterestRate.impliedRate(0.0, dc, Compounding.Simple, Frequency.Annual, 1.0));
        calls.put("implied by one",
                () -> InterestRate.impliedRate(1.0, dc, Compounding.Simple, Frequency.Annual, -0.5));
        calls.put("implied in no time",
                () -> InterestRate.impliedRate(1.1, dc, Compounding.Simple, Frequency.Annual, 0.0));
        calls.put("implied backwards",
                () -> InterestRate.impliedRate(1.1, dc, Compounding.Simple, Frequency.Annual, d2, d1));
        calls.put("equivalent backwards",
                () -> simple.equivalentRate(dc, Compounding.Simple, Frequency.Annual, d2, d1));
        calls.put("forward backwards", () -> curve.forwardRate(d2, d1, dc, Compounding.Simple));
        calls.put("forward backwards in time", () -> curve.forwardRate(0.7, 0.1234567, Compounding.Simple));
        assertEquals(cpp.keySet(), calls.keySet());
        calls.forEach((name, call) -> texts.error(name, cpp.get(name), call));
        texts.assertNoDifference();
    }

    @Test
    public void yieldMeasures() {
        final Date today = new Date(15, Month.May, 2026);
        settings.setEvaluationDate(today.clone());
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(3.0, new Date(1, Month.July, 2026)));
        leg.add(new SimpleCashFlow(4.0, new Date(15, Month.November, 2026)));
        leg.add(new SimpleCashFlow(5.0, new Date(20, Month.May, 2027)));
        leg.add(new SimpleCashFlow(104.0, new Date(15, Month.May, 2029)));
        final DayCounter dc = new Actual365Fixed();
        final JSONArray expected = REFERENCE.getCase("measures").expectedArray();
        for (int i = 0; i < expected.length(); i++) {
            final JSONObject e = expected.getJSONObject(i);
            final Frequency freq = Frequency.valueOf(e.getInt("frequency"));
            final Supplier<Compounding> comp = () -> Compounding.valueOf(e.getString("compounding"));
            final Supplier<InterestRate> y = () -> new InterestRate(0.035, dc, comp.get(), freq);
            final String at = " of " + e.getString("compounding") + " " + freq;
            check("npv" + at, e.get("npv"), () -> CashFlows.npv(leg, y.get(), false, today, today));
            for (final CashFlows.Duration type : CashFlows.Duration.values()) {
                final String name = type.toString().toLowerCase() + "Duration";
                check(name + at, e.get(name), () -> CashFlows.duration(leg, y.get(), type, false, today, today));
            }
            check("convexity" + at, e.get("convexity"), () -> CashFlows.convexity(leg, y.get(), false, today, today));
            check("basisPointValue" + at, e.get("basisPointValue"),
                    () -> CashFlows.basisPointValue(leg, y.get(), false, today, today));
            check("yieldValueBasisPoint" + at, e.get("yieldValueBasisPoint"),
                    () -> CashFlows.yieldValueBasisPoint(leg, y.get(), false, today, today));
            check("yield" + at, e.get("yield"), () -> CashFlows.yield(leg, 101.0, dc, comp.get(), freq, false, today,
                    today, 1.0e-12, 100, 0.05));
        }
        assertNoFailures(8 * 10);
    }
}
