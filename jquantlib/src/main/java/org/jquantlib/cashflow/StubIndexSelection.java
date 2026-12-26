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

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.indexes.IborIndex;

import java.util.List;

/**
 * Selection of the indexes that an Ibor coupon of an irregular period fixes on.
 *
 * <p>The candidates are complete indexes, each with its own conventions, fixings and forecast curve.
 * {@link IborLeg#withStubIndexSelection} applies the selection to the periods that its schedule marks as irregular.
 *
 * <p>C++: {@code StubIndexSelection}, v1.44.1 {@code ql/cashflows/stubiborcoupon.hpp:46-69}.
 */
public class StubIndexSelection {

    /** How the indexes are chosen among the candidates. */
    public enum Convention {
        /** The index whose maturity is closest to the end of the coupon; the shorter one if two are. */
        ClosestIndex,
        /** The two maturities around the end of the coupon, linearly in calendar days. */
        Interpolated
    }

    private final Convention convention_;
    private final List< IborIndex > indices_;

    /** The empty selection: irregular periods fix on the index of the leg. */
    public StubIndexSelection() {
        convention_ = Convention.ClosestIndex;
        indices_ = List.of();
    }

    public StubIndexSelection(final Convention convention, final List< ? extends IborIndex > indices) {
        QL.require(!indices.isEmpty(), "no candidate indices provided for stub index selection");
        for ( final IborIndex candidate : indices ) {
            QL.require(candidate != null, "null candidate index for stub index selection");
        }
        convention_ = convention;
        indices_ = List.copyOf(indices);
    }

    public boolean empty() {
        return indices_.isEmpty();
    }

    public Convention convention() {
        return convention_;
    }

    public List< IborIndex > indices() {
        return indices_;
    }

}
