/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.cashflows;

import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.junit.Test;

/**
 * {@link LinearTsrPricer} against C++, for each way to choose the integration bounds. The cases of
 * {@code test-suite/cms.cpp}, which compare it with the Hagan pricers, are in {@link CmsTest}.
 */
public class LinearTsrPricerTest {

    @Test
    public void testLinearTsrPricer() {
        CmsPricerCases.check("Linear ", 1e-12, (strategy, market) -> new LinearTsrPricer(market.volatility(),
                market.reversion(), new Handle<YieldTermStructure>(), settings(strategy), null));
    }

    private static LinearTsrPricer.Settings settings(final String strategy) {
        final LinearTsrPricer.Settings settings = new LinearTsrPricer.Settings();
        return switch (strategy) {
            case "default" -> settings;
            case "rate bound" -> settings.withRateBound(0.001, 0.2);
            case "stddevs" -> settings.withBSStdDevs(3.0);
            case "stddevs bounded" -> settings.withBSStdDevs(4.0, 0.01, 0.08);
            case "price" -> settings.withPriceThreshold(1.0e-8);
            case "price bounded" -> settings.withPriceThreshold(1.0e-4, 0.01, 0.08);
            case "vega" -> settings.withVegaRatio(0.01);
            case "vega bounded" -> settings.withVegaRatio(0.05, 0.01, 0.08);
            default -> throw new IllegalArgumentException(strategy);
        };
    }
}
