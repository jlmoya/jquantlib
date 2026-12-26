/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.barrieroption;

import java.util.stream.DoubleStream;

import org.jquantlib.experimental.barrieroption.VannaVolgaInterpolation;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The Vanna-Volga interpolation as any other interpolation: its range, what it refuses and its values after an update,
 * against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/barrieroption/vanna_volga_as_interpolation_probe.cpp}.
 */
public class VannaVolgaInterpolationReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/barrieroption/vanna_volga_as_interpolation");
    private static final double[] AT = {1.1, 1.2, 1.25, 1.3, 1.4, 1.5};

    private final ReferenceCheck check = new ReferenceCheck();

    private static Interpolation smile(final Array strikes, final Array vols) {
        return new VannaVolgaInterpolation(strikes, vols, 1.3, 0.98, 0.97, 0.75);
    }

    private static double[] values(final Interpolation smile) {
        return DoubleStream.of(AT).map(k -> smile.op(k, true)).toArray();
    }

    @Test
    public void smile() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("smile").expectedRaw();
        final Array strikes = new Array(new double[] {1.2, 1.3, 1.45});
        final Array vols = new Array(new double[] {0.11, 0.10, 0.12});
        final Interpolation smile = smile(strikes, vols);
        check.values("range", cpp.get("range"), () -> new double[] {smile.xMin(), smile.xMax()});
        check.same("in range", cpp.get("in range").toString(), () -> new JSONArray(
                new boolean[] {smile.isInRange(1.1), smile.isInRange(1.2), smile.isInRange(1.5)}).toString());
        check.error("outside", cpp.get("outside"), () -> smile.op(1.1));
        check.error("primitive", cpp.get("primitive"), () -> smile.primitive(1.3));
        check.error("derivative", cpp.get("derivative"), () -> smile.derivative(1.3));
        check.error("second derivative", cpp.get("second derivative"), () -> smile.secondDerivative(1.3));
        final Array two = new Array(new double[] {1.2, 1.3});
        final Array four = new Array(new double[] {1.2, 1.3, 1.4, 1.5});
        check.error("two strikes", cpp.get("two strikes"), () -> smile(two, two));
        check.error("four strikes", cpp.get("four strikes"), () -> smile(four, four));
        check.values("values", cpp.get("values"), () -> values(smile));
        check.value("between the strikes", cpp.get("by the factory"), () -> smile.op(1.35));
        vols.set(0, 0.13);
        vols.set(1, 0.115);
        smile.update();
        check.values("values after an update", cpp.get("values after an update"), () -> values(smile));
        check.assertNoDifference();
    }
}
