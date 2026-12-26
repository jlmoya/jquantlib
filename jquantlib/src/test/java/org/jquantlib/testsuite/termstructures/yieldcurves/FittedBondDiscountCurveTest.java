/*
 Copyright (C) 2026 JQuantLib migration contributors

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

package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.Bond.Price;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.pricingengines.bond.DiscountingBondEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.BondHelper;
import org.jquantlib.termstructures.yieldcurves.ExponentialSplinesFitting;
import org.jquantlib.termstructures.yieldcurves.FittedBondDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.FittingMethod;
import org.jquantlib.termstructures.yieldcurves.NelsonSiegelFitting;
import org.jquantlib.termstructures.yieldcurves.SimplePolynomialFitting;
import org.jquantlib.termstructures.yieldcurves.SvenssonFitting;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Canada;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

/**
 * Tests for {@link FittedBondDiscountCurve} parametric (no-fit) mode plus
 * the analytical {@link NelsonSiegelFitting}, {@link SvenssonFitting} and
 * {@link SimplePolynomialFitting} discount functions.
 *
 * <p>Reference values were computed independently in Python using the exact
 * formulas from QuantLib v1.42.1
 * {@code ql/termstructures/yield/nonlinearfittingmethods.cpp}.
 *
 * <p>Mirrors C++ test {@code testEvaluation} in
 * {@code test-suite/fittedbonddiscountcurve.cpp} (parametric path).
 */
public class FittedBondDiscountCurveTest {

    /** Tight tolerance for analytical discount-factor evaluation. */
    private static final double TIGHT = 1.0e-12;

    private static final double[] GRID = {
        0.5, 1.0, 2.0, 3.0, 5.0, 7.0, 10.0, 15.0, 19.0
    };

    @Test
    public void testNelsonSiegelDiscountFunction() {
        final Date today = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Date maxDate = today.add(new Period(20, TimeUnit.Years));

        // Params: c0 = 0.04, c1 = -0.02, c2 = 0.01, kappa = 0.5
        final Array params = new Array(new double[] { 0.04, -0.02, 0.01, 0.5 });

        final NelsonSiegelFitting fit = new NelsonSiegelFitting();
        final FittedBondDiscountCurve curve =
                new FittedBondDiscountCurve(today, fit, params, maxDate, dc);

        // Reference values computed in Python with the C++ formula
        // (k = kappa, r = c0 + (c1+c2)*(1-exp(-k*t))/((k+eps)*(t+eps)) - c2*exp(-k*t)).
        final double[] expected = {
            0.9883859580211468,
            0.9742714611772870,
            0.9417645335842487,
            0.9068586373522667,
            0.8373296407189543,
            0.7722166521498565,
            0.6842301343358408,
            0.5599386252473082,
            0.4771199867441009
        };

        for (int i = 0; i < GRID.length; i++) {
            assertTight("NS discount mismatch at t=" + GRID[i], expected[i], curve.discount(GRID[i]), TIGHT);
        }
    }

    @Test
    public void testSvenssonDiscountFunction() {
        final Date today = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Date maxDate = today.add(new Period(20, TimeUnit.Years));

        // Params: c0=0.04, c1=-0.02, c2=0.01, c3=0.005, kappa=0.5, kappa1=0.2
        final Array params = new Array(new double[] {
                0.04, -0.02, 0.01, 0.005, 0.5, 0.2
        });

        final SvenssonFitting fit = new SvenssonFitting();
        final FittedBondDiscountCurve curve =
                new FittedBondDiscountCurve(today, fit, params, maxDate, dc);

        final double[] expected = {
            0.9882703522846780,
            0.9738447483346691,
            0.9403164622680297,
            0.9040991612524092,
            0.8318164479184709,
            0.7643768800195534,
            0.6741444874337597,
            0.5488394109490421,
            0.4665907319362848
        };

        for (int i = 0; i < GRID.length; i++) {
            assertTight("Svensson discount mismatch at t=" + GRID[i], expected[i], curve.discount(GRID[i]), TIGHT);
        }
    }

