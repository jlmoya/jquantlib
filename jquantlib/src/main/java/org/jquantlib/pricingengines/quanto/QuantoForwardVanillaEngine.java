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

import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.QuantoForwardVanillaOption;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.forward.ForwardVanillaEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;

/**
 * Quanto engine for forward-start options: {@code QuantoEngine<ForwardVanillaOption,
 * ForwardVanillaEngine<AnalyticEuropeanEngine>>} in C++.
 */
public class QuantoForwardVanillaEngine
        extends QuantoEngine< ForwardVanillaOption.Arguments, QuantoForwardVanillaOption.Results > {

    public QuantoForwardVanillaEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > foreignRiskFreeRate,
            final Handle< BlackVolTermStructure > exchangeRateVolatility, final Handle< ? extends Quote > correlation) {
        super(process, foreignRiskFreeRate, exchangeRateVolatility, correlation, new ForwardVanillaOption.ArgumentsImpl(),
                new QuantoForwardVanillaOption.ResultsImpl());
    }

    @Override
    protected PricingEngine originalEngine(final GeneralizedBlackScholesProcess quantoProcess) {
        return new ForwardVanillaEngine(quantoProcess);
    }

    @Override
    protected void copyArguments(final PricingEngine.Arguments originalArguments) {
        super.copyArguments(originalArguments);
        final ForwardVanillaOption.ArgumentsImpl from = (ForwardVanillaOption.ArgumentsImpl) arguments_;
        final ForwardVanillaOption.ArgumentsImpl to = (ForwardVanillaOption.ArgumentsImpl) originalArguments;
        to.moneyness = from.moneyness;
        to.resetDate = from.resetDate;
    }

    @Override
    protected void setQuantoResults(final double qvega, final double qrho, final double qlambda) {
        final QuantoForwardVanillaOption.ResultsImpl r = (QuantoForwardVanillaOption.ResultsImpl) results_;
        r.qvega = qvega;
        r.qrho = qrho;
        r.qlambda = qlambda;
    }
}
