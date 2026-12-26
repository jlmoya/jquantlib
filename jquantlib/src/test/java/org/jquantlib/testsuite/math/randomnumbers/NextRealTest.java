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
package org.jquantlib.testsuite.math.randomnumbers;

import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** {@code nextReal} of the Mersenne twister. Reference: {@code cpp/probes/math/randomnumbers/next_real_probe.cpp}. */
public class NextRealTest {

    @Test
    public void mersenneTwister() {
        final ReferenceReader reference = ReferenceReader.load("math/randomnumbers/next_real");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final MersenneTwisterUniformRng rng =
                    new MersenneTwisterUniformRng(reference.getCase(name).inputs().getLong("seed"));
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final JSONArray reals = cpp.getJSONArray("reals");
            for (int i = 0; i < reals.length(); i++) {
                check.value(name + " real " + i, reals.get(i), 0.0, rng::nextReal);
            }
            final JSONArray mixed = cpp.getJSONArray("mixed");
            for (int i = 0; i < mixed.length(); i += 3) {
                check.value(name + " sample " + i, mixed.get(i), 0.0, () -> rng.next().value());
                check.value(name + " mixed real " + i, mixed.get(i + 1), 0.0, rng::nextReal);
                check.same(name + " integer " + i, mixed.get(i + 2), rng::nextInt32);
            }
        }
        check.assertNoDifference();
    }
}