    @Test
    public void testSimplePolynomialConstrainedAtZero() {
        final Date today = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Date maxDate = today.add(new Period(20, TimeUnit.Years));

        // degree=3, constrainAtZero=true → 3 free coefficients, d(0)=1
        final Array params = new Array(new double[] { -0.05, 0.01, -0.001 });

        final SimplePolynomialFitting fit = new SimplePolynomialFitting(3, true);
        final FittedBondDiscountCurve curve =
                new FittedBondDiscountCurve(today, fit, params, maxDate, dc);

        // Reference: d(t) = 1 + x[0]*t + x[1]*t^2 + x[2]*t^3
        final double[] expected = {
            0.9773749999999999,
            0.9590000000000000,
            0.9320000000000001,
            0.9129999999999999,
            0.8750000000000000,
            0.7969999999999999,
            0.5000000000000000,
            // For t=15 and t=19 the polynomial goes negative — but the curve
            // is still a valid evaluator. We test only up to t=10 to keep the
            // discount factors physically meaningful.
        };

        for (int i = 0; i < expected.length; i++) {
            assertTight("SimplePoly d=3 constrained mismatch at t=" + GRID[i], expected[i], curve.discount(GRID[i]), TIGHT);
        }
    }

    @Test
    public void testSimplePolynomialUnconstrained() {
        final Date today = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Date maxDate = today.add(new Period(20, TimeUnit.Years));

        // degree=2, constrainAtZero=false → 3 coeffs (degree+1)
        final Array params = new Array(new double[] { 1.0, 0.95, 0.85 });

        final SimplePolynomialFitting fit = new SimplePolynomialFitting(2, false);
        final FittedBondDiscountCurve curve =
                new FittedBondDiscountCurve(today, fit, params, maxDate, dc);

        // Reference: d(t) = x[0] + x[1]*t + x[2]*t^2
        final double[] expected = {
            1.6875000000000000,
            2.7999999999999998,
            6.2999999999999998,
            11.5000000000000000,
            27.0000000000000000,
            49.2999999999999972,
            95.5000000000000000,
            206.5000000000000000,
            325.8999999999999773
        };

        for (int i = 0; i < GRID.length; i++) {
            assertEquals("SimplePoly d=2 unconstrained mismatch at t=" + GRID[i],
                    expected[i], curve.discount(GRID[i]), TIGHT);
        }
    }

    /**
     * Mirrors C++ {@code testEvaluation}: parametric curve works as evaluator
     * up to its max date and rejects time queries past it.
     */
    @Test
    public void testEvaluationBeyondMaxDate() {
        final Date today = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Date maxDate = today.add(new Period(10, TimeUnit.Years));

        final Array params = new Array(new double[] { 0.04, -0.02, 0.01, 0.5 });
        final NelsonSiegelFitting fit = new NelsonSiegelFitting();
        final FittedBondDiscountCurve curve =
                new FittedBondDiscountCurve(today, fit, params, maxDate, dc);

        // OK within the curve's max range
        assertTrue("discount at 3.0 should be > 0",
                curve.discount(3.0) > 0.0);

        // Past the max date → must throw (extrapolation off by default)
        try {
            curve.discount(12.0);
            fail("Expected exception when querying past max curve time");
        } catch (final RuntimeException expected) {
            // OK — expected
        }
    }

    /** numberOfBonds() is zero for a parametric curve (no helpers). */
    @Test
    public void testFitResultsExposed() {
        final Date today = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Date maxDate = today.add(new Period(20, TimeUnit.Years));

        final Array params = new Array(new double[] { 0.04, -0.02, 0.01, 0.5 });
        final NelsonSiegelFitting fit = new NelsonSiegelFitting();
        final FittedBondDiscountCurve curve =
                new FittedBondDiscountCurve(today, fit, params, maxDate, dc);

        // trigger calculate by querying the curve
        curve.discount(1.0);

        assertEquals("solution() size matches fitting-method size",
                4, curve.fitResults().solution().size());
        assertEquals("Iterations should be zero in parametric mode",
                0, curve.fitResults().numberOfIterations());
    }

    /** C++ {@code testEvaluation}: fitted bond curves work as evaluators. */
    @Test
    public void testEvaluation() {
        final Date today = new Settings().evaluationDate().clone();
        final Date maxDate = today.add(new Period(10, TimeUnit.Years));
        final ExponentialSplinesFitting fittingMethod = new ExponentialSplinesFitting();
        final Array parameters = new Array(new double[] { -51293.44, -212240.36, 168668.51, 88792.74, 120712.13,
            -34332.83, -66479.66, 13605.17, 0.0 });
        final FittedBondDiscountCurve[] curves = {
            new FittedBondDiscountCurve(today, fittingMethod, parameters, maxDate, new Actual365Fixed()),
            new FittedBondDiscountCurve(0, new Target(), fittingMethod, parameters, maxDate, new Actual365Fixed())
        };
        for ( final FittedBondDiscountCurve curve : curves ) {
            // they work...
            curve.discount(3.0);
            // ...but not after the max date
            final LibraryException e = assertThrows(LibraryException.class, () -> curve.discount(12.0));
            assertTrue(e.getMessage(), e.getMessage().contains("past max curve time"));
        }
    }

