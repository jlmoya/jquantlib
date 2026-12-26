/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.experimental.credit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.LatentModel;
import org.jquantlib.experimental.credit.RecursiveLossModel;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

/** A {@link RecursiveLossModel} can be built on a latent model with one factor and refuses wrong arguments. */
public class RecursiveLossModelSmokeTest {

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

    @Test
    public void recursiveLossModel_construction_singleBucket() {
        final var m = new RecursiveLossModel<GaussianCopulaPolicy>(oneFactorCLLM(5));
        assertNotNull(m);
    }

    @Test
    public void recursiveLossModel_construction_multiBucket() {
        final var m = new RecursiveLossModel<GaussianCopulaPolicy>(oneFactorCLLM(10), 25);
        assertNotNull(m);
    }

    @Test
    public void recursiveLossModel_rejectsNullModel() {
        try {
            new RecursiveLossModel<GaussianCopulaPolicy>(null, 1);
            fail("expected exception for null model");
        } catch (RuntimeException e) {
            // expected
        }
    }

    /** C++ takes it too; the losses are not numbers then, see LossModelsReferenceTest. */
    @Test
    public void recursiveLossModel_acceptsZeroBuckets() {
        assertNotNull(new RecursiveLossModel<GaussianCopulaPolicy>(oneFactorCLLM(3), 0));
    }
}
