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
 Copyright (C) 2026 Kyrylo Protsenko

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

package org.jquantlib.experimental.fx;

import java.util.List;

import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.util.Observable;
import org.jquantlib.util.Observer;
import org.jquantlib.util.WeakReferenceObservable;

/**
 * Gives the rate of an FX-reset observation.
 * <p>
 * C++: {@code FxResetPricer}, v1.44.1 {@code ql/experimental/fx/fxresetcashflows.hpp:81-87}.
 */
public abstract class FxResetPricer implements Observer, Observable {

    private final Observable delegatedObservable = new WeakReferenceObservable(this);

    public abstract double fxRate(FxReset reset);

    /**
     * Gives a pricer to all FX-reset cash flows of a leg.
     * <p>
     * C++: the function {@code setFxResetPricer}, v1.44.1 fxresetcashflows.cpp:243-250.
     */
    public static void setFxResetPricer(final Leg leg, final FxResetPricer pricer) {
        for ( final CashFlow cf : leg ) {
            if ( cf instanceof final FxResetCoupon coupon ) {
                coupon.setFxResetPricer(pricer);
            } else if ( cf instanceof final FxResetNotionalExchange exchange ) {
                exchange.setFxResetPricer(pricer);
            }
        }
    }

    //
    // implements Observer
    //

    @Override
    public void update() {
        notifyObservers();
    }

    //
    // implements Observable
    //

    @Override
    public final void addObserver(final Observer observer) {
        delegatedObservable.addObserver(observer);
    }

    @Override
    public final int countObservers() {
        return delegatedObservable.countObservers();
    }

    @Override
    public final void deleteObserver(final Observer observer) {
        delegatedObservable.deleteObserver(observer);
    }

    @Override
    public final void deleteObservers() {
        delegatedObservable.deleteObservers();
    }

    @Override
    public final List< Observer > getObservers() {
        return delegatedObservable.getObservers();
    }

    @Override
    public final void notifyObservers() {
        delegatedObservable.notifyObservers();
    }

    @Override
    public final void notifyObservers(final Object arg) {
        delegatedObservable.notifyObservers(arg);
    }
}
