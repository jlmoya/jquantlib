/*
 Copyright (C) 2026 JQuantLib migration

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
package org.jquantlib.testsuite.math;

import static org.junit.Assert.assertEquals;

import org.jquantlib.math.CppMath;
import org.junit.Test;

public class CppMathTest {

    @Test
    public void testLargerAndSmaller() {
        assertEquals(2.0, CppMath.max(1.0, 2.0), 0.0);
        assertEquals(2.0, CppMath.max(2.0, 1.0), 0.0);
        assertEquals(1.0, CppMath.min(1.0, 2.0), 0.0);
        assertEquals(1.0, CppMath.min(2.0, 1.0), 0.0);
    }

    /** The standard defines them as {@code a < b ? b : a} and {@code b < a ? b : a}, so that NaN loses only if second. */
    @Test
    public void testNotANumber() {
        assertEquals(0.0, CppMath.max(0.0, Double.NaN), 0.0);
        assertEquals(1.0, CppMath.min(1.0, Double.NaN), 0.0);
        assertEquals(Double.NaN, CppMath.max(Double.NaN, 0.0), 0.0);
        assertEquals(Double.NaN, CppMath.min(Double.NaN, 1.0), 0.0);
    }
}
