/*
Copyright (C) 2009 John Martin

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

package org.jquantlib.termstructures;

import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;

public interface Bootstrap< Curve extends PiecewiseYieldCurve > {

    void calculate();

    void setup(Curve curve);

    /**
     * The bootstrap for a new curve, with the arguments of this one; C++ copies the bootstrap it is given. One that takes
     * part in a multi-curve bootstrap stays the same object.
     */
    default Bootstrap< Curve > copy() {
        return this;
    }
}
