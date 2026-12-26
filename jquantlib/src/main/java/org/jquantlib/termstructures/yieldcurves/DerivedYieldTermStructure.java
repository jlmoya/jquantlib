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
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;

/**
 * Base class for curves that are built on another one and have a reference date of their own. Day counter, last date and
 * extrapolation are those of the original curve.
 * <p>
 * Whether the original curve extrapolates is looked up when this one is built and again at every notification, which also
 * undoes an {@link #enableExtrapolation()} of this curve. Telling the original curve to extrapolate does not notify.
 * <p>
 * Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/yield/derivedtermstructure.hpp:10-87}. There the kind of curve is
 * a template argument; here {@link RelativeDerivedZeroYieldStructure} is the class for zero yields.
 *
 * @param <T> the kind of the original curve
 */
public abstract class DerivedYieldTermStructure< T extends YieldTermStructure > extends AbstractYieldTermStructure {

    protected final Handle< T > originalCurve;

    /** For a curve that overrides {@link #referenceDate()}. */
    protected DerivedYieldTermStructure(final Handle< T > originalCurve) {
        super();
        this.originalCurve = originalCurve;
        this.originalCurve.addObserver(this);
        setupExtrapolation();
    }

    protected DerivedYieldTermStructure(final Handle< T > originalCurve, final Date referenceDate) {
        super(referenceDate);
        this.originalCurve = originalCurve;
        this.originalCurve.addObserver(this);
        setupExtrapolation();
    }

    protected DerivedYieldTermStructure(final Handle< T > originalCurve, final int settlementDays,
            final Calendar calendar) {
        super(settlementDays, calendar);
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
