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

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;

/**
 * Base class for zero yields that are built on another curve and start where it does. It takes the same things from the
 * original curve, at the same moments, as {@link RelativeDerivedYieldTermStructure}.
 * <p>
 * Mirrors {@code RelativeDerivedYieldTermStructure<ZeroYieldStructure>} of C++ QuantLib v1.44.1
 * ({@code ql/termstructures/yield/derivedtermstructure.hpp}).
 */
public abstract class RelativeDerivedZeroYieldStructure extends ZeroYieldStructure {

    protected final Handle< YieldTermStructure > originalCurve;

    protected RelativeDerivedZeroYieldStructure(final Handle< YieldTermStructure > originalCurve) {
        super();
        this.originalCurve = originalCurve;
        this.originalCurve.addObserver(this);
        setupExtrapolation();
    }

    @Override
    public DayCounter dayCounter() {
        return originalCurve.currentLink().dayCounter();
    }

    @Override
    public Date maxDate() {
        return originalCurve.currentLink().maxDate();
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

    @Override
    public void update() {
        setupExtrapolation();
        super.update();
    }

    private void setupExtrapolation() {
        if ( originalCurve.empty() ) {
            return;
        }
        if ( originalCurve.currentLink().allowsExtrapolation() ) {
            enableExtrapolation();
        } else {
            disableExtrapolation();
        }
    }

}
