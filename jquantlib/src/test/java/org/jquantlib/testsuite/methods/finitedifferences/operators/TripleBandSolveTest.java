/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.finitedifferences.operators;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesherComposite;
import org.jquantlib.methods.finitedifferences.meshers.Uniform1dMesher;
import org.jquantlib.methods.finitedifferences.operators.FirstDerivativeOp;
import org.jquantlib.methods.finitedifferences.operators.SecondDerivativeOp;
import org.jquantlib.methods.finitedifferences.operators.TripleBandLinearOp;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Solving with the derivative operators along either direction, also where a pivot of the elimination is zero.
 * Reference: {@code migration-harness/cpp/probes/methods/finitedifferences/operators/triple_band_solve_probe.cpp}.
 */
public class TripleBandSolveTest {

    @Test
    public void matchesCpp() {
        final FdmMesher mesher =
                new FdmMesherComposite(new Uniform1dMesher(0.0, 1.0, 5), new Uniform1dMesher(-1.0, 1.0, 5));
        final Array rhs = new Array(mesher.layout().size());
        for (int i = 0; i < rhs.size(); i++)
            rhs.set(i, 1.0 + 0.5 * i - 0.03 * i * i);

        final ReferenceReader reference =
                ReferenceReader.load("methods/finitedifferences/operators/triple_band_solve");
        final List<String> wrong = new ArrayList<>();
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final int direction = in.getInt("direction");
            final TripleBandLinearOp op = in.getString("derivative").equals("first")
                    ? new FirstDerivativeOp(direction, mesher) : new SecondDerivativeOp(direction, mesher);
            final Object cpp = reference.getCase(name).expectedRaw();
            final Array java;
            try {
                java = op.solveSplitting(rhs, in.getDouble("a"), in.getDouble("b"));
            } catch (final LibraryException e) {
                if (!cpp.equals(e.getMessage()))
                    wrong.add(name + ": " + e.getMessage() + ", C++ " + cpp);
                continue;
            }
            if (!(cpp instanceof JSONArray)) {
                wrong.add(name + ": solved, C++ " + cpp);
                continue;
            }
            for (int i = 0; i < rhs.size(); i++) {
                final double expected = ((JSONArray) cpp).getDouble(i);
                if (!Tolerance.tight(java.get(i), expected))
                    wrong.add(name + ", " + i + ": " + java.get(i) + ", C++ " + expected);
            }
        }
        assertEquals(wrong.size() + " differ: " + wrong, 0, wrong.size());
    }
}
