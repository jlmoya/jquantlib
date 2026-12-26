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

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Netted notional exchange of an FX-resetting leg: the notional of the previous reset is given back, and that of the
 * current one is paid out.
 * <p>
 * C++: {@code FxResetNotionalExchange}, v1.44.1 {@code ql/experimental/fx/fxresetcashflows.{hpp,cpp}}.
 */
public class FxResetNotionalExchange extends CashFlow {

    private final Date paymentDate;
    private final double constantLegNotional;
    private final FxReset previousReset;
    private final FxReset currentReset;
    private FxResetPricer fxResetPricer;

    /**
     * @param previousReset null at the start of the leg
     * @param currentReset  null at its end
     */
    public FxResetNotionalExchange(final Date paymentDate, final double constantLegNotional,
            final FxReset previousReset, final FxReset currentReset) {
        QL.require(!paymentDate.isNull(), "null payment date");
        QL.require(previousReset != null || currentReset != null, "at least one of the reset dates must be given");
        this.paymentDate = paymentDate.clone();
        this.constantLegNotional = constantLegNotional;
        this.previousReset = previousReset;
        this.currentReset = currentReset;
    }

    @Override
    public Date date() {
        return Dates.copy(paymentDate);
    }

    @Override
    public double amount() {
        QL.require(fxResetPricer != null, "no FX reset pricer set; the exchange amount is available only "
                + "after assigning an FX reset pricer");
        double amount = 0.0;
        if ( previousReset != null ) {
            amount += constantLegNotional * fxResetPricer.fxRate(previousReset);
        }
        if ( currentReset != null ) {
            amount -= constantLegNotional * fxResetPricer.fxRate(currentReset);
        }
        return amount;
    }

    public double constantLegNotional() {
        return constantLegNotional;
    }

    /** null for the first exchange of a leg */
    public FxReset previousReset() {
        return previousReset;
    }

    /** null for the last exchange of a leg */
    public FxReset currentReset() {
        return currentReset;
    }

    /** null until one is set */
    public FxResetPricer fxResetPricer() {
        return fxResetPricer;
    }

    public void setFxResetPricer(final FxResetPricer pricer) {
        if ( fxResetPricer != null ) {
            unregisterWith(fxResetPricer);
        }
        fxResetPricer = pricer;
        if ( fxResetPricer != null ) {
            registerWith(fxResetPricer);
        }
        update();
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< FxResetNotionalExchange > v =
                (pv != null) ? pv.visitor(FxResetNotionalExchange.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }
}
