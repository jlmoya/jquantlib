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
package org.jquantlib.math.integrals;

/**
 * Gauss-Jacobi quadrature on {@code [-1, 1]} with weight
 * {@code w(x; alpha, beta) = (1-x)^alpha * (1+x)^beta}.
 *
 * <p>Faithful Java port of {@code QuantLib::GaussJacobiIntegration}
 * ({@code ql/math/integrals/gaussianquadratures.hpp}).
 *
 */
public final class GaussJacobiIntegration extends GaussianQuadrature {

    public GaussJacobiIntegration(final int n, final double alpha, final double beta) {
        super(n, new GaussJacobiPolynomial(alpha, beta));
    }
}
