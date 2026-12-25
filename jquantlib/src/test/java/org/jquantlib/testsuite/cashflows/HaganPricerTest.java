/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.cashflows;

import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.NumericHaganPricer;
import org.junit.Test;

/**
 * {@link AnalyticHaganPricer} and {@link NumericHaganPricer} against C++, for each model of the yield curve. The cases
 * of {@code test-suite/cms.cpp}, which compare the two with each other, are in {@link CmsTest}.
 */
public class HaganPricerTest {

    /**
     * 1e-8 relative: normal volatilities let the integral cross a rate of zero, where the G function is 0/0. Next to it
     * the prices of C++ itself move by up to 3.9e-7 when the curve changes by its last bit.
     */
    private static final double INTEGRAL_ACROSS_ZERO = 1e-8;

    @Test
    public void testAnalyticHaganPricer() {
        CmsPricerCases.check("Analytic ", 1e-12, (model, market) -> new AnalyticHaganPricer(market.volatility(),
                GFunctionFactory.YieldCurveModel.valueOf(model), market.reversion()));
    }

    @Test
    public void testNumericHaganPricer() {
        CmsPricerCases.check("Numeric ", INTEGRAL_ACROSS_ZERO, (model, market) -> new NumericHaganPricer(
                market.volatility(), GFunctionFactory.YieldCurveModel.valueOf(model), market.reversion()));
    }

    @Test
    public void testNumericHaganPricerWithPrecisionAndHardUpperLimit() {
        CmsPricerCases.check("Precise ", INTEGRAL_ACROSS_ZERO, (model, market) -> new NumericHaganPricer(
                market.volatility(), GFunctionFactory.YieldCurveModel.valueOf(model), market.reversion(),
                0.0, 1.0, 1.0e-10, 0.3));
    }
}
