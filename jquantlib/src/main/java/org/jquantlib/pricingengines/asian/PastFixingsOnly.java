/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2003 Ferdinando Ametrano
 Copyright (C) 2003 RiskMap srl
 Copyright (C) 2007 StatPro Italia srl
*/

package org.jquantlib.pricingengines.asian;

import org.jquantlib.lang.exceptions.LibraryException;

/**
 * Thrown by the Monte Carlo engines for discrete-averaging Asian options when no fixing is left to simulate, C++'s
 * {@code detail::PastFixingsOnly}.
 */
public final class PastFixingsOnly extends LibraryException {
    private static final long serialVersionUID = 1L;

    public PastFixingsOnly() {
        super("all fixings are in the past");
    }
}
