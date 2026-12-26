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
        // Phase 5e.5b-CFC-d-9 body-fill — delegate to the canonical
        // implementation in JumpDiffusionEngineTest. The C++ test
        // {@code jumpdiffusion.cpp::testMerton76} is reproduced verbatim
        // (Haug 108-row table) in JumpDiffusionEngineTest#testMerton76.
        new JumpDiffusionEngineTest().testMerton76();
    }

    @Test
    public void testGreeks() {
        // Phase 5e.5b-CFC-d-9 body-fill — delegate to the canonical
        // implementation in JumpDiffusionEngineTest. The C++ test
        // {@code jumpdiffusion.cpp::testGreeks} (parametric grid +
        // numerical-derivative perturbations) is reproduced in
        // JumpDiffusionEngineTest#testGreeks.
        new JumpDiffusionEngineTest().testGreeks();
    }
}
