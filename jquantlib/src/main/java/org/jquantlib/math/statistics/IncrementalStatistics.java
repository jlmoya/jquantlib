/*
 Copyright (C) 2009 Ueli Hofstetter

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
 Copyright (C) 2003 Ferdinando Ametrano
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.math.statistics;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Statistics tool based on incremental accumulation
 * <p>
 * It can accumulate a set of data and return statistics (e.g: mean, variance, skewness, kurtosis, error estimation,
 * etc.)
 * <p>
 * C++ wraps {@code boost::accumulators}, and this class follows the estimators of Boost one by one: the variance is
 * iterative with a mean of its own, which stays accurate for samples far from zero, while skewness and kurtosis come
 * from raw moments, which do not. As in C++, constant data have no skewness and no kurtosis (NaN), and the variance is
 * NaN if the first sample has no weight.
 *
 * @author Ueli Hofstetter
 * @author Richard Gomes
 */
@QualityAssurance( quality = Quality.Q4_UNIT, reviewers = { "Richard Gomes" }, version = Version.V097 )
public class IncrementalStatistics extends GenericRiskStatistics {

    private static final String UNSUFFICIENT_SAMPLE_WEIGHT = "sampleWeight_= 0, unsufficient";
    private static final String UNSUFFICIENT_SAMPLE_NUMBER = "sample number <= 1, unsufficient";
    private static final String UNSUFFICIENT_SAMPLE_NUMBER_2 = "sample number <= 2, unsufficient";
    private static final String UNSUFFICIENT_SAMPLE_NUMBER_3 = "sample number <= 3, unsufficient";
    private static final String EMPTY_SAMPLE_SET = "empty sample set";
    private static final String INCOMPATIBLE_ARRAY_SIZES = "incompatible array sizes";

    private /*@Size*/ int samples_;
    private double weightSum_;

    /** Sums of {@code w x}, {@code w x^2}, {@code w x^3} and {@code w x^4}. */
    private double sum1_, sum2_, sum3_, sum4_;

    /** The mean that the variance is updated with; it differs from {@link #mean()} by rounding. */
    private double runningMean_;
    private double variance_;

    private double min_, max_;

    private /*@Size*/ int downsideSamples_;
    private double downsideWeightSum_;
    private double downsideSum2_;

    public IncrementalStatistics() {
        super();
        reset();
    }

    //
    // public methods
    //

    /**
     * number of samples collected
     */
    @Override
    public /*@Size*/ int samples() /*@ReadOnly*/ {
        return samples_;
    }

    /**
     * sum of data weights
     */
    @Override
    public /*@Real*/ double weightSum() /*@ReadOnly*/ {
        return weightSum_;
    }

    /**
     * returns the mean, defined as {@latex[ \langle x \rangle = \frac{\sum w_i x_i}{\sum w_i}. }
     */
    @Override
    public /*@Real*/ double mean() /*@ReadOnly*/ {
        QL.require(weightSum_ > 0.0, UNSUFFICIENT_SAMPLE_WEIGHT);
        return sum1_ / weightSum_;
    }

    /**
     * returns the variance, defined as
     * {@latex[ \frac{N}{N-1} \left\langle \left( x-\langle x \rangle \right)^2 \right\rangle. }
     */
    @Override
    public /*@Real*/ double variance() /*@ReadOnly*/ {
        QL.require(weightSum_ > 0.0, UNSUFFICIENT_SAMPLE_WEIGHT);
        QL.require(samples_ > 1, UNSUFFICIENT_SAMPLE_NUMBER);
        final double n = samples_;
        return n / (n - 1.0) * variance_;
    }

    /**
     * returns the standard deviation {@latex$ \sigma }, defined as the square root of the variance.
     */
    @Override
    public /*@Real*/ double standardDeviation() /*@ReadOnly*/ {
        return Math.sqrt(variance());
    }

    /**
     * returns the error estimate {@latex$ \epsilon }, defined as the square root of the ratio of the variance to the
     * number of samples.
     */
    @Override
    public /*@Real*/ double errorEstimate() /*@ReadOnly*/ {
        return Math.sqrt(variance() / samples_);
    }

    /**
     * returns the skewness, defined as
     * {@latex[ \frac{N^2}{(N-1)(N-2)} \frac{\left\langle \left( x-\langle x \rangle \right)^3 \right\rangle}{\sigma^3}.
     * } The above evaluates to 0 for a Gaussian distribution.
     */
    @Override
    public /*@Real*/ double skewness() /*@ReadOnly*/ {
        QL.require(samples_ > 2, UNSUFFICIENT_SAMPLE_NUMBER_2);
        final double n = samples_;
        final double r1 = n / (n - 2.0);
        final double r2 = (n - 1.0) / (n - 2.0);
        final double m1 = sum1_ / weightSum_;
        final double m2 = sum2_ / weightSum_;
        final double m3 = sum3_ / weightSum_;
        final double central2 = m2 - m1 * m1;
        return Math.sqrt(r1 * r2)
                * ((m3 - 3.0 * m2 * m1 + 2.0 * m1 * m1 * m1) / (central2 * Math.sqrt(central2)));
    }

