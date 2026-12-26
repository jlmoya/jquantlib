/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2026 Colin Alberts

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.math.optimization;

import java.util.Arrays;

import org.jquantlib.QL;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.CholeskyDecomposition;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Evolution strategy with adaptation of the covariance matrix (CMA-ES), a global optimizer without derivatives.
 *
 * <p>It is the usual (mu/mu_w, lambda) strategy with positive weights. Reference: N. Hansen, The CMA Evolution Strategy: A
 * Tutorial, 2016, arXiv:1604.00772.
 *
 * <p>The result is the best point of all generations. Where the constraint is not a box, it can be a point that the constraint
 * refuses: after ten samples that are not feasible the last one is moved into the box only.
 *
 * <p>Port of {@code QuantLib::Cmaes} (v1.44.1 ql/math/optimization/cmaes.{hpp,cpp}).
 */
public class Cmaes extends OptimizationMethod {

    /** Samples that are not feasible before one is moved into the box. */
    private static final int MAX_RESAMPLE = 10;
    /** The size of the search distribution at which the search ends. */
    private static final double DEGENERATE_SCALE = 1e-12;
    private static final double PIVOT_FLOOR = Math.sqrt(Constants.QL_EPSILON);

    private final Configuration configuration_;
    private final MersenneTwisterUniformRng rng_;

    public Cmaes() {
        this(new Configuration());
    }

    /** @param configuration is copied */
    public Cmaes(final Configuration configuration) {
        this.configuration_ = new Configuration(configuration);
        this.rng_ = new MersenneTwisterUniformRng(configuration_.seed);
    }

    public Configuration configuration() {
        return configuration_;
    }

