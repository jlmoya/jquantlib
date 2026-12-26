/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.methods.finitedifferences.meshers;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

import org.jquantlib.math.Constants;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher;
import org.jquantlib.methods.finitedifferences.meshers.Concentrating1dMesher.CPointSpec;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.junit.Test;

/**
 * Compares {@link Concentrating1dMesher} with C++ (probe
 * {@code methods/finitedifferences/meshers/concentrating1d_mesher_probe.cpp}).
 */
public class Concentrating1dMesherTest {

    private static final ReferenceReader REF = ReferenceReader
            .load("methods/finitedifferences/meshers/concentrating1d_mesher");

    private static void check(final String name, final Concentrating1dMesher mesher) {
        final JSONArray expected = REF.getCase(name).expectedArray();
        final int size = mesher.size();
        assertEquals(name, expected.length(), size);
        for (int i = 0; i < size; ++i) {
            assertTrue(name + ", node " + i + ": " + expected.getDouble(i) + ", " + mesher.location(i),
                    Tolerance.tight(mesher.location(i), expected.getDouble(i)));
        }
        for (int i = 0; i < size - 1; ++i) {
            final double dx = mesher.location(i + 1) - mesher.location(i);
            assertTrue(name + ", node " + i + ": the locations must increase", dx > 0.0);
            assertEquals(name + ", dplus " + i, dx, mesher.dplus(i), 0.0);
            assertEquals(name + ", dminus " + (i + 1), dx, mesher.dminus(i + 1), 0.0);
        }
        assertTrue(mesher.dplus(size - 1) == Constants.NULL_REAL);
        assertTrue(mesher.dminus(0) == Constants.NULL_REAL);
    }

    private static void checkSingle(final String name) {
        final JSONObject in = REF.getCase(name).inputs();
        check(name, new Concentrating1dMesher(in.getDouble("start"), in.getDouble("end"), in.getInt("size"),
                in.getDouble("cPoint"), in.getDouble("density"), in.getBoolean("require")));
    }

    private static Concentrating1dMesher checkMultiple(final String name) {
        final JSONObject in = REF.getCase(name).inputs();
        final JSONArray points = in.getJSONArray("points");
        final List<CPointSpec> cPoints = new ArrayList<>();
        for (int i = 0; i < points.length(); ++i) {
            final JSONObject point = points.getJSONObject(i);
            cPoints.add(new CPointSpec(point.getDouble("location"), point.getDouble("density"),
                    point.getBoolean("require")));
        }
        final Concentrating1dMesher mesher = new Concentrating1dMesher(in.getDouble("start"), in.getDouble("end"),
                in.getInt("size"), cPoints, in.getDouble("tol"));
        check(name, mesher);
        return mesher;
    }

    private static void checkIsNode(final Concentrating1dMesher mesher, final double point) {
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < mesher.size(); ++i) {
            distance = Math.min(distance, Math.abs(mesher.location(i) - point));
        }
        assertTight("distance of the grid from " + point, 0.0, distance, 1e-12);
    }

    @Test
    public void onePoint() {
        checkSingle("single");
        checkSingle("single_required");
        checkSingle("single_at_start");
        checkSingle("single_near_end");
    }

    /** The inverse hyperbolic sine gets a large negative argument here. */
    @Test
    public void onePointWithHighConcentration() {
        checkSingle("single_dense");
        checkSingle("single_dense_required");
    }

    @Test
    public void severalPoints() {
        checkMultiple("log");
        checkMultiple("plain");
        checkMultiple("power");
        checkMultiple("dense_right");
    }

    @Test
    public void requiredPointsAreNodes() {
        final Concentrating1dMesher two = checkMultiple("two_required");
        checkIsNode(two, 2.0);
        checkIsNode(two, 7.0);
        checkIsNode(checkMultiple("three_required"), 3.3);
    }

    @Test
    public void noPoints() {
        assertThrows(RuntimeException.class, () -> new Concentrating1dMesher(0.0, 1.0, 11, new ArrayList<>()));
    }
}
