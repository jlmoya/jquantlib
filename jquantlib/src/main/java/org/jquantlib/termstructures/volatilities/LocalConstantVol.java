/*
 Copyright (C) 2008 Richard Gomes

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
 Copyright (C) 2002, 2003, 2004 Ferdinando Ametrano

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

package org.jquantlib.termstructures.volatilities;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Local constant volatility, no time dependence, no asset dependence
 * <p>
 * This class implements the LocalVolatilityTermStructure interface for a constant local volatility (no time/asset
 * dependence). Local volatility and Black volatility are the same when volatility is at most time dependent, so this
 * class is basically a proxy for BlackVolatilityTermStructure.
 *
 * @author Richard Gomes
 */
public class LocalConstantVol extends LocalVolTermStructure {

    private final Handle< Quote > volatility;
    private final DayCounter dayCounter;

    public LocalConstantVol(final Date referenceDate, final /*@Volatility*/ double volatility,
            final DayCounter dayCounter) {
        super(referenceDate);
        this.volatility = new Handle< Quote >(new SimpleQuote(volatility));
        this.dayCounter = dayCounter;
    }

    public LocalConstantVol(final Date referenceDate, final Handle< Quote > volatility, final DayCounter dayCounter) {
        super(referenceDate);
        this.volatility = volatility;
        this.dayCounter = dayCounter;

        this.volatility.addObserver(this);
    }

    public LocalConstantVol(final int settlementDays, final Calendar cal, final /*@Volatility*/ double volatility,
            final DayCounter dayCounter) {
        super(settlementDays, cal);
        this.volatility = new Handle< Quote >(new SimpleQuote(volatility));
        this.dayCounter = dayCounter;
    }

    public LocalConstantVol(final int settlementDays, final Calendar cal, final Handle< Quote > volatility,
            final DayCounter dayCounter) {
        super(settlementDays, cal);
        this.volatility = volatility;
        this.dayCounter = dayCounter;
        this.volatility.addObserver(this);
    }

    @Override
    public final DayCounter dayCounter() {
        return dayCounter;
    }

    public final Date maxDate() {
        return Date.maxDate();
    }

    @Override
    public final /*@Real*/ double minStrike() {
        return Constants.QL_MIN_REAL;
    }

    @Override
    public final /*@Real*/ double maxStrike() {
        return Constants.QL_MAX_REAL;
    }

    @Override
    protected final /*@Volatility*/ double localVolImpl(final /*@Time*/ double maturity,
            final /*@Real*/ double strike) {
        return this.volatility.currentLink().value();
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< LocalConstantVol > v = (pv != null) ? pv.visitor(LocalConstantVol.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
