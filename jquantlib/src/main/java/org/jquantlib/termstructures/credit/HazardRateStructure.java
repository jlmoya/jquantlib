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

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
*/
/*
 Copyright (C) 2008 Jose Aparicio
 Copyright (C) 2008 Chris Kenyon
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2008 StatPro Italia srl
 Copyright (C) 2009 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.termstructures.credit;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.annotation.Natural;
import org.jquantlib.lang.annotation.Time;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.integrals.GaussChebyshevIntegration;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;

import java.util.List;

/**
 * Hazard-rate term structure — Java port of QuantLib v1.44.1 {@code HazardRateStructure}
 * ({@code ql/termstructures/credit/hazardratestructure.{hpp,cpp}}).
 *
 * <p>Abstract adapter on {@link DefaultProbabilityTermStructure}; subclasses
 * implement {@link #hazardRateImpl(double)} and survival probability / default density are derived.
 *
 * <p>Hazard rates are defined with annual frequency and continuous compounding.
 */
public abstract class HazardRateStructure extends DefaultProbabilityTermStructure {

    private static final GaussChebyshevIntegration INTEGRAL = new GaussChebyshevIntegration(48);

    public HazardRateStructure(final DayCounter dayCounter) {
        super(dayCounter);
    }

    public HazardRateStructure(final DayCounter dayCounter, final List< Handle< Quote > > jumps,
            final List< Date > jumpDates) {
        super(dayCounter, jumps, jumpDates);
    }

    public HazardRateStructure(final Date referenceDate, final Calendar cal, final DayCounter dayCounter) {
        super(referenceDate, cal, dayCounter);
    }

    public HazardRateStructure(final Date referenceDate, final Calendar cal, final DayCounter dayCounter,
            final List< Handle< Quote > > jumps, final List< Date > jumpDates) {
        super(referenceDate, cal, dayCounter, jumps, jumpDates);
    }

    public HazardRateStructure(final @Natural int settlementDays, final Calendar cal, final DayCounter dayCounter) {
        super(settlementDays, cal, dayCounter);
    }

    public HazardRateStructure(final @Natural int settlementDays, final Calendar cal, final DayCounter dayCounter,
            final List< Handle< Quote > > jumps, final List< Date > jumpDates) {
        super(settlementDays, cal, dayCounter, jumps, jumpDates);
    }

    /**
     * Derived classes must implement this. Mirrors C++ pure-virtual {@code hazardRateImpl(Time)}.
     */
    @Override
    protected double hazardRateImpl(final @Time double t) {
        throw new LibraryException("hazardRateImpl() must be implemented by a class derived from HazardRateStructure");
    }

    /**
     * {@code exp(-integral of h from 0 to t)} by numerical integration, which might be slow and inaccurate; derived
     * classes should override it if they can do better.
     */
    @Override
    protected double survivalProbabilityImpl(final @Time double t) {
        // the quadrature integrates over [-1, 1], hence the change of variable and the factor t/2
        return JQuantMath.exp(-INTEGRAL.op(x -> hazardRateImpl((x + 1.0) * t / 2.0)) * t / 2.0);
    }

    /**
     * Inline definition mirrors C++ {@code hazardRateImpl(t) * survivalProbabilityImpl(t)}.
     */
    @Override
    protected double defaultDensityImpl(final @Time double t) {
        return hazardRateImpl(t) * survivalProbabilityImpl(t);
    }
}
