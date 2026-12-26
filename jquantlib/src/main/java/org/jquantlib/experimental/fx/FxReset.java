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
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;

/**
 * Contractual observation used to reset a cross-currency notional.
 * <p>
 * C++: {@code FxReset}, v1.44.1 {@code ql/experimental/fx/fxresetcashflows.hpp:42-53}.
 *
 * @param fixingDate the date on which the FX rate is observed
 * @param valueDate  the settlement date of that observation, normally the boundary of the accrual period
 */
public record FxReset(Date fixingDate, Date valueDate) {

    public FxReset {
        QL.require(!fixingDate.isNull(), "null FX reset fixing date");
        QL.require(!valueDate.isNull(), "null FX reset value date");
        if ( !(fixingDate.le(valueDate)) ) {
            throw new LibraryException("FX reset fixing date (" + fixingDate + ") cannot be after its value date ("
                    + valueDate + ")");
        }
        fixingDate = fixingDate.clone();
        valueDate = valueDate.clone();
    }

    @Override
    public Date fixingDate() {
        return fixingDate.clone();
    }

    @Override
    public Date valueDate() {
        return valueDate.clone();
    }
}
