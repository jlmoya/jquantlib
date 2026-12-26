/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.methods.finitedifferences.utilities;

import java.util.Arrays;

import org.jquantlib.QL;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.interpolations.MonotonicNaturalCubicInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.termstructures.volatilities.SmileSection;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Risk-neutral terminal density implied by a {@link SmileSection} through the Breeden-Litzenberger identity.
 * <p>
 * C++ v1.44.1: {@code ql/methods/finitedifferences/utilities/smilesectionrndcalculator.{hpp,cpp}}.
 * <p>
 * {@link #pdf(double, double)} and {@link #cdf(double, double)} read the smile directly, so {@code nStrikes} and
 * {@code nStd} affect {@link #invcdf(double, double)} only. The latter tabulates log-moneyness over the normal quantile
 * {@code z = Phi^-1(P(S <= K))}, which is linear for a lognormal law and stays well conditioned in the wings. The table
 * ends at {@code nStd} on both sides, or where the smile stops to price; {@code invcdf} stays at its ends beyond.
 * <p>
 * All abscissae are in log-moneyness: {@code pdf}/{@code cdf} take {@code x = log(S)}, and {@code invcdf} returns
 * {@code log(K)}.
 *
 * @author Jose Moya
 */
public class SmileSectionRNDCalculator implements RiskNeutralDensityCalculator {

    private static final int DEFAULT_STRIKES = 200;
    private static final double DEFAULT_STD = 8.0;

    private final SmileSection smile;
    private final int nStrikes;
    private final double nStd;
    private final InverseCumulativeNormal inverseNormal = new InverseCumulativeNormal();

    private boolean initialized = false;
    private double forward;
    private double zMin;
    private double zMax;
    private MonotonicNaturalCubicInterpolation quantileFn;

    //
    // public constructors
    //

    public SmileSectionRNDCalculator(final SmileSection smile) {
        this(smile, DEFAULT_STRIKES, DEFAULT_STD);
    }

    /**
     * @param smile    the smile section the density is read off; {@code invcdf} needs its ATM level — wrap it in an
     *                 {@code AtmSmileSection} if it has none
     * @param nStrikes number of grid points laid out for the quantile function; at least 4
     * @param nStd     half-width of the grid in normal quantiles; must be positive
     */
    public SmileSectionRNDCalculator(final SmileSection smile, final int nStrikes, final double nStd) {
        QL.require(smile != null, "null SmileSection");
        QL.require(nStrikes >= 4, "at least 4 strikes required, got " + nStrikes);
        if ( !(nStd > 0.0) ) {
            throw new LibraryException("nStd must be positive, got " + number(nStd));
        }
        this.smile = smile;
        this.nStrikes = nStrikes;
        this.nStd = nStd;
    }

    public SmileSectionRNDCalculator(final SmileSection smile, final int nStrikes) {
        this(smile, nStrikes, DEFAULT_STD);
    }

    //
    // private methods
    //

    private void checkTime(final double t) {
        final double tRef = smile.exerciseTime();
        if ( !(Closeness.isCloseEnough(t, tRef)) ) {
            throw new LibraryException("SmileSectionRNDCalculator: requested t=" + number(t)
                    + " does not match smile exercise time " + number(tRef));
        }
    }

    /**
     * P(S > K) for a call, P(S <= K) for a put, so that the small probability of a wing is never the difference of two
     * numbers close to one. The gap follows the strike, since the grid can span decades.
     */
    private double tailProbability(final double strike, final Option.Type type) {
        final double gap = Math.max(Math.abs(strike), Constants.QL_EPSILON) * 2.0e-6;
        return Math.min(Math.max(smile.digitalOptionPrice(strike, type, 1.0, gap), 0.0), 1.0);
    }

    /** The normal quantile of P(S <= K) at log-moneyness {@code x}, or NaN where the smile has no usable probability. */
    private double normalQuantileAt(final double x) {
        final double strike = forward * JQuantMath.exp(x);
        if ( !Double.isFinite(strike) || strike <= 0.0 ) {
            return Double.NaN;
        }
        final boolean lower = x <= 0.0;
        final double p = tailProbability(strike, lower ? Option.Type.Put : Option.Type.Call);
        if ( !(p > 0.0 && p < 1.0) ) {
            return Double.NaN;
        }
        final double z = lower ? inverseNormal.op(p) : -inverseNormal.op(p);
        return Double.isFinite(z) ? z : Double.NaN;
    }

    /**
     * Log-moneyness of the quantile {@code target}, or of the last one on its side that the smile still prices. The step
     * doubles while the target is out of reach: one that suits a low ATM volatility cannot cross fat wings.
     */
    private double edge(final double target, final double zAtm, final double firstStep) {
        final int maxSteps = 200;
        final double xTol = 1.0e-12;
        final double direction = target > zAtm ? 1.0 : -1.0;
        double x = 0.0;
        double step = firstStep;
        for ( int i = 0; i < maxSteps; ++i ) {
            final double trial = x + direction * step;
            final double z = normalQuantileAt(trial);
            if ( Double.isNaN(z) ) {
                // past where the smile still prices
                step *= 0.5;
                if ( step < xTol ) {
                    break;
                }
                continue;
            }
            if ( direction > 0.0 ? z >= target : z <= target ) {
                return bisect(target, Math.min(x, trial), Math.max(x, trial), xTol);
            }
            x = trial;
            step *= 2.0;
        }
        return x;
    }

    private double bisect(final double target, final double from, final double to, final double xTol) {
        double lo = from;
        double hi = to;
        while ( hi - lo > xTol ) {
            final double mid = 0.5 * (lo + hi);
            if ( mid <= lo || mid >= hi ) {
                break;
            }
            final double z = normalQuantileAt(mid);
            QL.require(!Double.isNaN(z), "SmileSectionRNDCalculator: could not refine a tail quantile");
            if ( z < target ) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5 * (lo + hi);
    }

    private static double[] linspace(final double lo, final double hi, final int n) {
        final double[] v = new double[n];
        for ( int i = 0; i < n; ++i ) {
            v[i] = lo + (hi - lo) * i / (n - 1);
        }
        return v;
    }

    /**
     * The quantiles at {@code xs} with their log-moneynesses, without the points that do not increase the quantile: a
     * spline needs strictly increasing abscissae.
     */
    private double[][] sample(final double[] xs) {
        final double dedupTol = 1.0e-12;
        final double[] zs = new double[xs.length];
        final double[] kept = new double[xs.length];
        int n = 0;
        double last = -Constants.QL_MAX_REAL;
        for ( final double x : xs ) {
            final double z = normalQuantileAt(x);
            if ( z > last + dedupTol ) {
                zs[n] = z;
                kept[n++] = x;
                last = z;
            }
        }
        return new double[][] { Arrays.copyOf(zs, n), Arrays.copyOf(kept, n) };
    }

    private static MonotonicNaturalCubicInterpolation spline(final double[][] points) {
        return new MonotonicNaturalCubicInterpolation(new Array(points[0]), new Array(points[1]));
    }

    /**
     * Builds the table of quantiles and its spline, once. A first pass locates the map with nodes that are uniform in
     * log-moneyness; the second one places them uniformly in the quantile, which is where the callers of
     * {@code invcdf} look.
     */
    private void initialize() {
        if ( initialized ) {
            return;
        }

        forward = smile.atmLevel();
        QL.require(forward != Constants.NULL_REAL,
                "SmileSectionRNDCalculator: smile->atmLevel() returned Null<Real>(); "
                        + "wrap with AtmSmileSection to supply one");

        final double logStd = smile.volatility(forward) * Math.sqrt(smile.exerciseTime());
        if ( !(logStd > 0.0) ) {
            throw new LibraryException(
                    "SmileSectionRNDCalculator: non-positive at-the-money volatility " + number(logStd));
        }
        final double zAtm = normalQuantileAt(0.0);
        QL.require(!Double.isNaN(zAtm),
                "SmileSectionRNDCalculator: could not determine the quantile at the forward");

        final double xMax = edge(nStd, zAtm, 0.5 * logStd);
        final double xMin = edge(-nStd, zAtm, 0.5 * logStd);
        QL.require(xMax > xMin, "SmileSectionRNDCalculator: could not bracket the quantile range; "
                + "the smile returns no usable tail probability");

        final int maxCoarseNodes = 100;
        final double[][] located = sample(linspace(xMin, xMax, Math.min(maxCoarseNodes, nStrikes)));
        final int nLocated = located[0].length;
        QL.require(nLocated >= 4, "SmileSectionRNDCalculator: too few usable quantile points (" + nLocated
                + ") in the locating pass");

        final MonotonicNaturalCubicInterpolation coarse = spline(located);
        final double[] nodes = linspace(located[0][0], located[0][nLocated - 1], nStrikes);
        for ( int i = 0; i < nodes.length; ++i ) {
            nodes[i] = coarse.op(nodes[i]);
        }
        final double[][] table = sample(nodes);
        final int n = table[0].length;
        QL.require(n >= 4,
                "SmileSectionRNDCalculator: too few usable quantile points (" + n + ") after deduplication");

        quantileFn = spline(table);
        zMin = table[0][0];
        zMax = table[0][n - 1];
        initialized = true;
    }

    //
    // implements RiskNeutralDensityCalculator
    //

    /**
     * Density of {@code log(S)} at {@code x}. This does not touch the quantile grid.
     */
    @Override
    public double pdf(final double x, final double t) {
        checkTime(t);
        final double s = JQuantMath.exp(x);
        return s * smile.density(s, 1.0, 1.0e-4);
    }

    /**
     * Cumulative probability that {@code log(S)} is at or below {@code x}.
     */
    @Override
    public double cdf(final double x, final double t) {
        checkTime(t);
        final double k = JQuantMath.exp(x);
        // the ATM level may be missing, and is not needed for more than the choice of the tail
        final double atm = smile.atmLevel();
        if ( atm != Constants.NULL_REAL && k <= atm ) {
            return tailProbability(k, Option.Type.Put);
        }
        return 1.0 - tailProbability(k, Option.Type.Call);
    }

    /**
     * Quantile of {@code log(S)} at probability {@code p}.
     * <p>
     * The order of the checks matters and mirrors C++: the exercise time is validated first, then the grid is built
     * (which is where a missing ATM level is reported), and only then is {@code p} range-checked.
     */
    @Override
    public double invcdf(final double p, final double t) {
        checkTime(t);
        initialize();
        if ( !(p > 0.0 && p < 1.0) ) {
            throw new LibraryException("p must be in (0, 1), got " + number(p));
        }
        final double z = Math.min(Math.max(inverseNormal.op(p), zMin), zMax);
        return JQuantMath.log(forward) + quantileFn.op(z);
    }

    //
    // public convenience overloads at the smile's own exercise time
    //

    public double pdf(final double x) {
        return pdf(x, smile.exerciseTime());
    }

    public double cdf(final double x) {
        return cdf(x, smile.exerciseTime());
    }

    public double invcdf(final double p) {
        return invcdf(p, smile.exerciseTime());
    }
}
