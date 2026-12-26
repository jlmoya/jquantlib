/*
 Copyright (C) 2008 Andreas Gaida
 Copyright (C) 2008 Ralph Schreyer
 Copyright (C) 2008, 2019 Klaus Spanderen

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.methods.finitedifferences.meshers;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.math.distributions.InverseNonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.integrals.GaussLobattoIntegral;
import org.jquantlib.math.interpolations.LinearInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.processes.HestonProcess;

/**
 * One-dimensional grid mesher for the variance part of the Heston model.
 * <p>
 * Java port of v1.42.1
 * {@code ql/methods/finitedifferences/meshers/fdmhestonvariancemesher.{hpp,cpp}}.
 * <p>
 * Builds a 1D variance mesh based on the non-central chi-squared distribution
 * of the Heston CIR variance process, averaging over {@code tAvgSteps} time
 * slices. If the distribution inversion fails, falls back to a uniform mesh
 * centered on the long-run variance.
 *
 * @author Phase 2m Track B port
 */
public class FdmHestonVarianceMesher extends Fdm1dMesher {

    private final double volaEstimate;

    public FdmHestonVarianceMesher(final int size,
                                    final HestonProcess process,
                                    final double maturity) {
        this(size, process, maturity, 10, 0.0001, 1.0);
    }

    public FdmHestonVarianceMesher(final int size,
                                    final HestonProcess process,
                                    final double maturity,
                                    final int tAvgSteps,
                                    final double epsilon) {
        this(size, process, maturity, tAvgSteps, epsilon, 1.0);
    }

    public FdmHestonVarianceMesher(final int size,
                                    final HestonProcess process,
                                    final double maturity,
                                    final int tAvgSteps,
                                    final double epsilon,
                                    final double mixingFactor) {
        super(size);

        final double kappa     = process.kappa();
        final double theta     = process.theta();
        final double sigma     = process.sigma();
        final double v0        = process.v0();
        final double mixSigma  = sigma * mixingFactor;
        final double df        = 4.0 * theta * kappa / (mixSigma * mixSigma);

        final double[] vGrid = new double[size];
        final double[] pGrid = new double[size];
        try {
            // the values with their probabilities, of all times
            final List<double[]> grid = new ArrayList<>(size * tAvgSteps);
            for (int l = 1; l <= tAvgSteps; ++l) {
                final double t = (maturity * l) / tAvgSteps;
                final double ekt = JQuantMath.exp(-kappa * t);
                final double ncp = 4 * kappa * ekt / (mixSigma * mixSigma * (1 - ekt)) * v0;
                final double k = mixSigma * mixSigma * (1 - ekt) / (4 * kappa);
                final InverseNonCentralCumulativeChiSquareDistribution inverse =
                        new InverseNonCentralCumulativeChiSquareDistribution(df, ncp, 100, 1e-8);
                final NonCentralCumulativeChiSquareDistribution distribution =
                        new NonCentralCumulativeChiSquareDistribution(df, ncp);

                final double qMin = 0.0;
                final double qMax = CppMath.max(v0, k * inverse.op(1 - epsilon));
                final double minVStep = (qMax - qMin) / (50 * size);

                double p = 0.0;
                double vTmp = qMin;
                grid.add(new double[] {qMin, epsilon});
                for (int i = 1; i < size; ++i) {
                    p += (1 - epsilon - p) / (size - i);
                    final double vx = CppMath.max(vTmp + minVStep, k * inverse.op(p));
                    p = distribution.op(vx / k);
                    vTmp = vx;
                    grid.add(new double[] {vx, p});
                }
            }
            QL.require(grid.size() == size * tAvgSteps, "something wrong with the grid size");
            grid.sort(Comparator.<double[]>comparingDouble(a -> a[0]).thenComparingDouble(a -> a[1]));

            for (int i = 0; i < size; ++i) {
                final int b = (i * grid.size()) / size;
                final int e = ((i + 1) * grid.size()) / size;
                for (int j = b; j < e; ++j) {
                    vGrid[i] += grid.get(j)[0] / (e - b);
                    pGrid[i] += grid.get(j)[1] / (e - b);
                }
            }
        } catch (final LibraryException e) {
            // the distribution does not converge: a uniform mesh around the mean
            final double vol = mixSigma * Math.sqrt(theta / (2 * kappa));
            final double upperBound = CppMath.max(v0 + 4 * vol, theta + 4 * vol);
            final double lowerBound = CppMath.max(0.0, CppMath.min(v0 - 4 * vol, theta - 4 * vol));
            for (int i = 0; i < size; ++i) {
                pGrid[i] = i / (size - 1.0);
                vGrid[i] = lowerBound + i * (upperBound - lowerBound) / (size - 1.0);
            }
        }

        final double skewHint = (kappa != 0.0) ? CppMath.max(1.0, mixSigma / kappa) : 1.0;

        Arrays.sort(pGrid);
        final LinearInterpolation variance = new LinearInterpolation(new Array(pGrid), new Array(vGrid));
        this.volaEstimate = new GaussLobattoIntegral(100000, 1e-4).op(p -> Math.sqrt(variance.op(p, true)),
                pGrid[0], pGrid[size - 1]) * JQuantMath.pow(skewHint, 1.5);

        for (int i = 1; i < size; ++i) {
            if (vGrid[i - 1] <= v0 && vGrid[i] >= v0) {
                if (Math.abs(vGrid[i - 1] - v0) < Math.abs(vGrid[i] - v0)) {
                    vGrid[i - 1] = v0;
                } else {
                    vGrid[i] = v0;
                }
            }
        }

        System.arraycopy(vGrid, 0, this.locations, 0, size);
        for (int i = 0; i < size - 1; ++i) {
            dplus[i]      = vGrid[i + 1] - vGrid[i];
            dminus[i + 1] = dplus[i];
        }
        dplus[size - 1] = Constants.NULL_REAL;
        dminus[0]       = Constants.NULL_REAL;
    }

    public FdmHestonVarianceMesher(final int size, final HestonProcess process, final double maturity,
            final int tAvgSteps) {
        this(size, process, maturity, tAvgSteps, 0.0001, 1.0);
    }

    /** Estimated average volatility (sqrt of variance) over the grid. */
    public double volaEstimate() {
        return volaEstimate;
    }
}
