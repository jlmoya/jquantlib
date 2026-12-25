/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.model.marketmodels.models;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.model.marketmodels.models.PiecewiseConstantAbcdVariance;
import org.jquantlib.model.marketmodels.models.PiecewiseConstantVariance;
import org.jquantlib.model.marketmodels.models.VolatilityInterpolationSpecifierAbcd;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * {@link VolatilityInterpolationSpecifierAbcd} against
 * {@code migration-harness/cpp/probes/models/marketmodels/volatility_interpolation_probe.cpp}.
 */
public class VolatilityInterpolationSpecifierTest {

    @Test
    public void testInterpolatedVariancesMatchCpp() {
        final ReferenceReader reference = ReferenceReader.load("models/marketmodels/volatility_interpolation");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final int period = in.getInt("period");
            final int offset = in.getInt("offset");
            final int bigRates = in.getInt("big_rates");
            final double[] smallTimes = new double[offset + period * bigRates + 1];
            for (int i = 0; i < smallTimes.length; i++) {
                smallTimes[i] = 0.5 * (i + 1.0);
            }
            final double[] bigTimes = new double[bigRates + 1];
            for (int j = 0; j <= bigRates; j++) {
                bigTimes[j] = smallTimes[offset + j * period];
            }
            final List<PiecewiseConstantAbcdVariance> originals = new ArrayList<>();
            final double[] scales = new double[bigRates];
            for (int i = 0; i < bigRates; i++) {
                originals.add(new PiecewiseConstantAbcdVariance(0.05 - 0.01 * i, 0.10 + 0.02 * i, 0.5 + 0.1 * i,
                        0.12 + 0.01 * i, i, bigTimes));
                scales[i] = 1.1 + 0.2 * i;
            }

            final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
            final VolatilityInterpolationSpecifierAbcd specifier =
                    new VolatilityInterpolationSpecifierAbcd(period, offset, originals, smallTimes);
            assertEquals(name, period, specifier.getPeriod());
            assertEquals(name, offset, specifier.getOffset());
            assertEquals(name, expected.getInt("big_rates"), specifier.getNoBigRates());
            assertEquals(name, expected.getInt("small_rates"), specifier.getNoSmallRates());
            check(name, expected, "original", specifier.originalVariances());
            check(name, expected, "interpolated", specifier.interpolatedVariances());
            specifier.setScalingFactors(scales);
            check(name, expected, "scaled", specifier.interpolatedVariances());
            specifier.setLastCapletVol(0.17);
            check(name, expected, "scaled_last_vol", specifier.interpolatedVariances());
            check(name, expected, "last_vol", new VolatilityInterpolationSpecifierAbcd(period, offset, originals,
                    smallTimes, 0.17).interpolatedVariances());
        }
    }

    private static void check(final String name, final JSONObject reference, final String key,
            final List<PiecewiseConstantVariance> actual) {
        final JSONArray expected = reference.getJSONArray(key);
        assertEquals(name + ", " + key, expected.length(), actual.size());
        for (int i = 0; i < actual.size(); i++) {
            final double[] variances = actual.get(i).variances();
            assertEquals(name + ", " + key, expected.getJSONArray(i).length(), variances.length);
            for (int step = 0; step < variances.length; step++) {
                final double value = expected.getJSONArray(i).getDouble(step);
                assertEquals(name + ", " + key + ", rate " + i + ", step " + step, value, variances[step],
                        Math.max(1e-14, 1e-12 * value));
            }
        }
    }
}
