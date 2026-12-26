/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.capfloor.gaussian1d;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.capfloor.gaussian1d.Gaussian1dCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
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
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link Gaussian1dCapFloorEngine} with a {@link Gsr} model against the probes
 * {@code gaussian1d_capfloor_engine_probe.cpp} and {@code gaussian1d_collar_probe.cpp} in
 * {@code migration-harness/cpp/probes/pricingengines/capfloor}.
 */
public class Gaussian1dCapFloorEngineTest {

    private static final Date EVAL = new Date(15, Month.January, 2026);
    private static final Calendar CALENDAR = new Target();

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(EVAL);
        curve = new Handle<>(new FlatForward(EVAL, 0.03, new Actual365Fixed()));
    }

    @After
    public void restoreGlobalState() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void testCapsAndFloorsMatchCpp() {
        final Gsr gsr = new Gsr(curve, volatilityDates(), new double[] { 0.01, 0.012, 0.014, 0.016 }, 0.01);
        final Euribor3M index = new Euribor3M(curve);
        final Date start = CALENDAR.advance(EVAL, new Period(3, TimeUnit.Months));
        final ReferenceReader reference = ReferenceReader.load("pricingengines/capfloor/gaussian1d_capfloor_engine");
        assertEquals(54, reference.caseNames().size());
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final Date end = CALENDAR.advance(start, years(in.getInt("tenor_years")));
            final Leg leg = new IborLeg(schedule(start, end, 3), index).withNotionals(100.0)
                    .withPaymentAdjustment(index.businessDayConvention()).Leg();
            final CapFloor option = new CapFloor(CapFloor.Type.valueOf(in.getString("type")), leg,
                    List.of(in.getDouble("strike")));
            option.setPricingEngine(new Gaussian1dCapFloorEngine(gsr, in.getInt("integration_points"),
                    in.getDouble("stddevs"), in.getBoolean("extrapolate_payoff"),
                    in.getBoolean("flat_payoff_extrapolation"), new Handle<>()));
            final double expected = ((JSONObject) reference.getCase(name).expectedRaw()).getDouble("npv");
            // C++ extrapolated cap NPVs move by 1.553e-11 relative across Linux and macOS.
            final boolean sensitive = in.getString("type").equals("Cap") && in.getBoolean("extrapolate_payoff")
                    && in.getInt("tenor_years") > 2;
            assertEquals(name, expected, option.NPV(), (sensitive ? 1.6e-11 : 1e-12) * expected);
        }
    }

    @Test
    public void testRunningCollarsMatchCpp() {
        final Gsr gsr = new Gsr(curve, volatilityDates(), new double[] { 0.01, 0.012, 0.014, 0.016 }, 0.01, 12.0);
        final Handle<YieldTermStructure> other = new Handle<>(new FlatForward(EVAL, 0.02, new Actual365Fixed()));
        final Euribor6M index = new Euribor6M(curve);
        // the first coupon started two months ago with a rate that is known
        final Date start = new Date(17, Month.November, 2025);
        index.addFixing(index.fixingDate(start), 0.041);
        final Leg leg = new IborLeg(schedule(start, start.add(years(3)), 6), index).withNotionals(100.0)
                .withGearings(1.5).Leg();

        final ReferenceReader reference = ReferenceReader.load("pricingengines/capfloor/gaussian1d_collar");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final CapFloor option = switch (in.getString("type")) {
                case "Cap" -> new CapFloor(CapFloor.Type.Cap, leg, List.of(0.05));
                case "Floor" -> new CapFloor(CapFloor.Type.Floor, leg, List.of(0.07));
                default -> new CapFloor(CapFloor.Type.Collar, leg, List.of(0.05), List.of(0.04));
            };
            final int tail = in.getInt("tail");
            final Gaussian1dCapFloorEngine engine = new Gaussian1dCapFloorEngine(gsr, 32, 5.0, tail > 0, tail > 1,
                    in.getBoolean("own_curve") ? other : new Handle<>());
            option.setPricingEngine(engine);
            final double npv = expected.getDouble("npv");
            assertEquals(name, npv, option.NPV(), 1e-12 * npv);

            final double[] actual = (double[]) ((CapFloor.ResultsImpl) engine.getResults())
                    .additionalResults().get("optionletsPrice");
            final JSONArray optionlets = expected.getJSONArray("optionlets");
            assertEquals(name, optionlets.length(), actual.length);
            for (int i = 0; i < actual.length; i++) {
                // those of a collar are small differences of two prices of up to 0.4
                assertTight(name + ", optionlet " + i, optionlets.getDouble(i), actual[i], 1e-12 * Math.max(0.1, Math.abs(optionlets.getDouble(i))));
            }
        }
    }

    private static List<Date> volatilityDates() {
        return List.of(EVAL.add(years(1)), EVAL.add(years(2)), EVAL.add(years(5)));
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Schedule schedule(final Date start, final Date end, final int months) {
        return new Schedule(start, end, new Period(months, TimeUnit.Months), CALENDAR,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
    }
}
