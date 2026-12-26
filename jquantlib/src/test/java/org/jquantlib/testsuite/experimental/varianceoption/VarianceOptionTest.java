/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.varianceoption;

import org.junit.Test;

/**
 * The test case of {@code test-suite/varianceoption.cpp}; {@link IntegralHestonVarianceOptionEngineTest} has its two
 * options and others.
 */
public class VarianceOptionTest {

    @Test
    public void testIntegralHeston() {
        final IntegralHestonVarianceOptionEngineTest delegate = new IntegralHestonVarianceOptionEngineTest();
        delegate.qlts_call_v0_2_0_T_1_5_K_0_05();
        delegate.qlts_put_v0_1_5_T_1_0_K_0_7();
    }
}
