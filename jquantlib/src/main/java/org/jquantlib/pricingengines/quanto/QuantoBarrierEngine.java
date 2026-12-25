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
/*
 Copyright (C) 2002, 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.pricingengines.quanto;

import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.QuantoBarrierOption;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.AnalyticBarrierEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;

/** Quanto engine for barrier options: {@code QuantoEngine<BarrierOption, AnalyticBarrierEngine>} in C++. */
public class QuantoBarrierEngine
        extends QuantoEngine< BarrierOption.Arguments, QuantoBarrierOption.Results > {

    public QuantoBarrierEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > foreignRiskFreeRate,
            final Handle< BlackVolTermStructure > exchangeRateVolatility, final Handle< ? extends Quote > correlation) {
        super(process, foreignRiskFreeRate, exchangeRateVolatility, correlation, new BarrierOption.ArgumentsImpl(),
                new QuantoBarrierOption.ResultsImpl());
    }

    @Override
    protected PricingEngine originalEngine(final GeneralizedBlackScholesProcess quantoProcess) {
        return new AnalyticBarrierEngine(quantoProcess);
    }

    @Override
    protected void copyArguments(final PricingEngine.Arguments originalArguments) {
        super.copyArguments(originalArguments);
        final BarrierOption.ArgumentsImpl from = (BarrierOption.ArgumentsImpl) arguments_;
        final BarrierOption.ArgumentsImpl to = (BarrierOption.ArgumentsImpl) originalArguments;
        to.barrierType = from.barrierType;
        to.barrier = from.barrier;
        to.rebate = from.rebate;
    }

    @Override
    protected void setQuantoResults(final double qvega, final double qrho, final double qlambda) {
        final QuantoBarrierOption.ResultsImpl r = (QuantoBarrierOption.ResultsImpl) results_;
        r.qvega = qvega;
        r.qrho = qrho;
        r.qlambda = qlambda;
    }
}
