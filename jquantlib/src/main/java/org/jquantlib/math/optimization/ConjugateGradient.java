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

/* -*- mode: c++; tab-width: 4; indent-tabs-mode: nil; c-basic-offset: 4 -*- */

/*
 Copyright (C) 2006 Ferdinando Ametrano
 Copyright (C) 2001, 2002, 2003 Nicolas Di Cesare

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

/*! \file conjugategradient.hpp
    \brief Conjugate gradient optimization method
*/
package org.jquantlib.math.optimization;

import org.jquantlib.math.matrixutilities.Array;

/**
 * Multi-dimensional conjugate gradient method (Fletcher-Reeves-Polak-Ribiere algorithm, adapted from Numerical Recipes
 * in C, 2nd edition).
 * <p>
 * The search direction is {@code d(i) = -f'(x(i)) + c(i) * d(i-1)}, where {@code c(i) = |f'(x(i))|^2 / |f'(x(i-1))|^2}
 * and {@code d(1) = -f'(x(1))}.
 * <p>
 * Port of {@code ql/math/optimization/conjugategradient.{hpp,cpp}}.
 */
public class ConjugateGradient extends LineSearchBasedMethod {

    public ConjugateGradient() {
        this(null);
    }

    public ConjugateGradient(final LineSearch lineSearch) {
        super(lineSearch);
    }

    @Override
    protected Array getUpdatedDirection(final Problem P, final double gold2, final Array oldGradient) {
        return lineSearch_.lastGradient().mul(-1.0)
                .add(lineSearch_.searchDirection().mul(P.gradientNormValue() / gold2));
    }
}
