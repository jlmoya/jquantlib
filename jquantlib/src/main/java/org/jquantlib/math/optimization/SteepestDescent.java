/*
 Copyright (C) 2009 Ueli Hofstetter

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
package org.jquantlib.math.optimization;

import org.jquantlib.math.matrixutilities.Array;

/**
 * Multi-dimensional steepest-descent method. The search direction is {@code -f'(x)}.
 * <p>
 * Port of {@code ql/math/optimization/steepestdescent.{hpp,cpp}}.
 */
public class SteepestDescent extends LineSearchBasedMethod {

    public SteepestDescent() {
        this(null);
    }

    public SteepestDescent(final LineSearch lineSearch) {
        super(lineSearch);
    }

    @Override
    protected Array getUpdatedDirection(final Problem P, final double gold2, final Array oldGradient) {
        return lineSearch_.lastGradient().mul(-1.0);
    }
}
