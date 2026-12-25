/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.testsuite.methods.lattices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.methods.lattices.TrinomialTree;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.processes.StochasticProcess1D;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.TimeGrid;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Port of C++ {@code test-suite/trinomialtree.cpp}.
 */
public class TrinomialTreeTest {

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private StochasticProcess1D process;

    @Before
    public void setUp() {
        final Date today = new Date(15, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        process = new HullWhite(new Handle<YieldTermStructure>(new FlatForward(today, 0.05, new Actual365Fixed())),
                0.1, 0.01).dynamics().process();
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static int maxNodes(final TrinomialTree tree, final TimeGrid grid) {
        int result = 0;
        for (int i = 0; i < grid.size(); ++i) {
            result = Math.max(result, tree.size(i));
        }
        return result;
    }

    @Test
    public void testSmallMandatoryGapDoesNotExplode() {
        QL.info("Testing trinomial tree node count stays bounded with a small mandatory time gap...");

        // Without the floor on dx the very short step would make the number of nodes explode to several hundred.
        final TimeGrid grid = new TimeGrid(List.of(1.0, 1.0 + 1.0e-3, 2.0, 3.0));
        final TrinomialTree tree = new TrinomialTree(process, grid);

        // the tree grows by at most one node on each side in a step
        final int bound = 2 * (grid.size() - 1) + 1;
        final int nodes = maxNodes(tree, grid);
        assertTrue(nodes + " nodes, more than " + bound, nodes <= bound);
        // Slightly negative probabilities are the documented price of the floor, so C++ does not check them here.
    }

    /** A tree over a grid with one short step: its largest number of nodes, and dx of the short step. */
    private record Probe(int maxNodes, int nSteps, double shortStepDx, double shortStepNaturalDx) {
    }

    private Probe runProbe(final double gapRatio) {
        final double dtMax = 1.0;
        final TimeGrid grid = new TimeGrid(List.of(1.0, 1.0 + gapRatio * dtMax, 2.0, 3.0));
        final TrinomialTree tree = new TrinomialTree(process, grid);

        int shortIdx = 0;
        for (int i = 1; i < grid.size() - 1; ++i) {
            if (grid.dt(i) < grid.dt(shortIdx)) {
                shortIdx = i;
            }
        }
        // in the order of operations of the constructor, so that the comparison below can be exact
        final double shortV2 = process.variance(grid.get(shortIdx), 0.0, grid.dt(shortIdx));
        final double shortNatural = Math.sqrt(shortV2) * Math.sqrt(3.0);
        // dx starts with one element, so step i has dx(i + 1)
        return new Probe(maxNodes(tree, grid), grid.size() - 1, tree.dx(shortIdx + 1), shortNatural);
    }

    @Test
    public void testFloorThresholdBoundary() {
        QL.info("Testing trinomial tree behaviour at the floor activation threshold (dt_i / dt_max = 0.01)...");

        // just below the threshold the floor is active
        final Probe below = runProbe(0.0099);
        final int bound = 2 * below.nSteps() + 1;
        assertTrue(below.maxNodes() + " nodes, more than " + bound, below.maxNodes() <= bound);
        assertTrue("below-threshold floor did not activate: dx=" + below.shortStepDx() + " natural="
                + below.shortStepNaturalDx(), below.shortStepDx() > below.shortStepNaturalDx());

        // just above it is not, and dx is exactly v*sqrt(3)
        final Probe above = runProbe(0.0101);
        assertEquals(above.shortStepNaturalDx(), above.shortStepDx(), 0.0);
    }
}
