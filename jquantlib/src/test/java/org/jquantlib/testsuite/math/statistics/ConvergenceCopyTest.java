package org.jquantlib.testsuite.math.statistics;

import org.jquantlib.math.statistics.ConvergenceStatistics;
import org.jquantlib.math.statistics.DoublingConvergenceSteps;
import org.jquantlib.math.statistics.GenericRiskStatistics;
import org.jquantlib.math.statistics.IncrementalStatistics;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ConvergenceCopyTest {
    private static class Steps extends DoublingConvergenceSteps {
        int first = 2;

        @Override
        public int initialSamples() {
            return first;
        }

        @Override
        public int nextSamples(final int current) {
            return current + first;
        }
    }

    @Test
    public void copiesAccumulatorAndRule() {
        final ReferenceReader ref = ReferenceReader.load("math/statistics/convergence_copy");
        final ReferenceCheck check = new ReferenceCheck();
        for (final GenericRiskStatistics source : new GenericRiskStatistics[]{new Statistics(), new IncrementalStatistics()}) {
            final String name = source.getClass().getSimpleName();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            source.add(10., 3.);
            final Steps rule = new Steps();
            final ConvergenceStatistics stats = new ConvergenceStatistics(source, rule);
            assertEquals(source.getClass(), stats.statistics().getClass());
            check.same(name + " initial", cpp.get("initial"), stats.statistics()::samples);
            check.same(name + " source", cpp.get("source"), source::samples);
            rule.first = 3;
            stats.add(2.);
            stats.add(8., 2.);
            stats.add(4.);
            stats.add(6.);
            compare(check, name, cpp.getJSONArray("table"), stats);
            source.add(6.);
            check.value(name + " mean", cpp.get("mean"), stats.statistics()::mean);
            stats.reset();
            stats.add(1.);
            stats.add(3.);
            compare(check, name + " reset", cpp.getJSONArray("reset"), stats);
            check.value(name + " source mean", cpp.get("sourceMean"), source::mean);
            check.same(name + " count", cpp.get("sourceCount"), source::samples);
        }
        check.assertNoDifference();
    }

    private static void compare(final ReferenceCheck check, final String name, final JSONArray cpp,
            final ConvergenceStatistics stats) {
        final var table = stats.convergenceTable();
        check.same(name + " size", cpp.length(), table::size);
        for (int i = 0; i < Math.min(table.size(), cpp.length()); ++i) {
            final var row = table.get(i);
            check.same(name + " samples", cpp.getJSONArray(i).get(0), row::first);
            check.value(name + " mean", cpp.getJSONArray(i).get(1), row::second);
        }
    }
}
