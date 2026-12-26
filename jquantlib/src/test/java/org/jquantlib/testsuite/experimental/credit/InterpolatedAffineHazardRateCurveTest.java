/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.credit;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.credit.InterpolatedAffineHazardRateCurve;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Phase 4m.6 tests for {@link InterpolatedAffineHazardRateCurve}.
 *
 * <p>Cross-validation: deterministic-component-only checks (single-pillar,
 * flat hazard rate) plus continuity at the reference date. Reference:
 * QuantLib v1.42.1
 * {@code ql/experimental/credit/interpolatedaffinehazardratecurve.hpp}. The models here violate the Feller condition,
 * so they are built without that constraint.
 */
public class InterpolatedAffineHazardRateCurveTest {

    private static void curve(final Date... dates) {
        new InterpolatedAffineHazardRateCurve<>(BackwardFlat.class, dates, new double[] {0.01, 0.02, 0.03},
                new Actual365Fixed(), new CoxIngersollRoss(0.02, 0.03, 0.4, 0.1));
    }

    /** Reference: {@code migration-harness/cpp/probes/experimental/credit/affine_hazard_rate_curve_probe.cpp}. */
    @Test
    public void probabilitiesOfCpp() {
        final ReferenceReader reference = ReferenceReader.load("experimental/credit/affine_hazard_rate_curve");
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        final Date[] dates = {today, today.add(365), today.add(730), today.add(1825)};
        final CoxIngersollRoss model = new CoxIngersollRoss(0.02, 0.03, 0.4, 0.1);
        final var curve = new InterpolatedAffineHazardRateCurve<>(BackwardFlat.class, dates,
                new double[] {0.01, 0.02, 0.03, 0.04}, new Actual365Fixed(), model);
        final JSONObject expected = (JSONObject) reference.getCase("curve").expectedRaw();
        final double[] times = {0.0, 0.5, 1.0, 1.75, 4.0, 5.0, 7.5};
        check.values("survival", expected.get("survival"),
                () -> Arrays.stream(times).map(t -> curve.survivalProbability(t, true)).toArray());
        check.values("density", expected.get("density"),
                () -> Arrays.stream(times).map(t -> curve.defaultDensity(t, true)).toArray());
        check.values("hazard", expected.get("hazard"),
                () -> Arrays.stream(times).map(t -> curve.hazardRate(t, true)).toArray());
        int i = 0;
        for (final double t : times) {
            for (final double u : new double[] {0.0, 1.0, 1.75, 6.0}) {
                final Object value = expected.getJSONArray("conditional").get(i++);
                final String what = "from " + t + " to " + u;
                if (value instanceof String) {
                    check.error(what, value, () -> curve.conditionalSurvivalProbability(t, u, 0.03, true));
                } else {
                    check.value(what, value, () -> curve.conditionalSurvivalProbability(t, u, 0.03, true));
                }
            }
        }
        check.error("dates in the wrong order", reference.getCase("dates in the wrong order").expectedRaw(),
                () -> curve.conditionalSurvivalProbability(dates[2], dates[1], 0.03, false));
        check.error("after the last date", reference.getCase("after the last date").expectedRaw(),
                () -> curve.conditionalSurvivalProbability(1.0, 5.5, 0.03, false));
        check.error("more rates than dates", reference.getCase("more rates than dates").expectedRaw(),
                () -> curve(today, today.add(365)));
        check.error("nodes in the wrong order", reference.getCase("nodes in the wrong order").expectedRaw(),
                () -> curve(today, today.add(365), today.add(300)));
        check.same("calendar is empty", reference.getCase("calendar is empty").expectedRaw(),
                () -> curve.calendar().empty());
        check.error("one date for a linear curve", reference.getCase("one date for a linear curve").expectedRaw(),
                () -> new InterpolatedAffineHazardRateCurve<>(Linear.class, new Date[] {today},
                        new double[] {0.01, 0.02}, new Actual365Fixed(), model));
        final Date[] sameTime = {new Date(30, Month.January, 2015), new Date(30, Month.January, 2016),
                new Date(31, Month.January, 2016)};
        check.error("nodes with the same time", reference.getCase("nodes with the same time").expectedRaw(),
                () -> new InterpolatedAffineHazardRateCurve<>(BackwardFlat.class, sameTime,
                        new double[] {0.01, 0.02, 0.03}, new Thirty360(Thirty360.Convention.BondBasis),
                        model));
        check.assertNoDifference();
    }

