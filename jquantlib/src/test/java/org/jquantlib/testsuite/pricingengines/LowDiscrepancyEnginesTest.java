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

package org.jquantlib.testsuite.pricingengines;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.pricingengines.barrier.MakeMCBarrierEngine;
import org.jquantlib.pricingengines.vanilla.MakeMCDigitalEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The Monte Carlo engines of barrier and digital options with Sobol numbers, against C++. */
public class LowDiscrepancyEnginesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/low_discrepancy_engines");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual360();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private GeneralizedBlackScholesProcess process(final double spot, final double q, final double r,
            final double vol) {
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(spot)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), q, dc)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), r, dc)),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), vol, dc)));
    }

    private void compare(final String name, final OneAssetOption option) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        check.value(name, cpp.get("NPV"), option::NPV);
        check.error(name + " error estimate", cpp.get("error"), option::errorEstimate);
    }

    @Test
    public void barrierOptions() {
        final GeneralizedBlackScholesProcess process = process(100.0, 0.02, 0.05, 0.2);
        for (final boolean biased : new boolean[] {false, true}) {
            for (final boolean antithetic : new boolean[] {false, true}) {
                for (final BarrierType type : new BarrierType[] {BarrierType.DownOut, BarrierType.UpIn}) {
                    final boolean up = type == BarrierType.UpIn;
                    final BarrierOption option = new BarrierOption(type, up ? 115.0 : 90.0, 1.0,
                            new PlainVanillaPayoff(Option.Type.Call, 100.0), new EuropeanExercise(TODAY.add(360)));
                    option.setPricingEngine(new MakeMCBarrierEngine(process).withLowDiscrepancy().withSteps(6)
                            .withBrownianBridge().withAntitheticVariate(antithetic).withBias(biased)
                            .withSamples(1023).withSeed(5).value());
                    compare("barrier " + (up ? "up-in" : "down-out") + (biased ? " biased" : "")
                            + (antithetic ? " antithetic" : ""), option);
                }
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void digitalOptions() {
        for (final boolean bridge : new boolean[] {false, true}) {
            final VanillaOption option = new VanillaOption(new CashOrNothingPayoff(Option.Type.Put, 100.0, 15.0),
                    new AmericanExercise(TODAY, TODAY.add(180)));
            option.setPricingEngine(new MakeMCDigitalEngine(process(105.0, 0.2, 0.1, 0.2)).withLowDiscrepancy()
                    .withStepsPerYear(24).withBrownianBridge(bridge).withSamples(1023).withSeed(1).value());
            compare("digital" + (bridge ? " with bridge" : ""), option);
        }
        check.assertNoDifference();
    }

    @Test
    public void noTolerance() {
        final GeneralizedBlackScholesProcess process = process(100.0, 0.02, 0.05, 0.2);
        final Object barrier = REFERENCE.getCase("barrier tolerance").expectedRaw();
        final Object digital = REFERENCE.getCase("digital tolerance").expectedRaw();
        check.error("barrier", barrier,
                () -> new MakeMCBarrierEngine(process).withLowDiscrepancy().withAbsoluteTolerance(0.01));
        check.error("barrier, tolerance first", barrier,
                () -> new MakeMCBarrierEngine(process).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.error("digital", digital,
                () -> new MakeMCDigitalEngine(process).withLowDiscrepancy().withAbsoluteTolerance(0.01));
        check.error("digital, tolerance first", digital,
                () -> new MakeMCDigitalEngine(process).withAbsoluteTolerance(0.01).withLowDiscrepancy());
        check.assertNoDifference();
    }
}