    @Override
    public EndCriteria.Type minimize(final Problem P, final EndCriteria endCriteria) {
        final EndCriteria.Type[] ecType = { EndCriteria.Type.None };
        P.reset();

        final int n = P.currentValue().size();
        QL.require(n >= 1, "CMA-ES needs at least one dimension");
        final int lambda = configuration_.populationSize != 0 ? configuration_.populationSize
                : (int) (4 + Math.floor(3.0 * JQuantMath.log(n)));
        QL.require(lambda >= 2, "CMA-ES population size must be at least 2");
        final int mu = lambda / 2;

        final Array weights = new Array(mu);
        for ( int i = 0; i < mu; ++i ) {
            weights.set(i, JQuantMath.log((lambda + 1.0) / 2.0) - JQuantMath.log(i + 1));
        }
        weights.divAssign(weights.accumulate());

        final double muEff = 1.0 / weights.dotProduct(weights);
        final double cSigma = (muEff + 2.0) / (n + muEff + 5.0);
        final double dSigma = 1.0 + 2.0 * CppMath.max(0.0, Math.sqrt((muEff - 1.0) / (n + 1.0)) - 1.0) + cSigma;
        final double cc = (4.0 + muEff / n) / (n + 4.0 + 2.0 * muEff / n);
        final double c1 = 2.0 / ((n + 1.3) * (n + 1.3) + muEff);
        final double cMu = CppMath.min(1.0 - c1, 2.0 * (muEff - 2.0 + 1.0 / muEff) / ((n + 2.0) * (n + 2.0) + muEff));
        final double chiN = Math.sqrt(n) * (1.0 - 1.0 / (4.0 * n) + 1.0 / (21.0 * n * n));
        final double pSigmaGain = Math.sqrt(cSigma * (2.0 - cSigma) * muEff);
        final double pCovGain = Math.sqrt(cc * (2.0 - cc) * muEff);

        Array mean = (configuration_.initialMean.size() == 0 ? P.currentValue() : configuration_.initialMean).clone();
        QL.require(mean.size() == n, "initial mean size does not match problem dimension");
        double sigma = configuration_.sigma;

        Matrix C = new Matrix(n, n);
        for ( int i = 0; i < n; ++i ) {
            C.set(i, i, 1.0);
        }
        Array pSigma = new Array(n);
        Array pCov = new Array(n);

        // the bounds of the configuration come before those of the constraint
        final Array lo = configuration_.lowerBound.size() == 0 ? P.constraint().lowerBound(P.currentValue())
                : configuration_.lowerBound;
        final Array up = configuration_.upperBound.size() == 0 ? P.constraint().upperBound(P.currentValue())
                : configuration_.upperBound;
        QL.require(lo.size() == n && up.size() == n, "bound size does not match problem dimension");

        Array bestX = mean;
        double bestF = Constants.QL_MAX_REAL;

        final InverseCumulativeNormal icn = new InverseCumulativeNormal();
        final Array[] xSamples = new Array[lambda];
        final Array[] ySamples = new Array[lambda];
        final double[] fSamples = new double[lambda];

        int g = 0;
        final int[] statState = { 0 };
        double fOld = Constants.QL_MAX_REAL;

        while ( !endCriteria.checkMaxIterations(g, ecType) ) {
            final Matrix L = factor(C);

            for ( int k = 0; k < lambda; ++k ) {
                Array x = null;
                Array y = null;
                boolean feasible = false;
                for ( int attempt = 0; attempt < MAX_RESAMPLE && !feasible; ++attempt ) {
                    final Array z = new Array(n);
                    for ( int i = 0; i < n; ++i ) {
                        z.set(i, icn.op(rng_.nextReal()));
                    }
                    y = L.mul(z);
                    x = mean.add(y.mul(sigma));
                    feasible = P.constraint().test(x) && isInside(x, lo, up);
                }

                // the mean and the covariance follow the sample as it was drawn
                ySamples[k] = y;
                if ( feasible ) {
                    xSamples[k] = x;
                    fSamples[k] = P.value(x);
                } else {
                    final Array clamped = new Array(n);
                    for ( int i = 0; i < n; ++i ) {
                        final double xi = x.get(i);
                        clamped.set(i, xi < lo.get(i) ? lo.get(i) : up.get(i) < xi ? up.get(i) : xi);
                    }
                    final Array excess = x.sub(clamped);
                    xSamples[k] = clamped;
                    fSamples[k] = P.value(clamped) + excess.dotProduct(excess);
                }
            }

            final int[] order = order(fSamples);

            final Array yw = new Array(n);
            for ( int i = 0; i < mu; ++i ) {
                yw.addAssign(ySamples[order[i]].mul(weights.get(i)));
            }
            mean = mean.add(yw.mul(sigma));

            if ( fSamples[order[0]] < bestF ) {
                bestF = fSamples[order[0]];
                bestX = xSamples[order[0]];
            }

            pSigma = pSigma.mul(1.0 - cSigma).add(forwardSubstitution(L, yw).mul(pSigmaGain));
            final double pSigmaNorm = Math.sqrt(pSigma.dotProduct(pSigma));
            final double hSigmaLHS = pSigmaNorm / Math.sqrt(1.0 - JQuantMath.pow(1.0 - cSigma, 2.0 * (g + 1)));
            final double hSigma = hSigmaLHS < (1.4 + 2.0 / (n + 1.0)) * chiN ? 1.0 : 0.0;
            pCov = pCov.mul(1.0 - cc).add(yw.mul(hSigma * pCovGain));
            final double deltaH = (1.0 - hSigma) * cc * (2.0 - cc);

            final Matrix rankMu = new Matrix(n, n);
            for ( int i = 0; i < mu; ++i ) {
                final Array y = ySamples[order[i]];
                rankMu.addAssign(y.outerProduct(y).mul(weights.get(i)));
            }
            C = C.mul(1.0 - c1 - cMu)
                    .add(pCov.outerProduct(pCov).add(C.mul(deltaH)).mul(c1))
                    .add(rankMu.mul(cMu));

            sigma = sigma * JQuantMath.exp((cSigma / dSigma) * (pSigmaNorm / chiN - 1.0));

            double maxVariance = 0.0;
            for ( int i = 0; i < n; ++i ) {
                maxVariance = CppMath.max(maxVariance, C.get(i, i));
            }
            if ( sigma * Math.sqrt(maxVariance) < DEGENERATE_SCALE ) {
                ecType[0] = EndCriteria.Type.StationaryFunctionValue;
                break;
            }
            if ( endCriteria.checkStationaryFunctionValue(fOld, bestF, statState, ecType) ) {
                break;
            }

            fOld = bestF;
            ++g;
        }

        P.setCurrentValue(bestX);
        P.setFunctionValue(bestF);
        return ecType[0];
    }

