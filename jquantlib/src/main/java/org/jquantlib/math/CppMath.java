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
package org.jquantlib.math;

/**
 * {@code std::max} and {@code std::min} of C++. They give the first argument if one of the two is not a number, where
 * {@link Math#max(double, double)} gives NaN. C++ engines depend on that: {@code std::max(0.0, x)} is zero if a formula
 * divides zero by zero, as at (almost) no volatility.
 */
public final class CppMath {

    private CppMath() {
        // static methods only
    }

    public static double max(final double a, final double b) {
        return a < b ? b : a;
    }

    public static double min(final double a, final double b) {
        return b < a ? b : a;
    }
}
