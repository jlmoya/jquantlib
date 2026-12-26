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
/*
 Copyright (C) 2019 SoftSolutions! S.r.l.
 Copyright (C) 2025 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.inflation;

import org.jquantlib.math.Constants;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;

/**
 * The {@link org.jquantlib.termstructures.yieldcurves.GlobalBootstrap} for inflation curves, with its plain arguments. In
 * C++ there is one class template for all curves; the one for yield curves can be given to a
 * {@link PiecewiseZeroInflationCurve} or a {@link PiecewiseYoYInflationCurve} as well, with additional helpers, dates,
 * penalties and variables, weights, and a first guess.
 */
public final class GlobalBootstrap
        extends org.jquantlib.termstructures.yieldcurves.GlobalBootstrap< PiecewiseYieldCurve > {

    /** With the accuracy of the curve. */
    public GlobalBootstrap() {
        this(Constants.NULL_REAL);
    }

    public GlobalBootstrap(final double accuracy) {
        this(accuracy, null, null);
    }

    /** As in C++, the accuracy only matters if the optimizer or the end criteria are missing. */
    public GlobalBootstrap(final double accuracy, final OptimizationMethod optimizer, final EndCriteria endCriteria) {
        super(PiecewiseZeroInflationCurve.class, accuracy, optimizer, endCriteria, null);
    }
}