    /**
     * The factor of the covariance matrix. A direction whose pivot is not above the floor has collapsed. The numbers below that
     * pivot were divided by it, so they are set to zero, and the direction keeps the variance of the floor only.
     */
    private static Matrix factor(final Matrix C) {
        final Matrix L = CholeskyDecomposition.CholeskyDecomposition(C, true);
        for ( int i = 0; i < L.rows(); ++i ) {
            if ( !(L.get(i, i) > PIVOT_FLOOR) ) {
                L.set(i, i, PIVOT_FLOOR);
                for ( int j = i + 1; j < L.rows(); ++j ) {
                    L.set(j, i, 0.0);
                }
            }
        }
        return L;
    }

    private static boolean isInside(final Array x, final Array lo, final Array up) {
        for ( int i = 0; i < x.size(); ++i ) {
            if ( !(x.get(i) >= lo.get(i) && x.get(i) <= up.get(i)) ) {
                return false;
            }
        }
        return true;
    }

    /**
     * The indices from the lowest value to the highest. Equal values keep their order, which {@code std::sort} leaves open.
     * Values that are not a number are last.
     */
    private static int[] order(final double[] values) {
        final Integer[] order = new Integer[values.length];
        Arrays.setAll(order, i -> i);
        // the sum with zero makes the two zeros equal
        Arrays.sort(order, (a, b) -> Double.compare(values[a] + 0.0, values[b] + 0.0));
        return Arrays.stream(order).mapToInt(Integer::intValue).toArray();
    }

    /** The solution {@code t} of {@code L t = b} for a lower triangular matrix. */
    private static Array forwardSubstitution(final Matrix L, final Array b) {
        final Array t = new Array(b.size());
        for ( int i = 0; i < b.size(); ++i ) {
            double dot = 0.0;
            for ( int k = 0; k < i; ++k ) {
                dot += L.get(i, k) * t.get(k);
            }
            t.set(i, (b.get(i) - dot) / L.get(i, i));
        }
        return t;
    }

    /** What the search starts from. The methods change the object and return it. */
    public static final class Configuration {

        /** Samples in a generation; 0 stands for {@code 4 + floor(3 ln(n))}. */
        public int populationSize = 0;
        /** The first step size, in the units of the arguments. */
        public double sigma = 0.3;
        /** 0 stands for a seed from the clock. */
        public long seed = 0L;
        /** Without elements, the bounds are those of the constraint. */
        public Array lowerBound = new Array(0);
        public Array upperBound = new Array(0);
        /** Without elements, the start is that of the problem. */
        public Array initialMean = new Array(0);

        public Configuration() {
        }

        private Configuration(final Configuration other) {
            this.populationSize = other.populationSize;
            this.sigma = other.sigma;
            this.seed = other.seed;
            this.lowerBound = other.lowerBound.clone();
            this.upperBound = other.upperBound.clone();
            this.initialMean = other.initialMean.clone();
        }

        public Configuration withPopulationSize(final int n) {
            this.populationSize = n;
            return this;
        }

        public Configuration withSigma(final double s) {
            QL.require(s > 0.0, "sigma must be positive");
            this.sigma = s;
            return this;
        }

        public Configuration withSeed(final long s) {
            this.seed = s;
            return this;
        }

        public Configuration withBounds(final Array lo, final Array up) {
            this.lowerBound = lo.clone();
            this.upperBound = up.clone();
            return this;
        }

        public Configuration withInitialMean(final Array m) {
            this.initialMean = m.clone();
            return this;
        }
    }
}
