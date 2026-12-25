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

import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.QuantoVanillaOption;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;

/** Quanto engine for vanilla options: {@code QuantoEngine<VanillaOption, AnalyticEuropeanEngine>} in C++. */
public class QuantoVanillaEngine
        extends QuantoEngine< OneAssetOption.Arguments, QuantoVanillaOption.Results > {

    public QuantoVanillaEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > foreignRiskFreeRate,
            final Handle< BlackVolTermStructure > exchangeRateVolatility, final Handle< ? extends Quote > correlation) {
        super(process, foreignRiskFreeRate, exchangeRateVolatility, correlation, new OneAssetOption.ArgumentsImpl(),
                new QuantoVanillaOption.ResultsImpl());
    }

    @Override
    protected PricingEngine originalEngine(final GeneralizedBlackScholesProcess quantoProcess) {
        return new AnalyticEuropeanEngine(quantoProcess);
    }

    @Override
    protected void setQuantoResults(final double qvega, final double qrho, final double qlambda) {
        final QuantoVanillaOption.ResultsImpl r = (QuantoVanillaOption.ResultsImpl) results_;
        r.qvega = qvega;
        r.qrho = qrho;
        r.qlambda = qlambda;
    }
}
