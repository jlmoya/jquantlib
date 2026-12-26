/*
 This source code is released under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.math.optimization;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.DifferentialEvolution;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.junit.Test;

public class DifferentialEvolutionPopulationTest {

    /** A new minimum at each position makes the order of the next shuffle observable. */
    @Test
    public void populationOrder() {
        final JSONArray expected = (JSONArray) ReferenceReader.load("math/optimization/evolution_population")
                .getCase("populationOrder").expectedRaw();
        final List<Array> points = new ArrayList<>();
        final CostFunction sphere = new CostFunction() {
            @Override
            public double value(final Array x) {
                points.add(x.clone());
                return x.dotProduct(x);
            }

            @Override
            public Array values(final Array x) {
                return x;
            }
        };
        final Problem problem = new Problem(sphere, new BoundaryConstraint(-10.0, 10.0), new Array(1).fill(5.0));
        final DifferentialEvolution.Configuration config = new DifferentialEvolution.Configuration()
                .withInitialPopulation(List.of(new Array(1).fill(5.0), new Array(1).fill(4.0),
                        new Array(1).fill(3.0), new Array(1).fill(2.0), new Array(1).fill(1.0)))
                .withStrategy(DifferentialEvolution.Strategy.BestMemberWithJitter)
                .withCrossoverProbability(1.0).withSeed(127);
        final DifferentialEvolution method = new DifferentialEvolution(config);
        method.minimize(problem, new EndCriteria(4, 3, 1.0e-8, 1.0e-8, 1.0e-8));

        assertEquals("function evaluations", expected.length(), points.size());
        for ( int i = 0; i < points.size(); ++i ) {
            final JSONArray point = expected.getJSONArray(i);
            assertEquals(point.length(), points.get(i).size());
            for ( int j = 0; j < point.length(); ++j ) {
                assertEquals("point " + i + ", coordinate " + j, point.getDouble(j), points.get(i).get(j), 0.0);
            }
        }
    }
}