    /** C++ {@code testFlatExtrapolation}: fitted bond curve with flat extrapolation. */
    @Test
    public void testFlatExtrapolation() {
        final Date asof = new Date(15, Month.July, 2019);
        new Settings().setEvaluationDate(asof);
        final DayCounter dc = new Actual365Fixed();
        final double[] quotes = { 101.2100, 100.6270, 99.9210, 101.6700 };
        final Bond[] bonds = {
            canadianBond(new Date(1, Month.February, 2013), new Date(3, Month.February, 2020),
                    new Date(3, Month.August, 2013), 0.046),
            canadianBond(new Date(12, Month.June, 2015), new Date(12, Month.June, 2020),
                    new Date(12, Month.December, 2015), 0.0295),
            canadianBond(new Date(24, Month.November, 2017), new Date(24, Month.November, 2020),
                    new Date(24, Month.May, 2018), 0.02689),
            canadianBond(new Date(21, Month.February, 2017), new Date(21, Month.February, 2022),
                    new Date(21, Month.August, 2017), 0.0338)
        };
        final BondHelper[] helpers = new BondHelper[bonds.length];
        for ( int i = 0; i < bonds.length; i++ ) {
            helpers[i] = new BondHelper(new Handle<Quote>(new SimpleQuote(quotes[i])), bonds[i]);
        }

        // method1 with the usual extrapolation; method2 is flat before the first and after the last bond maturity
        final NelsonSiegelFitting method1 = new NelsonSiegelFitting();
        final NelsonSiegelFitting method2 = new NelsonSiegelFitting(new Array(0), new Array(0),
                dc.yearFraction(asof, helpers[0].bond().maturityDate()),
                dc.yearFraction(asof, helpers[3].bond().maturityDate()), new NoConstraint());

        // a guess that leads to a "bad" calibration of method1
        final Array guess = new Array(new double[] { 0.0317, 5.0, -3.6796, 24.1703 });
        final FittedBondDiscountCurve curve1 =
                new FittedBondDiscountCurve(asof, helpers, dc, method1, 1E-10, 10000, guess);
        final FittedBondDiscountCurve curve2 =
                new FittedBondDiscountCurve(asof, helpers, dc, method2, 1E-10, 10000, guess);
        curve1.enableExtrapolation();
        curve2.enableExtrapolation();

        final double[] modelPrices1 = cleanPrices(bonds, curve1);
        final double[] modelPrices2 = cleanPrices(bonds, curve2);
        assertEquals(EndCriteria.Type.MaxIterations, curve1.fitResults().errorCode());
        // C++ has no such check, because there this code depends on the options of the compiler
        assertEquals(EndCriteria.Type.MaxIterations, curve2.fitResults().errorCode());
        // the fits are of a similar quality
        assertEquals(Math.sqrt(curve1.fitResults().minimumCostValue()),
                Math.sqrt(curve2.fitResults().minimumCostValue()), 1.0e-3);

        // the yields of the bonds are close for both, while the yields of curve1 are far above 100%
        for ( int i = 0; i < helpers.length; i++ ) {
            final double t = curve1.timeFromReference(helpers[i].bond().maturityDate());
            assertTrue("Expecting huge yield; the test premise might be outdated", zeroRate(curve1, t) >= 1.0);
            // C++ allows 1 percent
            assertClose(modelYield(bonds[i], modelPrices2[i]), zeroRate(curve2, t), 0.01);
        }

        // resetting the guess changes the calibration
        curve1.resetGuess(new Array(new double[] { 0.02, 0.0, 0.0, 0.0 }));
        assertEquals(EndCriteria.Type.StationaryPoint, curve1.fitResults().errorCode());
        for ( int i = 0; i < helpers.length; i++ ) {
            final double t = curve1.timeFromReference(helpers[i].bond().maturityDate());
            // C++ allows 6 percent: somewhat better, within a dozen bps
            assertClose(modelYield(bonds[i], modelPrices1[i]), zeroRate(curve1, t), 0.06);
        }
    }

