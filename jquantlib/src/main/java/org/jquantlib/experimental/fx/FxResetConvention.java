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
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.TimeUnit;

/**
 * Convention for creating FX-reset observations from accrual dates.
 * <p>
 * With a non-zero fixing lag the calendar must not be empty. Instruments may replace an empty calendar by that of a
 * schedule.
 * <p>
 * C++: {@code FxResetConvention}, v1.44.1 {@code ql/experimental/fx/fxresetcashflows.hpp:56-78}.
 */
public record FxResetConvention(int fixingDays, Calendar fixingCalendar) {

    private static final String NO_CALENDAR = "an FX reset fixing calendar is required when fixing days are non-zero";

    public FxResetConvention() {
        this(0);
    }

    public FxResetConvention(final int fixingDays) {
        this(fixingDays, new Calendar());
    }

    /** The fixing observation of an FX value date. */
    public FxReset reset(final Date valueDate) {
        QL.require(!valueDate.isNull(), "null FX reset value date");
        QL.require(fixingDays == 0 || !fixingCalendar.empty(), NO_CALENDAR);
        final Date fixingDate =
                fixingDays == 0 ? valueDate : fixingCalendar.advance(valueDate, -fixingDays, TimeUnit.Days);
        return new FxReset(fixingDate, valueDate);
    }

    /** The FX spot value date of a fixing date. */
    public Date valueDate(final Date fixingDate) {
        QL.require(!fixingDate.isNull(), "null FX fixing date");
        QL.require(fixingDays == 0 || !fixingCalendar.empty(), NO_CALENDAR);
        return fixingDays == 0 ? fixingDate.clone() : fixingCalendar.advance(fixingDate, fixingDays, TimeUnit.Days);
    }
}
