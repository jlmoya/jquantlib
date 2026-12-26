/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.experimental.credit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.HomogeneousPoolLossModel;
import org.jquantlib.experimental.credit.InhomogeneousPoolLossModel;
import org.jquantlib.experimental.credit.LatentModel;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

/**
 * {@link HomogeneousPoolLossModel} and {@link InhomogeneousPoolLossModel} can be built on a latent model with one
 * factor and refuse models with more factors.
 */
public class PoolLossModelSmokeTest {

    private static ConstantLossLatentModel<GaussianCopulaPolicy> oneFactorCLLM(final int n) {
        final List<List<Double>> factorWeights = new ArrayList<>();
        final double w = Math.sqrt(0.20);
        for (int i = 0; i < n; ++i) {
            factorWeights.add(new ArrayList<>(Collections.singletonList(w)));
        }
        final List<Double> recoveries = new ArrayList<>(n);
        for (int i = 0; i < n; ++i) {
            recoveries.add(0.40);
        }
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(factorWeights);
        return new ConstantLossLatentModel<>(factorWeights, recoveries, copula,
                LatentModel.IntegrationType.GaussianQuadrature);
    }

    private static ConstantLossLatentModel<GaussianCopulaPolicy> twoFactorCLLM(final int n) {
        final List<List<Double>> factorWeights = new ArrayList<>();
        for (int i = 0; i < n; ++i) {
            final List<Double> row = new ArrayList<>();
            row.add(0.3);
            row.add(0.4);
            factorWeights.add(row);
        }
        final List<Double> recoveries = new ArrayList<>(n);
        for (int i = 0; i < n; ++i) {
            recoveries.add(0.40);
        }
        final GaussianCopulaPolicy copula = new GaussianCopulaPolicy(factorWeights);
        return new ConstantLossLatentModel<>(factorWeights, recoveries, copula,
                LatentModel.IntegrationType.GaussianQuadrature);
    }

    @Test
    public void homogeneousPoolLossModel_construction_oneFactor() {
        final var m = new HomogeneousPoolLossModel<GaussianCopulaPolicy>(oneFactorCLLM(5), 10);
        assertNotNull(m);
    }

    @Test
    public void inhomogeneousPoolLossModel_construction_oneFactor() {
        final var m = new InhomogeneousPoolLossModel<GaussianCopulaPolicy>(oneFactorCLLM(5), 20);
        assertNotNull(m);
    }

    @Test
    public void homogeneousPoolLossModel_rejectsMultifactor() {
        try {
            new HomogeneousPoolLossModel<>(twoFactorCLLM(5), 10);
            fail("expected IllegalStateException for multifactor model");
        } catch (RuntimeException e) {
            // expected — see C++ "Inhomogeneous model not implemented for multifactor"
            // (the message is shared between both pool defs)
        }
    }

    @Test
    public void inhomogeneousPoolLossModel_rejectsMultifactor() {
        try {
            new InhomogeneousPoolLossModel<>(twoFactorCLLM(5), 10);
            fail("expected IllegalStateException for multifactor model");
        } catch (RuntimeException e) {
            // expected
        }
    }
}