    @Test
    public void constructionAndInspectors() {
        final Date today = new Date(15, Month.January, 2026);
        final Date[] dates = {
                today,
                today.add(new Period(1, TimeUnit.Years)),
                today.add(new Period(2, TimeUnit.Years)),
                today.add(new Period(5, TimeUnit.Years))
        };
        final double[] hazardRates = { 0.01, 0.02, 0.03, 0.04 };
        // CIR with very small initial rate so the affine bond contribution
        // doesn't dominate the deterministic part.
        final CoxIngersollRoss model = new CoxIngersollRoss(0.001, 0.001, 0.1, 0.05, false);
        final var curve = new InterpolatedAffineHazardRateCurve<BackwardFlat>(BackwardFlat.class, dates, hazardRates,
                        new Actual365Fixed(), model);

        // Reference date is dates[0]
        assertEquals(today, curve.referenceDate());
        // maxDate is dates[N-1]
        assertEquals(dates[dates.length - 1], curve.maxDate());
        // dates / data inspectors
        assertEquals(4, curve.dates().length);
        assertEquals(4, curve.data().length);
        assertEquals(0.04, curve.hazardRates()[3], 0.0);
        assertNotNull(curve.interpolator());
        assertNotNull(curve.interpolation());
        assertEquals(BackwardFlat.class, curve.interpolatorClass());
        assertEquals(4, curve.nodes().size());
    }

    @Test
    public void rejectsMismatchedSizes() {
        final Date today = new Date(15, Month.January, 2026);
        final Date[] dates = { today, today.add(new Period(1, TimeUnit.Years)) };
        final double[] hazardRates = { 0.01, 0.02, 0.03 };  // mismatch
        final CoxIngersollRoss model = new CoxIngersollRoss(0.001, 0.001, 0.1, 0.05, false);
        try {
            new InterpolatedAffineHazardRateCurve<>(BackwardFlat.class, dates, hazardRates,
                    new Actual365Fixed(), model);
            fail("expected mismatch exception");
        } catch (final Exception e) {
            // expected
        }
    }

    @Test
    public void survivalProbabilityAtReferenceDateIsAffineModelDiscount() {
        // At t=0 the deterministic contribution is exp(0) = 1, so the survival
        // probability is exactly the affine model's discountBond(0,0,initValHR),
        // which is 1 (model discount at t=T=0).
        final Date today = new Date(15, Month.January, 2026);
        final Date[] dates = {
                today,
                today.add(new Period(1, TimeUnit.Years)),
                today.add(new Period(2, TimeUnit.Years))
        };
        final double[] hazardRates = { 0.01, 0.02, 0.03 };
        final CoxIngersollRoss model = new CoxIngersollRoss(0.01, 0.01, 0.1, 0.05, false);
        final var curve = new InterpolatedAffineHazardRateCurve<BackwardFlat>(BackwardFlat.class, dates, hazardRates,
                        new Actual365Fixed(), model);
        // survivalProbability(today) should be model.discountBond(0,0,...) = 1
        assertEquals(1.0, curve.survivalProbability(today), 1.0e-12);
    }

    @Test
    public void survivalProbabilityIsMonotonicallyDecreasing() {
        final Date today = new Date(15, Month.January, 2026);
        final Date[] dates = {
                today,
                today.add(new Period(1, TimeUnit.Years)),
                today.add(new Period(3, TimeUnit.Years)),
                today.add(new Period(5, TimeUnit.Years))
        };
        final double[] hazardRates = { 0.01, 0.02, 0.03, 0.04 };
        final CoxIngersollRoss model = new CoxIngersollRoss(0.001, 0.001, 0.1, 0.05, false);
        final var curve = new InterpolatedAffineHazardRateCurve<BackwardFlat>(BackwardFlat.class, dates, hazardRates,
                        new Actual365Fixed(), model);

        double prev = 1.0;
        for (int yr = 0; yr <= 5; ++yr) {
            final Date d = today.add(new Period(yr, TimeUnit.Years));
            final double s = curve.survivalProbability(d);
            assertTrue("survival not monotone at year=" + yr + " (prev=" + prev + ", s=" + s + ")",
                    s <= prev + 1.0e-12);
            assertTrue("survival negative or > 1 at year=" + yr + ": " + s,
                    s >= 0.0 && s <= 1.0);
            prev = s;
        }
    }

    @Test
    public void hazardRateAtReferenceDateMatchesFirstPillar() {
        // BackwardFlat at the reference date returns the first hazard rate.
        final Date today = new Date(15, Month.January, 2026);
        final Date[] dates = {
                today,
                today.add(new Period(1, TimeUnit.Years)),
                today.add(new Period(2, TimeUnit.Years))
        };
        final double[] hazardRates = { 0.01, 0.02, 0.03 };
        final CoxIngersollRoss model = new CoxIngersollRoss(0.001, 0.001, 0.1, 0.05, false);
        final var curve = new InterpolatedAffineHazardRateCurve<BackwardFlat>(BackwardFlat.class, dates, hazardRates,
                        new Actual365Fixed(), model);
        // At time 0, BackwardFlat returns the first y value
        assertTight(0.01, curve.hazardRate(today, true), 1.0e-12);
    }
}
