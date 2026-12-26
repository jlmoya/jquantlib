/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.cashflows;

import static org.junit.Assert.assertEquals;

import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.testsuite.experimental.catbonds.CatBondAdditionalTest;
import org.jquantlib.testsuite.instruments.AssetSwapTest;
import org.jquantlib.testsuite.instruments.BermudanSwaptionTest;
import org.jquantlib.testsuite.instruments.BondTest;
import org.jquantlib.testsuite.instruments.CPISwapTest;
import org.jquantlib.testsuite.instruments.ConstNotionalCrossCurrencySwapPricingTest;
import org.jquantlib.testsuite.instruments.CreditDefaultSwapTest;
import org.jquantlib.testsuite.instruments.SwapTest;
import org.jquantlib.testsuite.instruments.SwaptionAdditionalTest;
import org.jquantlib.testsuite.model.LiborMarketModelTest;
import org.jquantlib.testsuite.model.shortrate.ShortRateModelsTest;
import org.jquantlib.testsuite.termstructures.volatilities.OptionletStripperTest;
import org.jquantlib.testsuite.util.GlobalStateListener;
import org.junit.Test;
import org.junit.runner.JUnitCore;
import org.junit.runner.Request;
import org.junit.runner.Result;

/**
 * The cases of the C++ test suite that have their own expected values or limits for indexed coupons, run with
 * {@code IborCoupon::Settings::createIndexedCoupons()}. The same cases run with coupons at par in their own classes.
 */
public class IndexedCouponsTest {

    private static void run(final Class<?> suite, final String... cases) {
        IborCoupon.Settings.getInstance().createIndexedCoupons();
        for (final String name : cases) {
            final JUnitCore core = new JUnitCore();
            core.addListener(new GlobalStateListener());
            final Result result = core.run(Request.method(suite, name));
            assertEquals(suite.getSimpleName() + "." + name + ": " + result.getFailures(), 0,
                    result.getFailureCount());
            assertEquals(suite.getSimpleName() + "." + name + " has run", 1, result.getRunCount());
            assertEquals(suite.getSimpleName() + "." + name + " was skipped", 0, result.getIgnoreCount());
        }
    }

    @Test
    public void assetSwaps() {
        run(AssetSwapTest.class, "testImpliedValue", "testMarketASWSpread", "testGenericBondImplied",
                "testMASWWithGenericBond");
    }

    @Test
    public void bonds() {
        run(BondTest.class, "testCachedFloating");
        run(CatBondAdditionalTest.class, "testRiskFreeAgainstFloatingRateBond");
    }

    @Test
    public void swaps() {
        run(SwapTest.class, "testCachedValue");
        run(ConstNotionalCrossCurrencySwapPricingTest.class, "testFloatFixXCCYSwapPricing",
                "testFloatFloatXCCYSwapPricing", "testFixFloatXCCYSwapPricing");
        run(CPISwapTest.class, "consistency");
        run(CreditDefaultSwapTest.class, "testIsdaEngine");
    }

    @Test
    public void swaptions() {
        run(SwaptionAdditionalTest.class, "testCachedValue");
        run(BermudanSwaptionTest.class, "testCachedValues", "testCachedG2Values");
    }

    @Test
    public void models() {
        run(ShortRateModelsTest.class, "testCachedHullWhite", "testCachedHullWhiteFixedReversion",
                "testCachedHullWhite2", "testSwaps");
        run(LiborMarketModelTest.class, "testCapletPricing", "testSwaptionPricing");
    }

    @Test
    public void optionletStripper() {
        run(OptionletStripperTest.class, "testSwitchStrike");
    }
}
