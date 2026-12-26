/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.model.equity.GjrGarchModel;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticGJRGARCHEngine;
import org.jquantlib.processes.GjrGarchProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.junit.Test;

/**
 * One GJR-GARCH engine that prices several times: C++ keeps the moments and the rate that belongs to them until the
 * parameters or the number of days change. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/gjr_garch_kept_moments_probe.cpp}.
 */
public class GjrGarchKeptMomentsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/gjr_garch_kept_moments");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();

    private static VanillaOption option(final PricingEngine engine, final Option.Type type, final double strike,
            final int days) {
        final VanillaOption result =
                new VanillaOption(new PlainVanillaPayoff(type, strike), new EuropeanExercise(TODAY.add(days)));
        result.setPricingEngine(engine);
        return result;
    }

    private void price(final String name, final VanillaOption option) {
        check.value(name, REFERENCE.getCase(name).expectedRaw(), option::NPV);
    }

    @Test
    public void oneEngineManyPrices() {
        new Settings().setEvaluationDate(TODAY.clone());
        final DayCounter dc = new Actual365Fixed();
        final SimpleQuote rate = new SimpleQuote(0.05);
        final SimpleQuote dividend = new SimpleQuote(0.0);
        final SimpleQuote spot = new SimpleQuote(50.0);
        final Handle<YieldTermStructure> rTS =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, new Handle<Quote>(rate), dc));
        final Handle<YieldTermStructure> qTS =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, new Handle<Quote>(dividend), dc));
        final GjrGarchProcess process = new GjrGarchProcess(rTS, qTS, new Handle<Quote>(spot), 9.0e-5, 2.0e-6, 0.024,
                0.93, 0.059, 0.1, 365.0);
        final PricingEngine engine = new AnalyticGJRGARCHEngine(new GjrGarchModel(process));
        final VanillaOption call = option(engine, Option.Type.Call, 50.0, 30);
        final VanillaOption put = option(engine, Option.Type.Put, 47.5, 30);
        final VanillaOption longer = option(engine, Option.Type.Call, 50.0, 45);

        price("call", call);
        rate.setValue(0.01);
        price("call, the rate moved", call);
        price("put after the move", put);
        dividend.setValue(0.03);
        price("call, the dividend yield moved", call);
        spot.setValue(52.0);
        price("call, the spot moved", call);
        price("another exercise date", longer);
        price("back to the first exercise date", put);
        check.assertNoDifference();
    }
}