    private static Bond canadianBond(final Date start, final Date end, final Date first, final double coupon) {
        final Schedule schedule = new Schedule(start, end, new Period(6, TimeUnit.Months), new Canada(),
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Forward, false,
                first, new Date());
        return new FixedRateBond(2, 100.0, schedule, new double[] { coupon },
                new ActualActual(ActualActual.Convention.ISDA));
    }

    private static double[] cleanPrices(final Bond[] bonds, final YieldTermStructure curve) {
        final DiscountingBondEngine engine = new DiscountingBondEngine(new Handle<>(curve));
        final double[] prices = new double[bonds.length];
        for ( int i = 0; i < bonds.length; i++ ) {
            bonds[i].setPricingEngine(engine);
            prices[i] = bonds[i].cleanPrice();
        }
        return prices;
    }

    private static double modelYield(final Bond bond, final double cleanPrice) {
        return BondFunctions.yield(bond, new Price(cleanPrice, Price.Type.Clean), new Actual365Fixed(),
                Compounding.Continuous, Frequency.NoFrequency);
    }

    private static double zeroRate(final YieldTermStructure curve, final double t) {
        return curve.zeroRate(t, Compounding.Continuous, Frequency.Annual, false).rate();
    }

    /** As C++ {@code QL_CHECK_CLOSE}: relative to both values. */
    private static void assertClose(final double x, final double y, final double tolerance) {
        assertEquals(x, y, tolerance * Math.min(Math.abs(x), Math.abs(y)));
    }

