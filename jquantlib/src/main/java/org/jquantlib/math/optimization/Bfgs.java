/*
 Copyright (C) 2026 Jose Moya (Java port)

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
 Copyright (C) 2009 Frédéric Degraeve

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

/*! \file bfgs.hpp
    \brief Broyden-Fletcher-Goldfarb-Shanno optimization method
*/
package org.jquantlib.math.optimization;

import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;

/**
 * Broyden-Fletcher-Goldfarb-Shanno (BFGS) line-search optimization method.
 *
 * <p>Faithful Java port of QuantLib C++ v1.42.1
 * {@code ql/math/optimization/bfgs.hpp|cpp} (commit
 * {@code 099987f0ca2c11c505dc4348cdb9ce01a598e1e5}).
 *
 * <p>Adapted from Numerical Recipes in C, 2nd edition. The inverse-Hessian
 * is updated each iteration via the BFGS rank-2 formula; the search direction
 * is then {@code d = - H^{-1} g}. User has to provide a line-search method
 * and optimization end criteria.
 *
 * <p>As in C++, the inverse Hessian is kept between calls to {@link #minimize}. Use a new object for an unrelated
 * problem.
 *
 * @see <a href="http://en.wikipedia.org/wiki/BFGS_method">BFGS on Wikipedia</a>
 */
public class Bfgs extends LineSearchBasedMethod {

    /** Inverse of the Hessian, lazily allocated on the first iteration. */
    private Matrix inverseHessian_;

    //-- BFGS(const ext::shared_ptr<LineSearch>& lineSearch = ext::shared_ptr<LineSearch>())
    //-- : LineSearchBasedMethod(lineSearch) {}
    //-- in ql/math/optimization/bfgs.hpp:41
    public Bfgs() {
        this(null);
    }

    public Bfgs(final LineSearch lineSearch) {
        super(lineSearch);
    }

    //-- Array BFGS::getUpdatedDirection(const Problem& P, Real,
    //--                                 const Array& oldGradient)
    //-- in ql/math/optimization/bfgs.cpp:26
    @Override
    protected Array getUpdatedDirection(final Problem P, final double gold2, final Array oldGradient) {
        final int n = P.currentValue().size();

        if (inverseHessian_ == null || inverseHessian_.rows() == 0) {
            // first time in this update: identity
            inverseHessian_ = new Matrix(n, n);
            for (int i = 0; i < n; ++i)
                inverseHessian_.set(i, i, 1.0);
        }

        // diffGradient = lineSearch_->lastGradient() - oldGradient
        Array diffGradient = lineSearch_.lastGradient().sub(oldGradient);
        Array diffGradientWithHessianApplied = new Array(n);

        for (int i = 0; i < n; ++i) {
            double s = 0.0;
            for (int j = 0; j < n; ++j)
                s += inverseHessian_.get(i, j) * diffGradient.get(j);
            diffGradientWithHessianApplied.set(i, s);
        }

        double fac = 0.0, fae = 0.0, sumdg = 0.0, sumxi = 0.0;
        final Array searchDir = lineSearch_.searchDirection();
        for (int i = 0; i < n; ++i) {
            fac += diffGradient.get(i) * searchDir.get(i);
            fae += diffGradient.get(i) * diffGradientWithHessianApplied.get(i);
            final double dg = diffGradient.get(i);
            sumdg += dg * dg;
            final double xi = searchDir.get(i);
            sumxi += xi * xi;
        }

        // skip update if fac not sufficiently positive
        if (fac > Math.sqrt(1e-8 * sumdg * sumxi)) {
            fac = 1.0 / fac;
            final double fad = 1.0 / fae;

            // diffGradient = fac*searchDir - fad*diffGradientWithHessianApplied
            for (int i = 0; i < n; ++i) {
                diffGradient.set(i,
                        fac * searchDir.get(i) - fad * diffGradientWithHessianApplied.get(i));
            }

            // inverseHessian += fac*xi*xi^T - fad*(H*dg)(H*dg)^T + fae*dg*dg^T
            for (int i = 0; i < n; ++i) {
                for (int j = 0; j < n; ++j) {
                    double v = inverseHessian_.get(i, j);
                    v += fac * searchDir.get(i) * searchDir.get(j);
                    v -= fad * diffGradientWithHessianApplied.get(i)
                            * diffGradientWithHessianApplied.get(j);
                    v += fae * diffGradient.get(i) * diffGradient.get(j);
                    inverseHessian_.set(i, j, v);
                }
            }
        }
        // else: skip — C++ also silently skips ("FAC not sufficiently positive")

        // direction = - H^{-1} g
        final Array direction = new Array(n);
        final Array g = lineSearch_.lastGradient();
        for (int i = 0; i < n; ++i) {
            double s = 0.0;
            for (int j = 0; j < n; ++j)
                s -= inverseHessian_.get(i, j) * g.get(j);
            direction.set(i, s);
        }

        return direction;
    }
}
