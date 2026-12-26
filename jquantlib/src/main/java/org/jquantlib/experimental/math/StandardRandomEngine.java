/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.experimental.math;

import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * The random engine {@code std::mt19937} together with the distributions of the C++ standard library.
 *
 * <p>The C++ standard fixes the numbers of the engine, but leaves the algorithms of the distributions to each
 * library. The distributions here are the ones of libc++, the library behind the C++ reference values.
 */
public class StandardRandomEngine {

    /** The seed of an engine that is created without one. */
    public static final int DEFAULT_SEED = 5489;

    private static final double TWO_POW_32 = 4294967296.0;

    private final MersenneTwisterUniformRng engine_;

    // the second number of the last pair of normal variates
    private double nextNormal_;
    private boolean hasNextNormal_;

    public StandardRandomEngine() {
        this(DEFAULT_SEED);
    }

    public StandardRandomEngine(final long seed) {
        engine_ = MersenneTwisterUniformRng.ofSeed((int) seed);
    }

    /** The next number of the engine, between 0 and 2^32 - 1. */
    public long nextInt32() {
        return engine_.nextInt32();
    }

    /** {@code std::uniform_real_distribution} on [0, 1). */
    public double uniform() {
        final double low = nextInt32();
        return (low + nextInt32() * TWO_POW_32) / (TWO_POW_32 * TWO_POW_32);
    }

    /** {@code std::uniform_int_distribution} on [low, high]; bounds are unsigned Size values. */
    public long uniformInt(final long low, final long high) {
        final long range = high - low + 1;
        if ( range == 1 ) {
            return low;
        }
        if ( range == 0 ) {
            return (nextInt32() << 32) + nextInt32() + low;
        }
        final int bits = 64 - Long.numberOfLeadingZeros(range - 1);
        if ( bits > 32 ) {
            // libc++ independent_bits_engine takes the shorter group first for odd widths.
            final int upperBits = bits / 2;
            final int lowerBits = bits - upperBits;
            final long upperMask = (1L << upperBits) - 1;
            final long lowerMask = (1L << lowerBits) - 1;
            long candidate;
            do {
                candidate = ((nextInt32() & upperMask) << lowerBits) | (nextInt32() & lowerMask);
            } while ( Long.compareUnsigned(candidate, range) >= 0 );
            return candidate + low;
        }
        long u;
        do {
            u = nextInt32() & (0xFFFFFFFFL >>> (32 - bits));
        } while ( u >= range );
        return u + low;
    }

    /** {@code std::normal_distribution}, a new pair of variates at every second call. */
    public double normal(final double mean, final double standardDeviation) {
        final double x;
        if ( hasNextNormal_ ) {
            hasNextNormal_ = false;
            x = nextNormal_;
        } else {
            double u, v, s;
            do {
                u = 2.0 * uniform() - 1.0;
                v = 2.0 * uniform() - 1.0;
                s = u * u + v * v;
            } while ( s > 1.0 || s == 0.0 );
            final double factor = Math.sqrt(-2.0 * JQuantMath.log(s) / s);
            nextNormal_ = v * factor;
            hasNextNormal_ = true;
            x = u * factor;
        }
        return x * standardDeviation + mean;
    }

    /** {@code std::cauchy_distribution} with location 0 and scale 1. */
    public double cauchy() {
        return Math.tan(Math.PI * uniform());
    }

    /** {@code std::exponential_distribution}. */
    public double exponential(final double lambda) {
        return -JQuantMath.log(1.0 - uniform()) / lambda;
    }

    /** {@code std::gamma_distribution} with scale 1. */
    public double gamma(final double alpha) {
        if ( alpha == 1.0 ) {
            return exponential(1.0);
        }
        if ( alpha > 1.0 ) {
            final double b = alpha - 1.0;
            final double c = 3.0 * alpha - 0.75;
            while ( true ) {
                final double u = uniform();
                final double v = uniform();
                final double w = u * (1.0 - u);
                if ( w != 0.0 ) {
                    final double y = Math.sqrt(c / w) * (u - 0.5);
                    final double x = b + y;
                    if ( x >= 0.0 ) {
                        final double z = 64.0 * w * w * w * v * v;
                        if ( z <= 1.0 - 2.0 * y * y / x || JQuantMath.log(z) <= 2.0
                                * (b * JQuantMath.log(x / b) - y) ) {
                            return x;
                        }
                    }
                }
            }
        }
        while ( true ) {
            final double u = uniform();
            final double es = exponential(1.0);
            if ( u <= 1.0 - alpha ) {
                final double x = JQuantMath.pow(u, 1.0 / alpha);
                if ( x <= es ) {
                    return x;
                }
            } else {
                final double e = -JQuantMath.log((1.0 - u) / alpha);
                final double x = JQuantMath.pow(1.0 - alpha + alpha * e, 1.0 / alpha);
                if ( x <= e + es ) {
                    return x;
                }
            }
        }
    }
}
