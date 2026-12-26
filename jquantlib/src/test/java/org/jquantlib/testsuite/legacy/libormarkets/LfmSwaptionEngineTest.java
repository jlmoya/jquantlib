/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.legacy.libormarkets;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.legacy.libormarkets.LfmCovarianceProxy;
import org.jquantlib.legacy.libormarkets.LfmSwaptionEngine;
import org.jquantlib.legacy.libormarkets.LiborForwardModel;
import org.jquantlib.legacy.libormarkets.LmCorrelationModel;
import org.jquantlib.legacy.libormarkets.LmExponentialCorrelationModel;
import org.jquantlib.legacy.libormarkets.LmLinearExponentialVolatilityModel;
import org.jquantlib.legacy.libormarkets.LmVolatilityModel;
import org.jquantlib.processes.LiborForwardModelProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.junit.Test;

/**
 * {@link LfmSwaptionEngine} on vanilla and overnight-indexed swaps. Reference:
 * {@code migration-harness/cpp/probes/legacy/libormarketmodels/lfm_swaption_engine_probe.cpp}.
 */
public class LfmSwaptionEngineTest {

    private static final int SIZE = 10;

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("legacy/libormarketmodels/lfm_swaption_engine");
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(16, 9, 2015);
        new Settings().setEvaluationDate(today.clone());
        final DayCounter dc = new Actual365Fixed();
        final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(today.add(2), 0.04, dc));
        final IborIndex euribor = new Euribor6M(curve);
        final Eonia eonia = new Eonia(curve);

        final LiborForwardModelProcess process = new LiborForwardModelProcess(SIZE, euribor);
        final LmCorrelationModel correlation = new LmExponentialCorrelationModel(SIZE, 0.5);
        final LmVolatilityModel volatility =
                new LmLinearExponentialVolatilityModel(process.fixingTimes(), 0.291, 1.483, 0.116, 0.00001);
        process.setCovarParam(new LfmCovarianceProxy(volatility, correlation));
        final LfmSwaptionEngine engine =
                new LfmSwaptionEngine(new LiborForwardModel(process, volatility, correlation), curve);

        final Date start = today.add(2).add(new Period(12, TimeUnit.Months));
        final Schedule schedule = new Schedule(start, start.add(new Period(24, TimeUnit.Months)),
                new Period(6, TimeUnit.Months), euribor.fixingCalendar(), BusinessDayConvention.ModifiedFollowing,
                BusinessDayConvention.ModifiedFollowing, DateGeneration.Rule.Forward, false);
        final Exercise exercise = new EuropeanExercise(process.fixingDates().get(2));
        for (final String name : reference.caseNames()) {
            final VanillaSwap.Type type =
                    name.startsWith("payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver;
            final double spread = name.endsWith("spread") ? 0.002 : 0.0;
            final Swaption swaption;
            if (name.contains("vanilla")) {
                swaption = new Swaption(new VanillaSwap(type, 1.0e6, schedule, 0.041, dc, schedule, euribor, spread,
                        euribor.dayCounter()), exercise);
            } else if (name.contains("par yield curve")) {
                swaption = new Swaption(new OvernightIndexedSwap(type, 1.0e6, schedule, 0.041, dc, schedule, eonia),
                        exercise, Settlement.Type.Cash, Settlement.Method.ParYieldCurve);
            } else {
                swaption = new Swaption(new OvernightIndexedSwap(type, 1.0e6, schedule, 0.041, dc, schedule, eonia,
                        spread, 5), exercise);
            }
            swaption.setPricingEngine(engine);
            final Object expected = reference.getCase(name).expectedRaw();
            if (expected instanceof String) {
                check.error(name, expected, swaption::NPV);
            } else {
                check.value(name, expected, swaption::NPV);
            }
        }
        check.assertNoDifference();
    }
}
