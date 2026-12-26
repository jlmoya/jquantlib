/*
 Copyright (C) 2008 Daniel Kong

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
 Copyright (C) 2005 Joseph Wang
 Copyright (C) 2005, 2006 Theo Boafo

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

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.math.Constants;
import org.jquantlib.time.Date;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * @author Daniel Kong
 */
public class Callability extends Event {

    private final Price price;
    private final Type type;
    private final Date date;
    public Callability(final Price price, final Type type, final Date date) {
        this.price = price;
        this.type = type;
        this.date = date.clone();
    }

    @Override
    public Date date() {
        return date.clone();
    }

    public Price price() {
        QL.require(price != null, "no price given");
        return price;
    }

    public Type type() {
        return type;
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< Callability > v = (pv != null) ? pv.visitor(Callability.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

    public enum Type {Call, Put}

    public static class Price {

        private final double amount;
        private final Type type;

        public Price() {
            this(Constants.NULL_REAL, Type.Clean);
        }

        public Price(final double amount, final Type type) {
            this.amount = amount;
            this.type = type;
        }

        public double amount() {
            QL.require(isValid(), "no amount given");
            return amount;
        }

        public Type type() {
            return type;
        }

        public boolean isValid() {
            return amount != Constants.NULL_REAL;
        }

        public enum Type {Dirty, Clean}

    }

}
