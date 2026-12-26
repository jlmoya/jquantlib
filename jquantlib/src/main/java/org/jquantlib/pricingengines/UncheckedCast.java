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
package org.jquantlib.pricingengines;

import org.jquantlib.QL;

/**
 * The cast of the engines and instruments of C++ which use the result of {@code ext::dynamic_pointer_cast} without
 * looking at it: when the object is of another class, the pointer is null and Boost refuses to use it.
 */
public final class UncheckedCast {

    private UncheckedCast() {
    }

    public static <T> T to(final Class<T> type, final Object object) {
        QL.require(type.isInstance(object), "Boost assertion failed: px != 0");
        return type.cast(object);
    }
}
