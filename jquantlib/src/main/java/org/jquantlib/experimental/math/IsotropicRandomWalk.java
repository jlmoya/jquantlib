/*
 Copyright (C) 2015 Andres Hernandez
 Copyright (C) 2026 JQuantLib migration contributors.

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

package org.jquantlib.experimental.math;

import org.jquantlib.QL;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.transcendental.JQuantMath;

import java.util.Arrays;

/**
 * Isotropic random walk.
 *
 * <p>The radius of a step is drawn from the given distribution; its direction is a point on the surface of the
 * {@code dim}-dimensional sphere. The weights turn the sphere into an ellipsoid.
 *
 * <p>Port of {@code ql/experimental/math/isotropicrandomwalk.hpp}.
 */
public class IsotropicRandomWalk {

    /** The distribution of the radius, drawn from an engine. */
    @FunctionalInterface
    public interface RadiusDistribution {
        double draw(StandardRandomEngine engine);
    }

    private final StandardRandomEngine engine_;
    private final RadiusDistribution distribution_;
    private final MersenneTwisterUniformRng rng_;
    private double[] weights_;
    private int dim_;

    public IsotropicRandomWalk(final StandardRandomEngine engine, final RadiusDistribution distribution,
            final int dim) {
        this(engine, distribution, dim, new double[0], 0);
    }

    public IsotropicRandomWalk(final StandardRandomEngine engine, final RadiusDistribution distribution, final int dim,
            final double[] weights) {
        this(engine, distribution, dim, weights, 0);
    }

    /**
     * @param weights one weight for each dimension; none for weights of one
     * @param seed    the seed for the direction; zero for a seed that is different every time
     */
    public IsotropicRandomWalk(final StandardRandomEngine engine, final RadiusDistribution distribution, final int dim,
            final double[] weights, final long seed) {
        this.engine_ = engine;
        this.distribution_ = distribution;
        this.rng_ = new MersenneTwisterUniformRng(seed);
        if ( weights.length == 0 ) {
            setDimension(dim);
        } else {
            setDimension(dim, weights);
        }
    }

    /** Sets the dimension, with weights of one. */
    public final void setDimension(final int dim) {
        final double[] ones = new double[dim];
        Arrays.fill(ones, 1.0);
        setDimension(dim, ones);
    }

    public final void setDimension(final int dim, final double[] weights) {
        QL.require(dim == weights.length, "Invalid weights");
        this.dim_ = dim;
        this.weights_ = weights.clone();
    }

    /**
     * Weights in proportion to the distance between the bounds. The steps are not limited to the bounds.
     */
    public final void setDimension(final int dim, final Array lowerBound, final Array upperBound) {
        QL.require(dim == lowerBound.size(), "Incompatible dimension and lower bound");
        QL.require(dim == upperBound.size(), "Incompatible dimension and upper bound");
        final double[] bounds = new double[dim];
        double maxBound = Double.NEGATIVE_INFINITY;
        for ( int j = 0; j < dim; ++j ) {
            bounds[j] = upperBound.get(j) - lowerBound.get(j);
            maxBound = CppMath.max(maxBound, bounds[j]);
        }
        maxBound = 1.0 / maxBound;
        for ( int j = 0; j < dim; ++j ) {
            bounds[j] *= maxBound;
        }
        setDimension(dim, bounds);
    }

    /** Writes the next step into {@code out}. */
    public void nextReal(final double[] out) {
        double radius = distribution_.draw(engine_);
        if ( dim_ > 1 ) {
            double phi = Math.PI * rng_.next().value();
            for ( int i = 0; i < dim_ - 2; ++i ) {
                out[i] = radius * JQuantMath.cos(phi) * weights_[i];
                radius *= JQuantMath.sin(phi);
                phi = Math.PI * rng_.next().value();
            }
            out[dim_ - 2] = radius * JQuantMath.cos(2.0 * phi) * weights_[dim_ - 2];
            out[dim_ - 1] = radius * JQuantMath.sin(2.0 * phi) * weights_[dim_ - 1];
        } else if ( rng_.next().value() < 0.5 ) {
            out[0] = -radius * weights_[0];
        } else {
            out[0] = radius * weights_[0];
        }
    }

    /** Writes the next step into {@code out}. */
    public void nextReal(final Array out) {
        final double[] step = new double[dim_];
        nextReal(step);
        for ( int i = 0; i < dim_; ++i ) {
            out.set(i, step[i]);
        }
    }
}
