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
package org.jquantlib.samples;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.samples.util.ReplicationError;
import org.jquantlib.samples.util.ReplicationPathPricer;
import org.junit.Test;

/**
 * The numbers of the example DiscreteHedging of C++ with a fixed seed. The expected values are those of
 * {@code migration-harness/references/samples/discrete_hedging.json}, written by the probe of the same name.
 */
public class DiscreteHedgingTest {

    private static final double MATURITY = 1.0 / 12.0;

    private static void close(final String what, final double cpp, final double calculated) {
        assertEquals(what, cpp, calculated, Math.max(1.0e-14, 1.0e-12 * Math.abs(cpp)));
    }

    private static void compare(final ReplicationError error, final int trades, final double mean,
            final double standardDeviation, final double skewness, final double kurtosis, final double formula) {
        final Statistics s = error.simulate(trades, 1000, 42);
        close("mean", mean, s.mean());
        close("standard deviation", standardDeviation, s.standardDeviation());
        close("skewness", skewness, s.skewness());
        close("kurtosis", kurtosis, s.kurtosis());
        close("formula", formula, error.theoreticalStandardDeviation(trades));
    }

    @Test
    public void profitAndLoss() {
        final ReplicationError error = new ReplicationError(Option.Type.Call, MATURITY, 100.0, 100.0, 0.20, 0.05);
        close("option value", 2.512067086039888, error.optionValue());
        compare(error, 21, 0.0009759840570792728, 0.436710519495639, -0.2745209641650336, 1.0051068122623894,
                0.4431676191475781);
        compare(error, 84, 0.006386724599532134, 0.21877992020265244, -0.10996602831479417, 1.2500011973707315,
                0.22158380957378904);
    }

    private static void refused(final String cpp, final double strike, final double r, final double maturity,
            final double sigma) {
        assertEquals(cpp, assertThrows(LibraryException.class,
                () -> new ReplicationPathPricer(Option.Type.Call, strike, r, maturity, sigma)).getMessage());
    }

    @Test
    public void refusedArguments() {
        refused("strike must be positive", 0.0, 0.05, MATURITY, 0.2);
        refused("risk free rate (r) must be positive or zero", 100.0, -0.01, MATURITY, 0.2);
        refused("maturity must be positive", 100.0, 0.05, 0.0, 0.2);
        refused("volatility (sigma) must be positive or zero", 100.0, 0.05, MATURITY, -0.1);
    }
}