    /**
     * Faithful port of {@code test-suite/fittedbonddiscountcurve.cpp:224}
     * {@code BOOST_AUTO_TEST_CASE(testRequiredGuess)}. Builds 4
     * {@link BondHelper}s and a {@link NelsonSiegelFitting} with an L2 penalty
     * but no guess; the curve must reject {@code discount(3.0)} with the
     * message "L2 penalty requires a guess".
     */
    @Test
    public void testRequiredGuess() {
        final Date today = new Settings().evaluationDate().clone();
        final Target cal = new Target();
        final ZeroCouponBond bond1 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(1, TimeUnit.Years)));
        final ZeroCouponBond bond2 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(2, TimeUnit.Years)));
        final ZeroCouponBond bond3 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(5, TimeUnit.Years)));
        final ZeroCouponBond bond4 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(10, TimeUnit.Years)));

        final BondHelper[] helpers = new BondHelper[4];
        helpers[0] = new BondHelper(new Handle< Quote >(new SimpleQuote(99.0)), bond1);
        helpers[1] = new BondHelper(new Handle< Quote >(new SimpleQuote(98.0)), bond2);
        helpers[2] = new BondHelper(new Handle< Quote >(new SimpleQuote(95.0)), bond3);
        helpers[3] = new BondHelper(new Handle< Quote >(new SimpleQuote(90.0)), bond4);

        final Array weights = new Array(0);
        final OptimizationMethod optimizer = null;
        final Array l2 = new Array(new double[] { 0.25, 0.25, 0.25, 0.25 });
        final NelsonSiegelFitting fittingMethod = new NelsonSiegelFitting(weights, optimizer, l2);

        final double accuracy = 1e-10;
        final int maxIterations = 10000;
        final FittedBondDiscountCurve curve = new FittedBondDiscountCurve(0, cal, helpers, new Actual365Fixed(),
                fittingMethod, accuracy, maxIterations);

        try {
            curve.discount(3.0);
            fail("Expected exception 'L2 penalty requires a guess'");
        } catch ( final RuntimeException expected ) {
            assertTrue("Exception message should mention L2 penalty: " + expected.getMessage(),
                    expected.getMessage() != null && expected.getMessage().contains("L2 penalty requires a guess"));
        }
    }

    /**
     * Faithful port of {@code test-suite/fittedbonddiscountcurve.cpp:254}
     * {@code BOOST_AUTO_TEST_CASE(testGuessSize)}. A guess of size 3 is too
     * small for a 4-parameter {@link NelsonSiegelFitting}; must fail with
     * message "wrong size for guess".
     */
    @Test
    public void testGuessSize() {
        final Date today = new Settings().evaluationDate().clone();
        final Target cal = new Target();
        final ZeroCouponBond bond1 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(1, TimeUnit.Years)));
        final ZeroCouponBond bond2 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(2, TimeUnit.Years)));
        final ZeroCouponBond bond3 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(5, TimeUnit.Years)));
        final ZeroCouponBond bond4 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(10, TimeUnit.Years)));

        final BondHelper[] helpers = new BondHelper[4];
        helpers[0] = new BondHelper(new Handle< Quote >(new SimpleQuote(99.0)), bond1);
        helpers[1] = new BondHelper(new Handle< Quote >(new SimpleQuote(98.0)), bond2);
        helpers[2] = new BondHelper(new Handle< Quote >(new SimpleQuote(95.0)), bond3);
        helpers[3] = new BondHelper(new Handle< Quote >(new SimpleQuote(90.0)), bond4);

        final NelsonSiegelFitting fittingMethod = new NelsonSiegelFitting();
        final double accuracy = 1e-10;
        final int maxIterations = 10000;
        final Array guess = new Array(new double[] { 0.01, 0.0, 0.0 }); // too few

        final FittedBondDiscountCurve curve = new FittedBondDiscountCurve(0, cal, helpers, new Actual365Fixed(),
                fittingMethod, accuracy, maxIterations, guess);

        try {
            curve.discount(3.0);
            fail("Expected exception 'wrong size for guess'");
        } catch ( final RuntimeException expected ) {
            assertTrue("Exception message should mention guess size: " + expected.getMessage(),
                    expected.getMessage() != null && expected.getMessage().contains("wrong size for guess"));
        }
    }

    /**
     * Faithful port of {@code test-suite/fittedbonddiscountcurve.cpp:285}
     * {@code BOOST_AUTO_TEST_CASE(testConstraint)}. Defines an in-place
     * {@code FlatZero} fitting method (1 parameter, discount = exp(-r*t)) and
     * fits it against 2 premium-priced zero-coupon bonds (expected to land at
     * a negative rate without constraint, positive with
     * {@link PositiveConstraint}).
     */
    @Test
    public void testConstraint() {
        final Date today = new Settings().evaluationDate().clone();
        final Target cal = new Target();
        final ZeroCouponBond bond1 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(1, TimeUnit.Years)));
        final ZeroCouponBond bond2 = new ZeroCouponBond(3, cal, 100.0, today.add(new Period(2, TimeUnit.Years)));

        final BondHelper[] helpers = new BondHelper[] {
                new BondHelper(new Handle< Quote >(new SimpleQuote(101.0)), bond1),
                new BondHelper(new Handle< Quote >(new SimpleQuote(102.0)), bond2),
        };

        final double accuracy = 1e-10;
        final int maxIterations = 10000;
        final Array guess = new Array(new double[] { 0.01 }); // positive feasible-region start

        final FlatZero unconstrainedMethod = new FlatZero(new NoConstraint());
        final FittedBondDiscountCurve unconstrainedCurve = new FittedBondDiscountCurve(0, cal, helpers,
                new Actual365Fixed(), unconstrainedMethod, accuracy, maxIterations, guess);
        assertTrue("Unconstrained fit should produce a negative zero rate (premium-priced bonds)",
                unconstrainedCurve.fitResults().solution().get(0) < 0.0);

        final FlatZero positiveMethod = new FlatZero(new PositiveConstraint());
        final FittedBondDiscountCurve positiveCurve = new FittedBondDiscountCurve(0, cal, helpers,
                new Actual365Fixed(), positiveMethod, accuracy, maxIterations, guess);
        assertTrue("PositiveConstraint must force the zero rate to be positive",
                positiveCurve.fitResults().solution().get(0) > 0.0);
    }

    /**
     * Local 1-parameter fitting method: discount = exp(-r*t). Used by
     * {@link #testConstraint} to demonstrate the optimizer's respect for a
     * user-supplied {@link Constraint}.
     */
    private static final class FlatZero extends FittingMethod {
        FlatZero(final Constraint constraint) {
            super(true, /* weights=*/ new Array(0), /* optimizer=*/ null, /* l2=*/ new Array(0), 0.0, Double.MAX_VALUE,
                    constraint);
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        protected double discountFunction(final Array x, final double t) {
            final double zeroRate = x.get(0);
            return Math.exp(-zeroRate * t);
        }

        @Override
        public FittingMethod clone() {
            return new FlatZero(constraint());
        }
    }
}
