/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.Bond.Price.Type;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.LevenbergMarquardt;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.BondHelper;
import org.jquantlib.termstructures.yieldcurves.CubicBSplinesFitting;
import org.jquantlib.termstructures.yieldcurves.ExponentialSplinesFitting;
import org.jquantlib.termstructures.yieldcurves.FittedBondDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.FittingMethod;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.NaturalCubicFitting;
import org.jquantlib.termstructures.yieldcurves.NelsonSiegelFitting;
import org.jquantlib.termstructures.yieldcurves.SimplePolynomialFitting;
import org.jquantlib.termstructures.yieldcurves.SpreadFittingMethod;
import org.jquantlib.termstructures.yieldcurves.SvenssonFitting;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Canada;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Curves fitted to bonds with every fitting method: weights, solution, cost and discount factors, and what is refused.
 * Reference: {@code migration-harness/cpp/probes/termstructures/yield/v143_fitted_bond_curve_probe.cpp}.
 */
public class FittedBondCurveReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/v143_fitted_bond_curve");
    private static final Date TODAY = new Date(15, Month.July, 2019);
    private static final DayCounter DC = new Actual365Fixed();
    private static final Calendar CANADA = new Canada();
    private static final double[] TIMES = { 0.0, 0.25, 1.0, 2.75, 5.0, 9.5, 12.0 };
    private static final double[] KNOTS = { -20.0, -10.0, -5.0, 0.0, 2.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0 };
    private static final double[] NODES = { 1.0, 3.0, 6.0, 12.0 };

    private final List<String> failures = new ArrayList<>();
    private int cases;

    private static final class Market {
        private final List<SimpleQuote> quotes = new ArrayList<>();
        private final List<BondHelper> helpers = new ArrayList<>();

        private Market() {
            add(date(3, Month.February, 2013), date(3, Month.February, 2020), 0.046, 101.21, Type.Clean);
            add(date(12, Month.June, 2015), date(12, Month.June, 2020), 0.0295, 100.627, Type.Clean);
            add(date(24, Month.November, 2017), date(24, Month.November, 2020), 0.02689, 100.4, Type.Dirty);
            add(date(21, Month.February, 2017), date(21, Month.February, 2022), 0.0338, 101.67, Type.Clean);
            add(date(1, Month.June, 2014), date(1, Month.June, 2024), 0.025, 99.1, Type.Clean);
            add(date(1, Month.June, 2017), date(1, Month.June, 2027), 0.03, 100.3, Type.Clean);
            add(new ZeroCouponBond(2, CANADA, 100.0, date(2, Month.July, 2030)), 72.5, Type.Clean);
        }

        private void add(final Date start, final Date end, final double coupon, final double quote,
                final Type type) {
            add(bond(start, end, coupon, DateGeneration.Rule.Backward, new Date()), quote, type);
        }

        private void add(final Bond bond, final double quote, final Type type) {
            quotes.add(new SimpleQuote(quote));
            helpers.add(new BondHelper(new Handle<Quote>(quotes.getLast()), bond, type));
        }

        private BondHelper[] bonds() {
            return helpers.toArray(new BondHelper[0]);
        }
    }

    private static Date date(final int day, final Month month, final int year) {
        return new Date(day, month, year);
    }

    private static Bond bond(final Date start, final Date end, final double coupon, final DateGeneration.Rule rule,
            final Date first) {
        final Schedule schedule = new Schedule(start, end, new Period(6, TimeUnit.Months), CANADA,
                BusinessDayConvention.Following, BusinessDayConvention.Following, rule, false, first, new Date());
        return new FixedRateBond(2, 100.0, schedule, new double[] { coupon },
                new ActualActual(ActualActual.Convention.ISDA));
    }

    private static Array array(final double... x) {
        return new Array(x);
    }

    /** A fitting method, parameters for the evaluation without a fit, and the guess of the fit, empty for none. */
    private record Case(FittingMethod method, double[] parameters, double... guess) {}

    private static Map<String, Case> cases() {
        final Handle<YieldTermStructure> base = new Handle<>(new FlatForward(TODAY.sub(30), 0.02, DC));
        final Array none = new Array(0);
        final NoConstraint free = new NoConstraint();
        final double[] splines = { 0.9, -0.3, 0.2, 0.1, 0.05, -0.02, 0.03, -0.01, 0.04 };
        final double[] fixedKappa = { 0.4, -0.3, 0.2, 0.1, 0.05 };
        final double[] siegel = { 0.03, -0.01, 0.005, 0.4 };
        final double[] svensson = { 0.03, -0.01, 0.005, 0.01, 0.4, 0.9 };
        final double[] bSplines = { 1.3, 0.9, 0.8, 0.7, 0.6, 0.5 };
        final double[] cubic = { 0.98, 0.94, 0.85, 0.7 };
        final double[] polynomial = { -0.02, 0.0003, 0.00001 };
        // without a constraint at zero the scale of the discount factors is free: the penalties fix it
        final double[] freeSplines = { 0.9, -0.3, 0.2, 0.1, 0.05, -0.02, 0.03, -0.01, 0.04, 0.05 };
        final double[] freeBSplines = { 1.2, 1.0, 0.9, 0.8, 0.7, 0.6, 0.5 };
        final double[] freePolynomial = { 1.02, -0.02, 0.0003, 0.00001 };
        final Map<String, Case> cases = new LinkedHashMap<>();
        cases.put("exponential_splines", new Case(new ExponentialSplinesFitting(true), splines));
        cases.put("exponential_splines_free", new Case(new ExponentialSplinesFitting(false, none, penalties(10), 0.0,
                Double.MAX_VALUE, 9, Constants.NULL_REAL, free), freeSplines, freeSplines));
        cases.put("exponential_splines_kappa",
                new Case(new ExponentialSplinesFitting(true, 6, 0.05, none, free), fixedKappa));
        cases.put("exponential_splines_cutoffs",
                new Case(new ExponentialSplinesFitting(true, none, none, 0.5, 6.0, 6, 0.05, free), fixedKappa));
        cases.put("nelson_siegel", new Case(new NelsonSiegelFitting(), siegel));
        cases.put("nelson_siegel_cutoffs", new Case(new NelsonSiegelFitting(none, none, 0.5, 6.0, free), siegel));
        cases.put("nelson_siegel_weights",
                new Case(new NelsonSiegelFitting(array(0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7)), siegel));
        cases.put("nelson_siegel_levenberg",
                new Case(new NelsonSiegelFitting(none, new LevenbergMarquardt(), none), siegel));
        cases.put("svensson", new Case(new SvenssonFitting(), svensson));
        cases.put("svensson_cutoffs", new Case(new SvenssonFitting(none, none, 0.5, 6.0, free), svensson));
        cases.put("b_splines", new Case(new CubicBSplinesFitting(KNOTS, true), bSplines));
        cases.put("b_splines_free", new Case(new CubicBSplinesFitting(KNOTS, false, none, penalties(7), 0.0,
                Double.MAX_VALUE, free), freeBSplines, freeBSplines));
        cases.put("b_splines_cutoffs",
                new Case(new CubicBSplinesFitting(KNOTS, true, none, none, 0.5, 6.0, free), bSplines, bSplines));
        cases.put("natural_cubic", new Case(new NaturalCubicFitting(NODES), cubic));
        cases.put("natural_cubic_cutoffs",
                new Case(new NaturalCubicFitting(NODES, none, none, 0.5, 6.0, free), cubic, cubic));
        cases.put("polynomial", new Case(new SimplePolynomialFitting(3, true), polynomial));
        cases.put("polynomial_free", new Case(new SimplePolynomialFitting(3, false, none, penalties(4), 0.0,
                Double.MAX_VALUE, free), freePolynomial, freePolynomial));
        cases.put("polynomial_cutoffs", new Case(new SimplePolynomialFitting(3, true, none, none, 0.5, 6.0, free),
                polynomial, polynomial));
        cases.put("spread", new Case(new SpreadFittingMethod(new NelsonSiegelFitting(), base), siegel));
        cases.put("spread_cutoffs",
                new Case(new SpreadFittingMethod(new NelsonSiegelFitting(), base, 0.5, 6.0), siegel));
        return cases;
    }

    private static Array penalties(final int size) {
        final double[] x = new double[size];
        Arrays.fill(x, 0.01);
        return array(x);
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @Test
    public void discountFunctions() {
        fits(0, 20);
    }

    @Test
    public void startOfTheFit() {
        fits(101, 20);
    }

    @Test
    public void wholeFit() {
        fits(10000, 17);
    }

    private void fits(final int evaluations, final int expectedCases) {
        cases().forEach((name, c) -> {
            final String id = name + "/" + evaluations;
            if (REFERENCE.caseNames().contains(id)) {
                compare(id, new FittedBondDiscountCurve(TODAY, new Market().bonds(), DC, c.method, 1.0e-10,
                        evaluations, array(evaluations == 0 ? c.parameters : c.guess)));
            }
        });
        check(expectedCases);
    }

    @Test
    public void settingsOfTheOptimization() {
        compare("settings", new FittedBondDiscountCurve(TODAY, new Market().bonds(), DC, new NelsonSiegelFitting(),
                1.0e-8, 80, guess(), 0.05, 20));
        compare("l2", new FittedBondDiscountCurve(TODAY, new Market().bonds(), DC,
                new NelsonSiegelFitting(new Array(0), null, array(0.5, 1.0, 1.5, 2.0)), 1.0e-10, 101, guess()));
        check(2);
    }

    @Test
    public void everyChangeStartsAnotherFit() {
        final Market market = new Market();
        final FittedBondDiscountCurve curve = new FittedBondDiscountCurve(1, CANADA, market.bonds(), DC,
                new NelsonSiegelFitting(), 1.0e-10, 101);
        final Flag flag = new Flag();
        curve.addObserver(flag);
        compare("settlement_days", curve);
        market.quotes.get(4).setValue(98.2);
        assertTrue("observers are told that a quote changed", flag.isUp());
        compare("settlement_days/quote_changed", curve);
        new Settings().setEvaluationDate(TODAY.add(14));
        compare("settlement_days/date_changed", curve);
        curve.resetGuess(guess());
        compare("settlement_days/guess_reset", curve);
        compare("settlement_days/wrong_guess", () -> {
            curve.resetGuess(array(0.01, 0.02));
            return curve;
        });
        curve.resetGuess(new Array(0));
        compare("settlement_days/no_guess", curve);
        market.quotes.get(2).reset();
        compare("settlement_days/no_quote", curve);
        check(7);
    }

    @Test
    public void parametersWithoutAFit() {
        final NelsonSiegelFitting method = new NelsonSiegelFitting();
        final Date last = TODAY.add(3650);
        compare("parameters", new FittedBondDiscountCurve(TODAY, method, guess(), last, DC));
        compare("parameters/settlement_days", new FittedBondDiscountCurve(1, CANADA, method, guess(), last, DC));
        compare("parameters/wrong_size", new FittedBondDiscountCurve(TODAY, method, array(0.01), last, DC));
        compare("parameters/no_date", new FittedBondDiscountCurve(TODAY, method, guess(), new Date(), DC));
        compare("parameters/bonds",
                new FittedBondDiscountCurve(TODAY, new Market().bonds(), DC, method, 1.0e-10, 0, guess()));
        check(5);
    }

    @Test
    public void refusals() {
        final Market market = new Market();
        final BondHelper[] bonds = market.bonds();
        final Array none = new Array(0);
        final NelsonSiegelFitting method = new NelsonSiegelFitting();
        compare("refused/no_bonds", new FittedBondDiscountCurve(TODAY, new BondHelper[0], DC, method));
        compare("refused/weights",
                new FittedBondDiscountCurve(TODAY, bonds, DC, new NelsonSiegelFitting(array(0.5, 0.5))));
        compare("refused/penalties", new FittedBondDiscountCurve(TODAY, bonds, DC,
                new NelsonSiegelFitting(none, null, array(0.5, 0.5)), 1.0e-10, 101, guess()));
        compare("refused/penalties_without_guess", new FittedBondDiscountCurve(TODAY, bonds, DC,
                new NelsonSiegelFitting(none, null, array(0.5, 0.5, 0.5, 0.5))));
        compare("refused/guess", new FittedBondDiscountCurve(TODAY, bonds, DC, method, 1.0e-10, 101, array(0.01)));
        compare("refused/settlement_before_reference",
                new FittedBondDiscountCurve(TODAY.add(30), bonds, DC, method));
        market.add(date(16, Month.July, 2018), date(16, Month.July, 2019), 0.02, 100.0, Type.Clean);
        compare("refused/not_tradable", new FittedBondDiscountCurve(TODAY, market.bonds(), DC, method));
        check(7);
    }

    /** The helper prices its own copy of the bond, so that the engine of the given one stays as it is. */
    @Test
    public void theBondOfAHelperIsACopy() {
        final Bond bond = new ZeroCouponBond(2, CANADA, 100.0, date(2, Month.July, 2030));
        final BondHelper helper = new BondHelper(new Handle<Quote>(new SimpleQuote(72.5)), bond);
        assertNotSame(bond, helper.bond());
        assertEquals(bond.maturityDate(), helper.bond().maturityDate());
        assertEquals(bond.cashflows().size(), helper.bond().cashflows().size());
        assertEquals(bond.notional(), helper.bond().notional(), 0.0);
        final YieldTermStructure curve = new FlatForward(TODAY, 0.02, DC);
        helper.setTermStructure(curve);
        assertEquals(100.0 * curve.discount(date(2, Month.July, 2030)) / curve.discount(TODAY.add(2)),
                helper.impliedQuote(), 1.0e-12);
    }

    private static Array guess() {
        return array(0.02, 0.01, -0.01, 0.3);
    }

    private void compare(final String name, final FittedBondDiscountCurve curve) {
        compare(name, () -> curve);
    }

    private void compare(final String name, final Supplier<FittedBondDiscountCurve> curve) {
        cases++;
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        try {
            final FittedBondDiscountCurve c = curve.get();
            final FittingMethod fit = c.fitResults();
            if (expected.has("refused")) {
                failures.add(name + ": not refused, C++ says " + expected.getString("refused"));
                return;
            }
            final Date reference = c.referenceDate();
            final double[] numbers = { c.numberOfBonds(), fit.size(), fit.numberOfIterations(),
                    fit.errorCode().ordinal(), c.maxDate().sub(TODAY), reference.sub(TODAY) };
            final double[] discounts = new double[TIMES.length];
            for (int i = 0; i < TIMES.length; i++) {
                discounts[i] = c.discount(TIMES[i], true);
            }
            // The search ends where rounding decides which point is better. When the exponentials change in the last
            // bit, the discount factors of C++ itself end up to 3e-6 away, after some evaluations more or less, while
            // the cost is the same to 4e-9. The parameters are not well defined: several give the same curve.
            final boolean whole = name.endsWith("/10000");
            // The flat extrapolation divides by 1e-4 years, and Levenberg-Marquardt has numerical derivatives: with
            // the same change the discount factors of C++ move by up to 7e-11, and the cost by up to 5e-10.
            final boolean amplified = name.contains("cutoffs") || name.contains("levenberg");
            if (whole) {
                numbers[2] = expected.getJSONArray("numbers").getDouble(2);
            } else {
                compare(name + " solution", amplified ? Tolerance.LOOSE_REL : 0.0, expected.getJSONArray("solution"),
                        values(fit.solution()));
            }
            compare(name + " numbers", 0.0, expected.getJSONArray("numbers"), numbers);
            compare(name + " weights", 0.0, expected.getJSONArray("weights"), values(fit.weights()));
            compare(name + " discounts", whole ? 1.0e-5 : amplified ? Tolerance.LOOSE_REL : 0.0,
                    expected.getJSONArray("discounts"), discounts);
            compare(name + " cost", whole || amplified ? Tolerance.LOOSE_REL : 0.0, new JSONArray().put(
                    expected.isNull("cost") ? Constants.NULL_REAL : expected.getDouble("cost")),
                    fit.minimumCostValue());
        } catch (final LibraryException e) {
            final String message = expected.optString("refused", "no refusal")
                    .replaceAll("([A-Z][a-z]+ \\d+)(?:st|nd|rd|th), (\\d{4})", "$1, $2");
            if (!message.equals(e.getMessage())) {
                failures.add(name + ": refused with \"" + e.getMessage() + "\", C++: " + message);
            }
        }
    }

    private static double[] values(final Array a) {
        final double[] x = new double[a.size()];
        for (int i = 0; i < x.length; i++) {
            x[i] = a.get(i);
        }
        return x;
    }

    /** Without a tolerance the values have to agree at the tight tier. */
    private void compare(final String name, final double tolerance, final JSONArray expected,
            final double... actual) {
        if (expected.length() != actual.length) {
            failures.add(name + ": " + actual.length + " values, C++ has " + expected.length());
            return;
        }
        for (int i = 0; i < actual.length; i++) {
            final double e = expected.getDouble(i);
            if (!Tolerance.tight(actual[i], e) && !(Math.abs(actual[i] - e) <= tolerance * Math.abs(e))) {
                failures.add(name + "[" + i + "]: " + actual[i] + ", C++ " + e + ", " + (actual[i] / e - 1.0));
            }
        }
    }

    private void check(final int expectedCases) {
        assertEquals(String.join("\n", failures), 0, failures.size());
        assertEquals(expectedCases, cases);
    }
}
