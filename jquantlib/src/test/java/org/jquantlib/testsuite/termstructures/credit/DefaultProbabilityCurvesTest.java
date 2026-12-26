/*
 Copyright (C) 2026 JQuantLib migration contributors.
 Java port of QuantLib v1.42.1 test-suite/defaultprobabilitycurves.cpp.
 Phase 3a L2 + Phase 3b Track B re-enable.
*/
package org.jquantlib.testsuite.termstructures.credit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.Protection;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.credit.UpfrontCdsHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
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
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Java port of QuantLib v1.44.1 {@code test-suite/defaultprobabilitycurves.cpp}
 * {@code BOOST_AUTO_TEST_SUITE(DefaultProbabilityCurveTests)}.
 *
 * <p>Per binding rigor directive 2026-05-08: every {@code BOOST_AUTO_TEST_CASE}
 * is mapped to a faithful Java {@code @Test}.
 */
public class DefaultProbabilityCurvesTest {

    public DefaultProbabilityCurvesTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    //
    // testDefaultProbability — CDS-free
    //

    /**
     * Java port of {@code BOOST_AUTO_TEST_CASE(testDefaultProbability)}.
     */
    @Test
    public void testDefaultProbability() {
        final double hazardRate = 0.0100;
        final Handle<Quote> hazardRateQuote = new Handle<Quote>(new SimpleQuote(hazardRate));
        final DayCounter dayCounter = new Actual360();
        final Calendar calendar = new Target();
        final int n = 20;
        final double tolerance = 1.0e-10;

        final Date today = new Settings().evaluationDate().clone();
        Date startDate = today;
        Date endDate = startDate;

        final FlatHazardRate flatHazardRate = new FlatHazardRate(startDate, hazardRateQuote, dayCounter);

        for (int i = 0; i < n; ++i) {
            startDate = endDate;
            endDate = calendar.advance(endDate, new Period(1, TimeUnit.Years));

            final double pStart = flatHazardRate.defaultProbability(startDate);
            final double pEnd = flatHazardRate.defaultProbability(endDate);
            final double pBetweenComputed = flatHazardRate.defaultProbability(startDate, endDate);
            final double pBetween = pEnd - pStart;
            assertEquals("p(d1,d2) at iteration " + i,
                    pBetween, pBetweenComputed, tolerance);

            final double t2 = dayCounter.yearFraction(today, endDate);
            final double timeProbability = flatHazardRate.defaultProbability(t2);
            final double dateProbability = flatHazardRate.defaultProbability(endDate);
            assertEquals("single-time probability vs single-date probability " + i,
                    dateProbability, timeProbability, tolerance);

            final double t1 = dayCounter.yearFraction(today, startDate);
            final double timeProbability2 = flatHazardRate.defaultProbability(t1, t2);
            final double dateProbability2 = flatHazardRate.defaultProbability(startDate, endDate);
            assertEquals("double-time probability vs double-date probability " + i,
                    dateProbability2, timeProbability2, tolerance);
        }
    }

    /**
     * Java port of {@code BOOST_AUTO_TEST_CASE(testFlatHazardRate)}.
     */
    @Test
    public void testFlatHazardRate() {
        final double hazardRate = 0.0100;
        final Handle<Quote> hazardRateQuote = new Handle<Quote>(new SimpleQuote(hazardRate));
        final DayCounter dayCounter = new Actual360();
        final Calendar calendar = new Target();
        final int n = 20;
        final double tolerance = 1.0e-10;

        final Date today = new Settings().evaluationDate().clone();
        Date startDate = today;
        Date endDate = startDate;

        final FlatHazardRate flatHazardRate = new FlatHazardRate(today, hazardRateQuote, dayCounter);

        for (int i = 0; i < n; ++i) {
            endDate = calendar.advance(endDate, new Period(1, TimeUnit.Years));
            final double t = dayCounter.yearFraction(startDate, endDate);
            final double probability = 1.0 - Math.exp(-hazardRate * t);
            final double computedProbability = flatHazardRate.defaultProbability(t);
            assertEquals("Failed to reproduce probability for flat hazard rate at year " + (i + 1),
                    probability, computedProbability, tolerance);
        }
    }

