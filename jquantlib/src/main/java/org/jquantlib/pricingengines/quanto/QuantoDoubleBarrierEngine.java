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

package org.jquantlib.pricingengines.quanto;

import org.jquantlib.experimental.barrieroption.DoubleBarrierOption;
import org.jquantlib.experimental.barrieroption.QuantoDoubleBarrierOption;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.AnalyticDoubleBarrierEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;

/**
 * Quanto engine for double-barrier options: {@code QuantoEngine<DoubleBarrierOption, AnalyticDoubleBarrierEngine>} in
 * C++.
 */
public class QuantoDoubleBarrierEngine
        extends QuantoEngine< DoubleBarrierOption.Arguments, DoubleBarrierOption.Results > {

    public QuantoDoubleBarrierEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > foreignRiskFreeRate,
            final Handle< BlackVolTermStructure > exchangeRateVolatility, final Handle< ? extends Quote > correlation) {
        super(process, foreignRiskFreeRate, exchangeRateVolatility, correlation, new DoubleBarrierOption.ArgumentsImpl(),
                new ResultsImpl());
    }

    @Override
    protected PricingEngine originalEngine(final GeneralizedBlackScholesProcess quantoProcess) {
        return new AnalyticDoubleBarrierEngine(quantoProcess);
    }

    @Override
    protected void copyArguments(final PricingEngine.Arguments originalArguments) {
        super.copyArguments(originalArguments);
        final DoubleBarrierOption.ArgumentsImpl from = (DoubleBarrierOption.ArgumentsImpl) arguments_;
        final DoubleBarrierOption.ArgumentsImpl to = (DoubleBarrierOption.ArgumentsImpl) originalArguments;
        to.barrierType = from.barrierType;
        to.barrier_lo = from.barrier_lo;
        to.barrier_hi = from.barrier_hi;
        to.rebate = from.rebate;
    }

    @Override
    protected void setQuantoResults(final double qvega, final double qrho, final double qlambda) {
        final ResultsImpl r = (ResultsImpl) results_;
        r.qvega = qvega;
        r.qrho = qrho;
        r.qlambda = qlambda;
    }

    private static class ResultsImpl extends DoubleBarrierOption.ResultsImpl
            implements QuantoDoubleBarrierOption.QuantoResults {

        private double qvega = Constants.NULL_REAL;
        private double qrho = Constants.NULL_REAL;
        private double qlambda = Constants.NULL_REAL;

        @Override
        public double qvega() {
            return qvega;
        }

        @Override
        public double qrho() {
            return qrho;
        }

        @Override
        public double qlambda() {
            return qlambda;
        }

        @Override
        public void reset() {
            super.reset();
            qvega = qrho = qlambda = Constants.NULL_REAL;
        }
    }
}
