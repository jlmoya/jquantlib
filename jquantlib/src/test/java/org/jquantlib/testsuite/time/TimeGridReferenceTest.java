/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.TimeGrid;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Time grids from mandatory times, with and without additional steps. Reference:
 * {@code migration-harness/cpp/probes/time/time_grid_probe.cpp}.
 */
public class TimeGridReferenceTest {

    private final List<String> failures = new ArrayList<>();

    private static Object get(final Supplier<Object> f) {
        try {
            return f.get();
        } catch (final LibraryException e) {
            return "error";
        } catch (final RuntimeException e) {
            return e.toString();
        }
    }

    private void check(final String name, final Object expected, final Object actual) {
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void check(final String name, final Object expected, final Supplier<TimeGrid> grid) {
        final Object g = get(grid::get);
        if (!(expected instanceof JSONObject) || !(g instanceof TimeGrid)) {
            check(name, expected, g instanceof TimeGrid ? "size " + ((TimeGrid) g).size() : g);
            return;
        }
        final JSONObject e = (JSONObject) expected;
        final TimeGrid t = (TimeGrid) g;
        check(name + "/times", e.getJSONArray("times"), t.size(), t::get);
        check(name + "/dt", e.getJSONArray("dt"), t.size() - 1, t::dt);
        final Array mandatory = t.mandatoryTimes();
        check(name + "/mandatoryTimes", e.getJSONArray("mandatoryTimes"), mandatory.size(), mandatory::get);
        check(name + "/front", e.get("front"), t.front());
        check(name + "/back", e.get("back"), t.back());
        for (final Object o : e.getJSONArray("lookups")) {
            final JSONObject l = (JSONObject) o;
            final double time = l.getDouble("t");
            check(name + "/index " + time, l.get("index"), get(() -> t.index(time)));
            check(name + "/closestIndex " + time, l.get("closestIndex"), get(() -> t.closestIndex(time)));
            check(name + "/closestTime " + time, l.get("closestTime"), get(() -> t.closestTime(time)));
        }
    }

    private void check(final String name, final JSONArray expected, final int size,
            final java.util.function.IntFunction<Object> f) {
        check(name + "/size", expected.length(), size);
        for (int i = 0; i < Math.min(size, expected.length()); i++) {
            check(name + "/" + i, expected.get(i), f.apply(i));
        }
    }

    @Test
    public void grids() {
        final ReferenceReader reference = ReferenceReader.load("time/time_grid");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final Object expected = reference.getCase(name).expectedRaw();
            if (in.has("end")) {
                check(name, expected, () -> new TimeGrid(in.getDouble("end"), in.getInt("steps")));
                continue;
            }
            final double[] times = in.getJSONArray("times").toList().stream()
                    .mapToDouble(o -> ((Number) o).doubleValue()).toArray();
            final List<Double> list = new ArrayList<>(Arrays.stream(times).boxed().toList());
            final JSONObject e = (JSONObject) expected;
            for (final String kind : e.keySet()) {
                if ("mandatory".equals(kind)) {
                    check(name + "/list", e.get(kind), () -> new TimeGrid(list));
                    check(name + "/array", e.get(kind), () -> new TimeGrid(new Array(times.clone())));
                } else {
                    final int steps = Integer.parseInt(kind.substring("steps ".length()));
                    check(name + "/" + kind, e.get(kind), () -> new TimeGrid(list, steps));
                }
            }
        }
        assertEquals(failures.size() + " differ: " + failures, 0, failures.size());
    }

    @Test
    public void theCallersTimesAreNotSorted() {
        final double[] times = {2.0, 0.5, 1.0};
        new TimeGrid(new Array(times));
        assertArrayEquals(new double[] {2.0, 0.5, 1.0}, times, 0.0);
    }
}
