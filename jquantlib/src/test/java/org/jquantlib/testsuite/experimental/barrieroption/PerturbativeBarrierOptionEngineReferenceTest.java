/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.barrieroption;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.barrieroption.PerturbativeBarrierOptionEngine;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Prices of all three orders with several numbers of points, and the messages of the engine. Reference:
 * {@code migration-harness/cpp/probes/experimental/barrieroption/perturbative_barrier_engine_probe.cpp}.
 */
public class PerturbativeBarrierOptionEngineReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("experimental/perturbative_barrier_engine");
    private static final Date TODAY = new Date(15, Month.September, 2024);

    private static BlackScholesMertonProcess process(final double r, final double q) {
        final DayCounter dc = new Actual360();
        new Settings().setEvaluationDate(TODAY);
        return new BlackScholesMertonProcess(new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(Utilities.flatRate(TODAY, q, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(TODAY, r, dc)),
                new Handle<BlackVolTermStructure>(new BlackVarianceCurve(TODAY,
                        new Date[] { TODAY.add(90), TODAY.add(180) }, new double[] { 0.105, 0.11 }, dc)));
    }

    private static BarrierOption option(final BarrierType type, final double barrier, final double rebate,
            final Option.Type optionType, final double strike, final int days) {
        return new BarrierOption(type, barrier, rebate, new PlainVanillaPayoff(optionType, strike),
                new EuropeanExercise(TODAY.add(days)));
    }

    @Test
    public void prices() {
        QL.info("Testing the perturbative barrier engine against C++...");
        final List<String> differences = new ArrayList<>();
        int compared = 0;
        for (final String name : REFERENCE.caseNames()) {
            if (name.equals("messages")) {
                continue;
            }
            final ReferenceReader.Case c = REFERENCE.getCase(name);
            final JSONObject in = c.inputs();
            final BarrierOption option = option(BarrierType.UpOut, in.getDouble("barrier"), 0.0, Option.Type.Put,
                    in.getDouble("strike"), in.getInt("daysToExercise"));
            option.setPricingEngine(new PerturbativeBarrierOptionEngine(process(in.getDouble("r"), in.getDouble("q")),
                    in.getInt("order"), in.getBoolean("zeroGamma"), in.getInt("npoint"), in.getInt("npoint2")));
            final double npv = c.expectedDouble();
            final double difference = Math.abs(option.NPV() - npv);
            if (!(difference <= 1.0e-12 * npv)) {
                differences.add(name + ": " + option.NPV() + ", C++ " + npv + ", difference " + difference);
            }
            ++compared;
        }
        assertEquals(19, compared);
        assertEquals(List.of(), differences);
    }

    /** The default number of points is 1000 and 100; an engine without them gives the same number. */
    @Test
    public void defaultPoints() {
        final BlackScholesMertonProcess process = process(0.03, 0.02);
        final BarrierOption option = option(BarrierType.UpOut, 101.0, 0.0, Option.Type.Put, 101.0, 180);
        final double[] npv = new double[5];
        final PerturbativeBarrierOptionEngine[] engines = {
                new PerturbativeBarrierOptionEngine(process, 1, false, 1000, 100),
                new PerturbativeBarrierOptionEngine(process),
                new PerturbativeBarrierOptionEngine(process, 1),
                new PerturbativeBarrierOptionEngine(process, 1, false),
                new PerturbativeBarrierOptionEngine(process, 1, false, 1000) };
        for (int i = 0; i < engines.length; ++i) {
            option.setPricingEngine(engines[i]);
            npv[i] = option.NPV();
            assertEquals("engine " + i, npv[0], npv[i], 0.0);
        }
    }

    private static void message(final String what, final BarrierType type, final double rebate,
            final Option.Type optionType, final int order, final int npoint, final int npoint2) {
        final BarrierOption option = option(type, 101.0, rebate, optionType, 101.0, 180);
        option.setPricingEngine(
                new PerturbativeBarrierOptionEngine(process(0.03, 0.02), order, false, npoint, npoint2));
        final JSONObject expected = (JSONObject) REFERENCE.getCase("messages").expectedRaw();
        assertEquals(what, expected.getString(what), assertThrows(LibraryException.class, option::NPV).getMessage());
    }

    @Test
    public void messages() {
        message("down_out", BarrierType.DownOut, 1.0, Option.Type.Put, 1, 0, 1);
        message("rebate", BarrierType.UpOut, 1.0, Option.Type.Call, 1, 0, 1);
        message("call", BarrierType.UpOut, 0.0, Option.Type.Call, 3, 0, 1);
        message("order_3", BarrierType.UpOut, 0.0, Option.Type.Put, 3, 0, 1);
        message("no_points", BarrierType.UpOut, 0.0, Option.Type.Put, 0, 0, 1);
        message("no_points2", BarrierType.UpOut, 0.0, Option.Type.Put, 0, 1, 0);
    }
}
