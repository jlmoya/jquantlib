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
 * Generalized Gauss-Laguerre integration of {@code f} from 0 to infinity, with weight function
 * {@code w(x;s) = x^s exp(-x)}, {@code s > -1}.
 */
public final class GaussLaguerreIntegration extends GaussianQuadrature {

    public GaussLaguerreIntegration(final int n) {
        this(n, 0.0);
    }

    public GaussLaguerreIntegration(final int n, final double s) {
        super(n, new GaussLaguerrePolynomial(s));
    }
}
