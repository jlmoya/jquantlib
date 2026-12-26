/*
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2026 JQuantLib migration contributors.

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

package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Inverse cumulative Student t-distribution, by Boost.
 *
 * <p>Java port of QuantLib v1.44.1 {@code QuantLib::InverseCumulativeStudent}
 * ({@code ql/math/distributions/studenttdistribution.{hpp,cpp}}).
 */
public class InverseCumulativeStudent implements Ops.DoubleOp {

    private final BoostStudentT distribution_;

    public InverseCumulativeStudent(final int n) {
        QL.require(n > 0, "invalid parameter for t-distribution");
        this.distribution_ = new BoostStudentT(n);
    }

    /** @deprecated use {@link #InverseCumulativeStudent(int)}; the solver parameters are no longer used. */
    @Deprecated
    public InverseCumulativeStudent(final int n, final double accuracy, final int maxIterations) {
        this(n);
    }

    /** @deprecated use {@link #InverseCumulativeStudent(int)}; the solver parameters are no longer used. */
    @Deprecated
    public InverseCumulativeStudent(final int n, final double accuracy) {
        this(n);
    }

    @Override
    public double op(final double y) {
        if (y <= 0.0 || y >= 1.0) {
            if (Closeness.isCloseEnough(y, 1.0)) {
                return Constants.QL_MAX_REAL;
            } else if (Math.abs(y) < Constants.QL_EPSILON) {
                return Constants.QL_MIN_REAL;
            } else {
                throw new LibraryException("InverseCumulativeStudent(" + number(y) + ") undefined: must be 0 < x < 1");
            }
        }
        return distribution_.quantile(y);
    }
}
