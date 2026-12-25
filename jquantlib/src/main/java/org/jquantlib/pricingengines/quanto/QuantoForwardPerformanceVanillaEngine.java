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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.pricingengines.quanto;

import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.forward.ForwardPerformanceVanillaEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;

/**
 * Quanto engine for forward-start options on the performance: {@code QuantoEngine<ForwardVanillaOption,
 * ForwardPerformanceVanillaEngine<AnalyticEuropeanEngine>>} in C++.
 */
public class QuantoForwardPerformanceVanillaEngine extends QuantoForwardVanillaEngine {

    public QuantoForwardPerformanceVanillaEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > foreignRiskFreeRate,
            final Handle< BlackVolTermStructure > exchangeRateVolatility, final Handle< ? extends Quote > correlation) {
        super(process, foreignRiskFreeRate, exchangeRateVolatility, correlation);
    }

    @Override
    protected PricingEngine originalEngine(final GeneralizedBlackScholesProcess quantoProcess) {
        return new ForwardPerformanceVanillaEngine(quantoProcess);
    }
}
