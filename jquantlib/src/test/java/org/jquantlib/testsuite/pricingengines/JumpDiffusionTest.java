/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.pricingengines;

import org.junit.Test;

/** Port of {@code test-suite/jumpdiffusion.cpp}. The cases are in {@link JumpDiffusionEngineTest}. */
public class JumpDiffusionTest {

    @Test
    public void testMerton76() {
        // Reference: jumpdiffusion.cpp.
        new JumpDiffusionEngineTest().testMerton76();
    }

    @Test
    public void testGreeks() {
        // Reference: jumpdiffusion.cpp.
        new JumpDiffusionEngineTest().testGreeks();
    }
}
