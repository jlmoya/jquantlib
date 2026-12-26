/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.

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
package org.jquantlib.termstructures;

import org.jquantlib.math.matrixutilities.Array;

/**
 * Where the global bootstrap starts: C++ has a pair for it, the result of {@code Traits::globalGuess}.
 *
 * @param values         one value for each node but the first
 * @param needsTransform whether these are values of the curve; if not, they are those of the unconstrained variables
 *                       already
 */
public record GlobalGuess(Array values, boolean needsTransform) {

    /** The nodes that the curve has. */
    public static GlobalGuess present(final double[] data) {
        final Array values = new Array(data.length - 1);
        for ( int i = 0; i < values.size(); ++i ) {
            values.set(i, data[i + 1]);
        }
        return new GlobalGuess(values, true);
    }

    /** The same value for each node of a curve with these times. */
    public static GlobalGuess flat(final double value, final double[] times) {
        return new GlobalGuess(new Array(times.length - 1).fill(value), true);
    }
}
