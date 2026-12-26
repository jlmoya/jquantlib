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
package org.jquantlib.testsuite.math.integrals;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import org.jquantlib.math.integrals.Integrator;
import org.jquantlib.math.integrals.MultidimIntegral;
import org.jquantlib.math.integrals.SegmentIntegral;
import org.jquantlib.math.integrals.SimpsonIntegral;
import org.jquantlib.math.integrals.TrapezoidIntegral;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * {@link MultidimIntegral} with a different integrator in each dimension.
 * Reference: {@code migration-harness/cpp/probes/math/integrals/multidim_integral_probe.cpp}.
 */
public class MultidimIntegralTest {

    private final ReferenceReader reference = ReferenceReader.load("math/integrals/multidim_integral");
    private final ReferenceCheck check = new ReferenceCheck();

    private final Integrator simpson = new SimpsonIntegral(1.0e-8, 1000);
    private final Integrator segment = new SegmentIntegral(40);
    private final Integrator trapezoid =
            new TrapezoidIntegral<TrapezoidIntegral.Default>(TrapezoidIntegral.Default.class, 1.0e-3, 100);

    private void value(final String name, final MultidimIntegral integral, final Function<double[], Double> f,
            final double[] a, final double[] b) {
        check.value(name, reference.getCase(name).expectedRaw(), () -> integral.op(f, a, b));
    }

    private void refused(final String name, final Runnable f) {
        check.error(name, reference.getCase(name).expectedRaw(), f);
    }

    @Test
    public void asInCpp() {
        final MultidimIntegral one = new MultidimIntegral(List.of(simpson));
        value("constant", one, x -> 1.0, new double[] {0.0}, new double[] {1.0});
        value("one dimension", one, x -> x[0] * x[0] - 0.5 * x[0], new double[] {-1.0}, new double[] {2.0});
        final MultidimIntegral two = new MultidimIntegral(List.of(simpson, segment));
        value("two dimensions", two, x -> x[0] * x[1] * x[1] + x[0], new double[] {0.0, 1.0}, new double[] {1.0, 3.0});
        value("three dimensions", new MultidimIntegral(List.of(segment, simpson, trapezoid)),
                x -> x[0] / (1.0 + x[1]) + x[2] * x[2] * x[0], new double[] {0.0, 1.0, -1.0},
                new double[] {1.0, 2.0, 0.5});
        refused("too many dimensions", () -> new MultidimIntegral(Collections.nCopies(16, simpson)));
        refused("other dimensions", () -> two.op(x -> 1.0, new double[] {0.0}, new double[] {1.0}));
        refused("limits of different length", () -> two.op(x -> 1.0, new double[] {0.0, 0.0}, new double[] {1.0}));
        check.assertNoDifference();
    }
}
