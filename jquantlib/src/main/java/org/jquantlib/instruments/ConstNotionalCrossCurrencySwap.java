/*
 Copyright (C) 2026 Jose Moya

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
 Copyright (C) 2016 Quaternion Risk Management Ltd
 Copyright (C) 2025 Paolo D'Elia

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

package org.jquantlib.instruments;

import java.util.List;

import org.jquantlib.cashflow.Leg;
import org.jquantlib.currencies.Currency;
import org.jquantlib.pricingengines.GenericEngine;

/**
 * Generic constant-notional cross-currency swap: the notionals do not change and are exchanged at inception and at
 * maturity.
 * <p>
 * The first leg holds the pay-currency cashflows and the second leg holds the receive-currency cashflows.
 * <p>
 * C++: {@code ConstNotionalCrossCurrencySwap}, v1.44.1 {@code ql/instruments/constnotionalcrosscurrencyswap.hpp}.
 *
 * @author Jose Moya
 * @category instruments
 */
public class ConstNotionalCrossCurrencySwap extends CrossCurrencySwap {

    /** The first leg is paid, the second is received. */
    public ConstNotionalCrossCurrencySwap(final Leg firstLeg, final Currency firstLegCcy, final Leg secondLeg,
            final Currency secondLegCcy) {
        super(firstLeg, firstLegCcy, secondLeg, secondLegCcy);
    }

    /** The {@code payer} flags give each leg's direction and {@code currencies} its denomination. */
    public ConstNotionalCrossCurrencySwap(final List< Leg > legs, final boolean[] payer,
            final List< Currency > currencies) {
        super(legs, payer, currencies);
    }

    /** For derived classes that build their legs themselves. */
    protected ConstNotionalCrossCurrencySwap(final int legs) {
        super(legs);
    }

    //
    // inner interfaces
    //

    public interface Arguments extends CrossCurrencySwap.Arguments { /* marking interface */
    }

    public interface Results extends CrossCurrencySwap.Results { /* marking interface */
    }

    //
    // inner classes
    //

    static public class ArgumentsImpl extends CrossCurrencySwap.ArgumentsImpl
            implements ConstNotionalCrossCurrencySwap.Arguments { /* nothing more */
    }

    static public class ResultsImpl extends CrossCurrencySwap.ResultsImpl
            implements ConstNotionalCrossCurrencySwap.Results { /* nothing more */
    }

    static public abstract class EngineImpl
            extends GenericEngine< ConstNotionalCrossCurrencySwap.Arguments, ConstNotionalCrossCurrencySwap.Results > {

        protected EngineImpl() {
            super(new ConstNotionalCrossCurrencySwap.ArgumentsImpl(), new ConstNotionalCrossCurrencySwap.ResultsImpl());
        }

        protected EngineImpl(final ConstNotionalCrossCurrencySwap.ArgumentsImpl arguments,
                final ConstNotionalCrossCurrencySwap.ResultsImpl results) {
            super(arguments, results);
        }
    }
}
