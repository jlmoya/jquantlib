/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines.capfloor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.AnalyticCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.MakeMCHullWhiteCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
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

/**
 * Compares the Monte Carlo engine of the Hull-White model for caps and floors with C++. The grid must have the fixing
 * times and the last payment only, however far away the first fixing is.
 */
public class MCHullWhiteCapFloorEngineTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/capfloor/mc_hull_white_capfloor");

    private final Date today = new Date(15, Month.May, 2025);
    private IborIndex index;
    private HullWhite model;

    public MCHullWhiteCapFloorEngineTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.04, new Actual365Fixed()));
        index = new Euribor6M(curve);
        index.addFixing(new Date(17, Month.February, 2025), 0.045, true);
        model = new HullWhite(curve, 0.1, 0.01);
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistory(index.name());
    }

    @Test
    public void testForwardStart() {
        check("forwardStart", new Date(17, Month.May, 2027));
    }

    @Test
    public void testAlreadyFixed() {
        check("alreadyFixed", new Date(19, Month.February, 2025));
    }

    private void check(final String name, final Date start) {
        final Schedule schedule = new Schedule(start, start.add(new Period(3, TimeUnit.Years)),
                new Period(6, TimeUnit.Months), new Target(), BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Forward, false);
        final Leg leg = new IborLeg(schedule, index).withNotionals(100.0).withPaymentDayCounter(index.dayCounter())
                .Leg();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        for (final String engineName : expected.keySet()) {
            final MakeMCHullWhiteCapFloorEngine maker =
                    new MakeMCHullWhiteCapFloorEngine(model).withSamples(511).withSeed(42);
            final PricingEngine engine = switch (engineName) {
            case "analytic" -> new AnalyticCapFloorEngine(model);
            case "bridge" -> maker.withBrownianBridge().value();
            case "antithetic" -> maker.withAntitheticVariate().value();
            case "sobol" -> maker.withLowDiscrepancy().value();
            case "sobol bridge" -> maker.withLowDiscrepancy().withBrownianBridge().value();
            default -> maker.value();
            };
            for (final CapFloor.Type type : new CapFloor.Type[] { CapFloor.Type.Cap, CapFloor.Type.Floor }) {
                final CapFloor option = new CapFloor(type, leg, List.of(0.04));
                option.setPricingEngine(engine);
                final double value = expected.getJSONObject(engineName)
                        .getDouble(type == CapFloor.Type.Cap ? "cap" : "floor");
                assertEquals(name + ", " + engineName + ", " + type, value, option.NPV(), 1.0e-12 * value);
                if (engineName.equals("sobol")) {
                    assertEquals(expected.getJSONObject(engineName).getString("error estimate"),
                            assertThrows(LibraryException.class, option::errorEstimate).getMessage());
                    assertEquals(expected.getJSONObject(engineName).getString("tolerance"),
                            assertThrows(LibraryException.class, () -> new MakeMCHullWhiteCapFloorEngine(model)
                                    .withLowDiscrepancy().withAbsoluteTolerance(0.01)).getMessage());
                }
            }
        }
    }
}
