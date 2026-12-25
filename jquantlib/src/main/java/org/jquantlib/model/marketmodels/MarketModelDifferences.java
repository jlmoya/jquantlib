/*
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2007 François du Vignaud
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.model.marketmodels;

import org.jquantlib.QL;
import org.jquantlib.math.matrixutilities.Matrix;

import java.util.Arrays;

/**
 * Differences between the volatilities of two market models with the same initial rates and evolution times.
 *
 * @see "ql/models/marketmodels/marketmodeldifferences.hpp"
 */
public final class MarketModelDifferences {

    private MarketModelDifferences() {
    }

    public static double[] rateVolDifferences(final MarketModel marketModel1, final MarketModel marketModel2) {
        final double[] maturities = sameTimes(marketModel1, marketModel2);

        final Matrix totalCovariance1 = marketModel1.totalCovariance(marketModel1.numberOfSteps() - 1);
        final Matrix totalCovariance2 = marketModel2.totalCovariance(marketModel2.numberOfSteps() - 1);

        final double[] result = new double[totalCovariance1.columns()];
        for ( int i = 0; i < result.length; ++i ) {
            final double diff = totalCovariance1.get(i, i) - totalCovariance2.get(i, i);
            result[i] = Math.sqrt(diff / maturities[i]);
        }
        return result;
    }

    public static double[] rateInstVolDifferences(final MarketModel marketModel1, final MarketModel marketModel2,
            final int index) {
        final double[] evolutionTimes = sameTimes(marketModel1, marketModel2);
        QL.ensure(index < marketModel1.evolution().numberOfSteps(),
                "the index given is greater than the number of steps");

        final double[] result = new double[evolutionTimes.length];
        double previousEvolutionTime = 0.0;
        for ( int i = 0; i < result.length; ++i ) {
            final double currentEvolutionTime = evolutionTimes[i];
            final double dt = currentEvolutionTime - previousEvolutionTime;
            final double diff = marketModel1.covariance(i).get(index, index)
                    - marketModel2.covariance(i).get(index, index);
            result[i] = Math.sqrt(diff / dt);
            previousEvolutionTime = currentEvolutionTime;
        }
        return result;
    }

    private static double[] sameTimes(final MarketModel marketModel1, final MarketModel marketModel2) {
        QL.ensure(Arrays.equals(marketModel1.initialRates(), marketModel2.initialRates()),
                "initialRates do not match");
        final double[] evolutionTimes = marketModel1.evolution().evolutionTimes();
        QL.ensure(Arrays.equals(evolutionTimes, marketModel2.evolution().evolutionTimes()),
                "Evolution times do not match");
        return evolutionTimes;
    }
}
