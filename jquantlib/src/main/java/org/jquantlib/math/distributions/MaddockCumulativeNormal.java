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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.math.distributions;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;

import static org.jquantlib.util.DataFormatters.number;

/** Cumulative normal distribution as Boost computes it. */
public class MaddockCumulativeNormal implements Ops.DoubleOp {

    private final double average_;
    private final double sigma_;

    public MaddockCumulativeNormal() {
        this(0.0, 1.0);
    }

    public MaddockCumulativeNormal(final double average, final double sigma) {
        if (!(sigma > 0.0)) {
            throw new LibraryException("sigma must be greater than 0.0 (" + number(sigma) + " not allowed)");
        }
        average_ = average;
        sigma_ = sigma;
    }

    public MaddockCumulativeNormal(final double average) {
        this(average, 1.0);
    }

    @Override
    public double op(final double x) {
        if (Double.isInfinite(x)) {
            return x < 0.0 ? 0.0 : 1.0;
        }
        return BoostErf.erfc(-((x - average_) / (sigma_ * Constants.M_SQRT2))) / 2.0;
    }
}