    /**
     * returns the excess kurtosis, defined as
     * {@latex[ \frac{N^2(N+1)}{(N-1)(N-2)(N-3)} \frac{\left\langle \left(x-\langle x \rangle \right)^4
     * \right\rangle}{\sigma^4} - \frac{3(N-1)^2}{(N-2)(N-3)}. } The above evaluates to 0 for a Gaussian distribution.
     */
    @Override
    public /*@Real*/ double kurtosis() /*@ReadOnly*/ {
        QL.require(samples_ > 3, UNSUFFICIENT_SAMPLE_NUMBER_3);
        final double n = samples_;
        final double r1 = (n - 1.0) / (n - 2.0);
        final double r2 = (n + 1.0) / (n - 3.0);
        final double r3 = (n - 1.0) / (n - 3.0);
        final double m1 = sum1_ / weightSum_;
        final double m2 = sum2_ / weightSum_;
        final double m3 = sum3_ / weightSum_;
        final double m4 = sum4_ / weightSum_;
        final double central2 = m2 - m1 * m1;
        final double excess = (m4 - 4.0 * m3 * m1 + 6.0 * m2 * m1 * m1 - 3.0 * m1 * m1 * m1 * m1)
                / (central2 * central2) - 3.0;
        return ((3.0 + excess) * r2 - 3.0 * r3) * r1;
    }

    /**
     * returns the minimum sample value
     */
    @Override
    public /*@Real*/ double min() /*@ReadOnly*/ {
        QL.require(samples_ > 0, EMPTY_SAMPLE_SET);
        return min_;
    }

    /**
     * returns the maximum sample value
     */
    @Override
    public /*@Real*/ double max() /*@ReadOnly*/ {
        QL.require(samples_ > 0, EMPTY_SAMPLE_SET);
        return max_;
    }

    /**
     * number of negative samples collected
     */
    public /*@Size*/ int downsideSamples() /*@ReadOnly*/ {
        return downsideSamples_;
    }

    /**
     * sum of data weights for negative samples
     */
    public /*@Real*/ double downsideWeightSum() /*@ReadOnly*/ {
        return downsideWeightSum_;
    }

    /**
     * returns the downside variance, defined as
     * {@latex[ \frac{N}{N-1} \times \frac{ \sum_{i=1}^{N} \theta \times x_i^{2}}{ \sum_{i=1}^{N} w_i} }, where
     * {@latex$ \theta } = 0 if x > 0 and {@latex$ \theta } =1 if x <0
     */
    @Override
    public /*@Real*/ double downsideVariance() /*@ReadOnly*/ {
        QL.require(downsideWeightSum_ > 0.0, UNSUFFICIENT_SAMPLE_WEIGHT);
        QL.require(downsideSamples_ > 1, UNSUFFICIENT_SAMPLE_NUMBER);
        final double n = downsideSamples_;
        return n / (n - 1.0) * (downsideSum2_ / downsideWeightSum_);
    }

    /**
     * returns the downside deviation, defined as the square root of the downside variance.
     */
    @Override
    public /*@Real*/ double downsideDeviation() /*@ReadOnly*/ {
        return Math.sqrt(downsideVariance());
    }

    /**
     * adds a sequence of data to the set, with default weight
     */
    @Override
    public void addSequence(final double[] datum) {
        for ( int i = 0; i < datum.length; i++ ) {
            add(datum[i]);
        }
    }

    /**
     * adds a sequence of data to the set, each with its weight
     * <p>
     * weights must be positive or null
     */
    @Override
    public void addSequence(final double[] datum, final double[] weights) {
        QL.require(datum.length == weights.length, INCOMPATIBLE_ARRAY_SIZES);
        for ( int i = 0; i < datum.length; i++ ) {
            add(datum[i], weights[i]);
        }
    }

    /**
     * adds a sequence of data to the set, with default weight
     */
    @Override
    public void addSequence(final Array datum) {
        for ( int i = 0; i < datum.size(); i++ ) {
            add(datum.get(i));
        }
    }

    /**
     * adds a sequence of data to the set, each with its weight
     * <p>
     * weights must be positive or null
     */
    @Override
    public void addSequence(final Array datum, final Array weights) {
        QL.require(datum.size() == weights.size(), INCOMPATIBLE_ARRAY_SIZES);
        for ( int i = 0; i < datum.size(); i++ ) {
            add(datum.get(i), weights.get(i));
        }
    }

    @Override
    public void add(final /*@Real*/ double value) {
        add(value, 1.0);
    }

    /**
     * adds a datum to the set, possibly with a weight
     * <p>
     * weight must be positive or null
     */
    @Override
    public void add(final /*@Real*/ double value, final /*@Real*/ double weight) {
        if ( !(weight >= 0.0) ) {
            throw new LibraryException("negative weight (" + number(weight) + ") not allowed");
        }

        samples_++;
        weightSum_ += weight;
        final double square = value * value;
        sum1_ += value * weight;
        sum2_ += weight * square;
        sum3_ += weight * (square * value);
        sum4_ += weight * (square * square);

        final double before = weightSum_ - weight;
        runningMean_ = (runningMean_ * before + value * weight) / weightSum_;
        if ( samples_ > 1 ) {
            final double tmp = value - runningMean_;
            variance_ = variance_ * before / weightSum_ + tmp * tmp * weight / before;
        }

        min_ = Math.min(value, min_);
        max_ = Math.max(value, max_);

        if ( value < 0.0 ) {
            downsideSamples_++;
            downsideWeightSum_ += weight;
            downsideSum2_ += weight * square;
        }
    }

    /**
     * resets the data to a null set
     */
    @Override
    public void reset() {
        samples_ = 0;
        weightSum_ = 0.0;
        sum1_ = 0.0;
        sum2_ = 0.0;
        sum3_ = 0.0;
        sum4_ = 0.0;
        runningMean_ = 0.0;
        variance_ = 0.0;
        min_ = Double.POSITIVE_INFINITY;
        max_ = Double.NEGATIVE_INFINITY;
        downsideSamples_ = 0;
        downsideWeightSum_ = 0.0;
        downsideSum2_ = 0.0;
    }

}
