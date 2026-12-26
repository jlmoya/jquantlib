/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.varianceoption;

import static org.junit.Assert.assertEquals;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.experimental.varianceoption.IntegralHestonVarianceOptionEngine;
import org.jquantlib.experimental.varianceoption.VarianceOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.junit.Test;

/** Port of {@code test-suite/varianceoption.cpp} of C++ v1.44.1. */
public class VarianceOptionTest {

    @Test
    public void testIntegralHeston() {
        assertEquals(0.9104619, price(2.0, Option.Type.Call, 0.05, 1.5), 1.0e-7);
        assertEquals(0.0466796, price(1.5, Option.Type.Put, 0.7, 1.0), 1.0e-7);
    }

    private static double price(final double v0, final Option.Type type, final double strike, final double t) {
        final Date today = new Settings().evaluationDate();
        final Handle<Quote> s0 = new Handle<>(new SimpleQuote(1.0));
        final Handle<YieldTermStructure> qTS = new Handle<>();
        final Handle<YieldTermStructure> rTS = new Handle<>(
                new FlatForward(today, new Handle<Quote>(new SimpleQuote(0.0)), new Actual360()));

        final double kappa = 2.0;
        final double theta = 0.01;
        final double sigma = 0.1;
        final double rho = -0.5;
        final HestonProcess process = new HestonProcess(rTS, qTS, s0, v0, kappa, theta, sigma, rho);

        final double nominal = 1.0;
        final Date exDate = today.add((int) (360 * t));
        final VarianceOption varianceOption =
                new VarianceOption(new PlainVanillaPayoff(type, strike), nominal, today, exDate);
        varianceOption.setPricingEngine(new IntegralHestonVarianceOptionEngine(process));
        return varianceOption.NPV();
    }
}
