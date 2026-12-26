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
package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;

/**
 * Base class for curves that are built on another one and also start where it does.
 * <p>
 * Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/yield/derivedtermstructure.hpp:35-116}.
 *
 * @see RelativeDerivedZeroYieldStructure the same for zero yields
 */
public abstract class RelativeDerivedYieldTermStructure extends DerivedYieldTermStructure< YieldTermStructure > {

    protected RelativeDerivedYieldTermStructure(final Handle< YieldTermStructure > originalCurve) {
        super(originalCurve);
    }

    @Override
    public Date referenceDate() {
        return originalCurve.currentLink().referenceDate();
    }

    @Override
    public Calendar calendar() {
        return originalCurve.currentLink().calendar();
    }

    @Override
    public int settlementDays() {
        return originalCurve.currentLink().settlementDays();
    }

}