    //
    // CDS-spread bootstrap consistency — Phase 3b Track B
    //

    /**
     * Equivalent of C++ {@code testBootstrapFromSpread<T,I>} where
     * {@code (T, I)} parameterise the curve flavor and interpolator.
     *
     * <p>Builds a {@link PiecewiseDefaultCurve} from a few CDS spread quotes,
     * then re-prices each generating CDS via {@link MidPointCdsEngine} on the
     * resulting curve and verifies the recovered fair spread equals the input.
     */
    private static <I extends org.jquantlib.math.interpolations.Interpolation.Interpolator>
    void testBootstrapFromSpread(final PiecewiseDefaultCurve.Flavor flavor,
                                 final Class<I> interpClass) {
        checkInputSpreads(fairSpreads(flavor, interpClass, false));
    }

    private static final double[] SPREADS = {0.005, 0.006, 0.007, 0.009};
    private static final int[] TENORS = {1, 2, 3, 5};

    private static void checkInputSpreads(final double[] rates) {
        for (int i = 0; i < TENORS.length; ++i) {
            assertEquals("Failed to reproduce fair spread for " + TENORS[i] + "Y CDS",
                    SPREADS[i], rates[i], 1.0e-6);
        }
    }

    private static <I extends org.jquantlib.math.interpolations.Interpolation.Interpolator>
    double[] fairSpreads(final PiecewiseDefaultCurve.Flavor flavor, final Class<I> interpClass,
                         final boolean fromProtectionStart) {
        final Calendar calendar = new Target();
        final Date today = new Settings().evaluationDate().clone();
        final int settlementDays = 1;
        final double[] rates = new double[TENORS.length];
        final Frequency frequency = Frequency.Quarterly;
        final BusinessDayConvention convention = BusinessDayConvention.Following;
        final DateGeneration.Rule rule = DateGeneration.Rule.TwentiethIMM;
        final DayCounter dayCounter = new Thirty360(Thirty360.Convention.BondBasis);
        final double recoveryRate = 0.4;

        final Handle<YieldTermStructure> discountCurve =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.06, new Actual360()));

        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        for (int i = 0; i < TENORS.length; ++i) {
            helpers.add(new SpreadCdsHelper(
                    SPREADS[i], new Period(TENORS[i], TimeUnit.Years),
                    settlementDays, calendar, frequency, convention, rule,
                    dayCounter, recoveryRate, discountCurve));
        }

        final PiecewiseDefaultCurve<I> piecewiseCurve = new PiecewiseDefaultCurve<I>(
                flavor, interpClass, today, helpers,
                new Thirty360(Thirty360.Convention.BondBasis));
        final Handle<DefaultProbabilityTermStructure> probabilityHandle =
                new Handle<DefaultProbabilityTermStructure>(piecewiseCurve);

        final double notional = 1.0;

        final Settings s = new Settings();
        final Boolean prevIncludeTodaysCashFlows = s.includeTodaysCashFlows();
        s.setIncludeTodaysCashFlows(true);
        try {
            for (int i = 0; i < TENORS.length; ++i) {
                final Date protectionStart = today.add(settlementDays);
                final Date startDate = calendar.adjust(protectionStart, convention);
                final Date anchor = fromProtectionStart ? protectionStart : today;
                final Date endDate = anchor.add(new Period(TENORS[i], TimeUnit.Years));

                final Schedule schedule = new Schedule(
                        startDate, endDate, new Period(frequency), calendar,
                        convention, BusinessDayConvention.Unadjusted,
                        rule, false);

                final CreditDefaultSwap cds = new CreditDefaultSwap(
                        Protection.Side.Buyer, notional, SPREADS[i],
                        schedule, convention, dayCounter,
                        true, true, protectionStart);
                cds.setPricingEngine(new MidPointCdsEngine(
                        probabilityHandle, recoveryRate, discountCurve));

                rates[i] = cds.fairSpread();
            }
            return rates;
        } finally {
            s.setIncludeTodaysCashFlows(prevIncludeTodaysCashFlows);
        }
    }

    /** Equivalent of C++ {@code testBootstrapFromUpfront<T,I>}: the same with upfront quotes and the CDS date rule. */
    private static <I extends org.jquantlib.math.interpolations.Interpolation.Interpolator>
    void testBootstrapFromUpfront(final PiecewiseDefaultCurve.Flavor flavor,
                                  final Class<I> interpClass) {
        final Calendar calendar = new Target();
        final Date today = new Settings().evaluationDate().clone();

        final int settlementDays = 1;
        final double[] quote = {0.01, 0.02, 0.04, 0.06};
        final int[] n = {2, 3, 5, 7};

        final double fixedRate = 0.05;
        final Frequency frequency = Frequency.Quarterly;
        final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
        final DateGeneration.Rule rule = DateGeneration.Rule.CDS;
        final DayCounter dayCounter = new Actual360();
        final double recoveryRate = 0.4;
        final int upfrontSettlementDays = 3;

        final Handle<YieldTermStructure> discountCurve =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.06, new Actual360()));

        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        for (int i = 0; i < n.length; ++i) {
            helpers.add(new UpfrontCdsHelper(
                    quote[i], fixedRate, new Period(n[i], TimeUnit.Years),
                    settlementDays, calendar, frequency, convention, rule,
                    dayCounter, recoveryRate, discountCurve,
                    upfrontSettlementDays, true, true, null,
                    new Actual360(true), true,
                    CreditDefaultSwap.PricingModel.Midpoint));
        }

        final Handle<DefaultProbabilityTermStructure> piecewiseCurve =
                new Handle<DefaultProbabilityTermStructure>(new PiecewiseDefaultCurve<I>(
                        flavor, interpClass, today, helpers,
                        new Thirty360(Thirty360.Convention.BondBasis)));

        final double notional = 1.0;
        final double tolerance = 1.0e-6;

        final Settings s = new Settings();
        final Boolean prevIncludeTodaysCashFlows = s.includeTodaysCashFlows();
        // ensure apple-to-apple comparison
        s.setIncludeTodaysCashFlows(true);
        try {
            for (int i = 0; i < n.length; ++i) {
                final Date protectionStart = today.add(settlementDays);
                final Date startDate = protectionStart;
                final Date endDate = CreditDefaultSwap.cdsMaturity(today, new Period(n[i], TimeUnit.Years), rule);
                final Date upfrontDate = calendar.advance(today, upfrontSettlementDays, TimeUnit.Days, convention,
                        false);

                final Schedule schedule = new Schedule(
                        startDate, endDate, new Period(frequency), calendar,
                        convention, BusinessDayConvention.Unadjusted, rule, false);

                final CreditDefaultSwap cds = new CreditDefaultSwap(
                        Protection.Side.Buyer, notional, quote[i], fixedRate,
                        schedule, convention, dayCounter, true, true,
                        protectionStart, upfrontDate, null, new Actual360(true),
                        true, null, 3);
                cds.setPricingEngine(new MidPointCdsEngine(
                        piecewiseCurve, recoveryRate, discountCurve, true));

                final double inputUpfront = quote[i];
                final double computedUpfront = cds.fairUpfront();
                if (!(Math.abs(inputUpfront - computedUpfront) <= tolerance)) {
                    fail("Failed to reproduce fair upfront for " + n[i]
                            + "Y CDS on " + today + "\n  computed=" + computedUpfront
                            + "\n  input=" + inputUpfront);
                }
            }
        } finally {
            s.setIncludeTodaysCashFlows(prevIncludeTodaysCashFlows);
        }
    }

    @Test
    public void testQuarterlyRollDates() {
        final ReferenceReader refs = ReferenceReader.load("termstructures/credit/cds_roll_dates");
        assertEquals(24, refs.caseNames().size());
        final ReferenceCheck check = new ReferenceCheck();
        try (SavedSettings ignored = new SavedSettings()) {
            for (final String serial : refs.caseNames()) {
                new Settings().setEvaluationDate(new Date(Long.parseLong(serial)));
                final JSONObject cpp = (JSONObject) refs.getCase(serial).expectedRaw();
                checkRoll(check, cpp, "flatHazard", PiecewiseDefaultCurve.Flavor.HAZARD_RATE, BackwardFlat.class);
                checkRoll(check, cpp, "flatDensity", PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY, BackwardFlat.class);
                checkRoll(check, cpp, "linearDensity", PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY, Linear.class);
                checkRoll(check, cpp, "logLinearSurvival", PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY,
                        LogLinear.class);
            }
        }
        check.assertNoDifference();
    }

    private static <I extends org.jquantlib.math.interpolations.Interpolation.Interpolator>
    void checkRoll(final ReferenceCheck check, final JSONObject cpp, final String name,
                   final PiecewiseDefaultCurve.Flavor flavor, final Class<I> interpClass) {
        // v1.44.1 defaultprobabilitycurves.cpp:205 counts from today. In
        // defaultprobabilityhelpers.cpp:92-93 the tenor starts one day later.
        final double[] original = fairSpreads(flavor, interpClass, false);
        final double[] matched = fairSpreads(flavor, interpClass, true);
        final double[] pairs = new double[2 * TENORS.length];
        for (int i = 0; i < TENORS.length; ++i) {
            pairs[2 * i] = original[i];
            pairs[2 * i + 1] = matched[i];
        }
        check.values(name + " on " + new Settings().evaluationDate(), cpp.getJSONArray(name), () -> pairs);
        checkInputSpreads(matched);
        testBootstrapFromUpfront(flavor, interpClass);
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testFlatHazardConsistency)}. */
    @Test
    public void testFlatHazardConsistency() {
        testBootstrapFromSpread(PiecewiseDefaultCurve.Flavor.HAZARD_RATE, BackwardFlat.class);
        testBootstrapFromUpfront(PiecewiseDefaultCurve.Flavor.HAZARD_RATE, BackwardFlat.class);
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testFlatDensityConsistency)}. */
    @Test
    public void testFlatDensityConsistency() {
        testBootstrapFromSpread(PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY, BackwardFlat.class);
        testBootstrapFromUpfront(PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY, BackwardFlat.class);
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testLinearDensityConsistency)}. */
    @Test
    public void testLinearDensityConsistency() {
        testBootstrapFromSpread(PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY, Linear.class);
        testBootstrapFromUpfront(PiecewiseDefaultCurve.Flavor.DEFAULT_DENSITY, Linear.class);
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testLogLinearSurvivalConsistency)}. */
    @Test
    public void testLogLinearSurvivalConsistency() {
        testBootstrapFromSpread(PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY, LogLinear.class);
        testBootstrapFromUpfront(PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY, LogLinear.class);
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testSingleInstrumentBootstrap)}. */
    @Test
    public void testSingleInstrumentBootstrap() {
        final Calendar calendar = new Target();
        final Date today = new Settings().evaluationDate().clone();
        final int settlementDays = 0;
        final double quote = 0.005;
        final Period tenor = new Period(2, TimeUnit.Years);
        final Frequency frequency = Frequency.Quarterly;
        final BusinessDayConvention convention = BusinessDayConvention.Following;
        final DateGeneration.Rule rule = DateGeneration.Rule.TwentiethIMM;
        final DayCounter dayCounter = new Thirty360(Thirty360.Convention.BondBasis);
        final double recoveryRate = 0.4;

        final Handle<YieldTermStructure> discountCurve =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.06, new Actual360()));

        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        helpers.add(new SpreadCdsHelper(
                quote, tenor, settlementDays, calendar, frequency, convention,
                rule, dayCounter, recoveryRate, discountCurve));

        final PiecewiseDefaultCurve<BackwardFlat> defaultCurve =
                new PiecewiseDefaultCurve<BackwardFlat>(
                        PiecewiseDefaultCurve.Flavor.HAZARD_RATE,
                        BackwardFlat.class,
                        today, helpers, dayCounter);
        // Force calculation; if the bootstrap throws, the test fails.
        assertTrue("bootstrap should produce a positive max date",
                defaultCurve.maxDate().gt(today));
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testUpfrontBootstrap)}.
     *
     *  <p>Verifies that {@link org.jquantlib.termstructures.credit.UpfrontCdsHelper}
     *  bootstraps an upfront-quoted curve while temporarily setting
     *  {@code includeTodaysCashFlows = true} and then restoring the prior value
     *  (here {@code false}). Without the flip the upfront cash flow on the
     *  evaluation date would be excluded from the implied quote.
     */
    @Test
    public void testUpfrontBootstrap() {
        final Settings s = new Settings();
        final Boolean prevIncludeTodaysCashFlows = s.includeTodaysCashFlows();
        try {
            s.setIncludeTodaysCashFlows(false);

            testBootstrapFromUpfront(PiecewiseDefaultCurve.Flavor.HAZARD_RATE, BackwardFlat.class);

            // Outer assertion: flag must be back to false (UpfrontCdsHelper
            // implied-quote must NOT have leaked the inner flip).
            assertEquals("includeTodaysCashFlows leaked", Boolean.FALSE, s.includeTodaysCashFlows());
        } finally {
            s.setIncludeTodaysCashFlows(prevIncludeTodaysCashFlows);
        }
    }

    /** Java port of {@code BOOST_AUTO_TEST_CASE(testIterativeBootstrapRetries)}.
     *
     *  <p>The C++ test exercises three flavours of {@code IterativeBootstrap}
     *  configuration on a 1-Apr-2020 distressed-CDS dataset:
     *  <ol>
     *    <li>default {@code IterativeBootstrap()} — must throw at the first
     *        alive instrument with a specific error-message prefix
     *        ({@code "1st iteration: failed at 1st alive instrument"});</li>
     *    <li>{@code IterativeBootstrap(..., maxAttempts=5, minFactor=1.0,
     *        maxFactor=10.0)} — must still throw, but at the third alive
     *        instrument;</li>
     *    <li>same as above + {@code dontThrow=true, dontThrowSteps=2} — must
     *        return a fallback curve without throwing.</li>
     *  </ol>
     */
    @Test
    public void testIterativeBootstrapRetries() {
        // C++: 1 Apr 2020 distressed-CDS scenario testing IterativeBootstrap
        // retry/fallback paths against an inverted CDS spread curve.
        final Date asof = new Date(1, Month.April, 2020);
        final Settings settings = new Settings();
        final Date prevEval = settings.evaluationDate().clone();
        try {
            settings.setEvaluationDate(asof);

            final Actual365Fixed tsDayCounter = new Actual365Fixed();

            // USD discount curve dates / DFs (FedFunds OIS) — verbatim from
            // C++ test-suite/defaultprobabilitycurves.cpp:412-469.
            final Date[] usdCurveDates = {
                new Date(1, Month.April, 2020),
                new Date(2, Month.April, 2020),
                new Date(14, Month.April, 2020),
                new Date(21, Month.April, 2020),
                new Date(28, Month.April, 2020),
                new Date(6, Month.May, 2020),
                new Date(5, Month.June, 2020),
                new Date(7, Month.July, 2020),
                new Date(5, Month.August, 2020),
                new Date(8, Month.September, 2020),
                new Date(7, Month.October, 2020),
                new Date(5, Month.November, 2020),
                new Date(7, Month.December, 2020),
                new Date(6, Month.January, 2021),
                new Date(5, Month.February, 2021),
                new Date(5, Month.March, 2021),
                new Date(7, Month.April, 2021),
                new Date(4, Month.April, 2022),
                new Date(3, Month.April, 2023),
                new Date(3, Month.April, 2024),
                new Date(3, Month.April, 2025),
                new Date(5, Month.April, 2027),
                new Date(3, Month.April, 2030),
                new Date(3, Month.April, 2035),
                new Date(3, Month.April, 2040),
                new Date(4, Month.April, 2050)
            };
            final double[] usdCurveDfs = {
                1.000000000, 0.999955835, 0.999931070, 0.999914629, 0.999902799,
                0.999887990, 0.999825782, 0.999764392, 0.999709076, 0.999647785,
                0.999594638, 0.999536198, 0.999483093, 0.999419291, 0.999379417,
                0.999324981, 0.999262356, 0.999575101, 0.996135441, 0.995228348,
                0.989366687, 0.979271200, 0.961150726, 0.926265361, 0.891640651,
                0.839314063
            };
            final Handle<YieldTermStructure> usdYts =
                    new Handle<YieldTermStructure>(
                            new InterpolatedDiscountCurve<LogLinear>(
                                    LogLinear.class, usdCurveDates,
                                    usdCurveDfs, tsDayCounter));

            // CDS spreads, 6M..5Y (LinkedHashMap to preserve order).
            final java.util.LinkedHashMap<Period, Double> cdsSpreads =
                    new java.util.LinkedHashMap<Period, Double>();
            cdsSpreads.put(new Period(6, TimeUnit.Months), 2.957980250);
            cdsSpreads.put(new Period(1, TimeUnit.Years),  3.076933100);
            cdsSpreads.put(new Period(2, TimeUnit.Years),  2.944524520);
            cdsSpreads.put(new Period(3, TimeUnit.Years),  2.844498960);
            cdsSpreads.put(new Period(4, TimeUnit.Years),  2.769234420);
            cdsSpreads.put(new Period(5, TimeUnit.Years),  2.713474100);
            final double recoveryRate = 0.035;

            // Conventions
            final int settlementDays = 1;
            final WeekendsOnly calendar = new WeekendsOnly();
            final Frequency frequency = Frequency.Quarterly;
            final BusinessDayConvention paymentConvention =
                    BusinessDayConvention.Following;
            final DateGeneration.Rule rule = DateGeneration.Rule.CDS2015;
            final Actual360 dayCounter = new Actual360();
            // Last-period day counter — wired through SpreadCdsHelper into the
            // generated CDS leg via FixedRateLeg.withLastPeriodDayCounter
            // (Phase 3d L0 A.2). Uses Actual360(true) ("Actual/360 (inc)")
            // matching C++ test exactly.
            final Actual360 lastPeriodDayCounter = new Actual360(true);

            final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
            for (final java.util.Map.Entry<Period, Double> e : cdsSpreads.entrySet()) {
                helpers.add(new SpreadCdsHelper(
                        e.getValue().doubleValue(), e.getKey(),
                        settlementDays, calendar, frequency,
                        paymentConvention, rule, dayCounter,
                        recoveryRate, usdYts, true, true,
                        null, lastPeriodDayCounter, true,
                        CreditDefaultSwap.PricingModel.Midpoint));
            }

            // Curve with default IterativeBootstrap — must throw at 1st alive
            // helper with the standard message.
            final PiecewiseDefaultCurve<LogLinear> dpts1 =
                    new PiecewiseDefaultCurve<LogLinear>(
                            PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY,
                            LogLinear.class, asof, helpers, tsDayCounter);
            final Date testDate = new Date(21, Month.December, 2020);
            try {
                dpts1.survivalProbability(testDate, true);
                fail("Expected default-IterativeBootstrap to throw");
            } catch (final RuntimeException e) {
                assertTrue(
                    "expected '1st iteration: failed at 1st alive instrument' but got: " +
                            e.getMessage(),
                    e.getMessage().contains(
                            "1st iteration: failed at 1st alive instrument"));
            }

            // Curve with IterativeBootstrap(maxAttempts=5, minFactor=1.0, maxFactor=10.0)
            // — still throws but later (3rd alive helper).
            final IterativeBootstrap cfg2 =
                    new IterativeBootstrap(Constants.NULL_REAL, Constants.NULL_REAL, Constants.NULL_REAL, 5, 1.0, 10.0, false, 10, 100);
            final PiecewiseDefaultCurve<LogLinear> dpts2 =
                    new PiecewiseDefaultCurve<LogLinear>(
                            PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY,
                            LogLinear.class, asof, helpers, tsDayCounter, cfg2);
            try {
                dpts2.survivalProbability(testDate, true);
                fail("Expected retry-bootstrap to throw at 3rd alive helper");
            } catch (final RuntimeException e) {
                assertTrue(
                    "expected '1st iteration: failed at 3rd alive instrument' but got: " +
                            e.getMessage(),
                    e.getMessage().contains(
                            "1st iteration: failed at 3rd alive instrument"));
            }

            // Curve with dontThrow=true — must produce a fallback curve and
            // return without throwing.
            final IterativeBootstrap cfg3 =
                    new IterativeBootstrap(Constants.NULL_REAL, Constants.NULL_REAL, Constants.NULL_REAL, 5, 1.0, 10.0, true, 2, 100);
            final PiecewiseDefaultCurve<LogLinear> dpts3 =
                    new PiecewiseDefaultCurve<LogLinear>(
                            PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY,
                            LogLinear.class, asof, helpers, tsDayCounter, cfg3);
            try {
                dpts3.survivalProbability(testDate, true);
                // No exception expected.
            } catch (final RuntimeException e) {
                fail("dontThrow=true should not throw, but got: " + e.getMessage());
            }
        } finally {
            settings.setEvaluationDate(prevEval);
        }
    }

    /** C++ QuantLib v1.44.1 {@code test-suite/defaultprobabilitycurves.cpp:533-583}. */
    @Test
    public void testJumps() {
        QL.info("Testing that credit-curve jumps behave like yield-curve jumps...");

        final Date savedEvaluationDate = new Settings().evaluationDate().clone();
        try {
            final Date today = new Date(15, Month.June, 2024);
            new Settings().setEvaluationDate(today);

            final Handle<Quote> q = new Handle<Quote>(new SimpleQuote(0.99));

            // a jump whose date is already in the past must be ignored
            checkJumps("past", 1.0, List.of(q), List.of(today.sub(30)), 1.0);
            // a jump on the reference date must be ignored
            checkJumps("reference date", 1.0, List.of(q), List.of(today), 1.0);
            // unsorted jump dates: the jump before t applies, the one after does not
            final Handle<Quote> a = new Handle<Quote>(new SimpleQuote(0.90));
            final Handle<Quote> b = new Handle<Quote>(new SimpleQuote(0.95));
            checkJumps("unsorted", 0.95, List.of(a, b), List.of(today.add(5 * 365), today.add(365)), 2.0);
            // a jump inside the interval still applies
            checkJumps("inside", 0.99, List.of(q), List.of(today.add(180)), 1.0);
        } finally {
            new Settings().setEvaluationDate(savedEvaluationDate);
        }
    }

    /**
     * The yield curve is the reference: with a flat rate the jump factor is {@code discount(t) / exp(-0.02 t)}, and
     * survival should match it.
     */
    private static void checkJumps(final String message, final double expected, final List<Handle<Quote>> jumps,
            final List<Date> jumpDates, final double t) {
        final Date today = new Settings().evaluationDate().clone();
        final Date[] dates = { today, today.add(10 * 365) };
        final double[] rates = { 0.02, 0.02 };
        final DayCounter dc = new Actual365Fixed();
        @SuppressWarnings("unchecked")
        final Handle<Quote>[] array = jumps.toArray(new Handle[0]);
        final double bare = Math.exp(-0.02 * t);
        final double y = new InterpolatedZeroCurve<>(Linear.class, dates, rates, dc, new Calendar(), array,
                jumpDates.toArray(new Date[0])).discount(t) / bare;
        final double c = new InterpolatedHazardRateCurve<>(Linear.class, dates, rates, dc, new Calendar(), jumps,
                jumpDates).survivalProbability(t) / bare;
        // 1e-10 percent in C++
        assertEquals(message, expected, y, 1.0e-12 * Math.min(y, expected));
        assertEquals(message, y, c, 1.0e-12 * Math.min(c, y));
    }
}
