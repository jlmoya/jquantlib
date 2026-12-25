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
 Copyright (C) 2006, 2014 Ferdinando Ametrano
 Copyright (C) 2006 François du Vignaud
 Copyright (C) 2006, 2007 StatPro Italia srl
*/

package org.jquantlib.instruments;

import org.jquantlib.cashflow.Leg;

import java.util.List;

/** A long position in a cap and a short position in a floor on the coupons of a floating-rate leg. */
public class Collar extends CapFloor {

    public Collar(final Leg floatingLeg, final List</*@Rate*/ Double > capRates,
            final List</*@Rate*/ Double > floorRates) {
        super(CapFloor.Type.Collar, floatingLeg, capRates, floorRates);
    }
}
