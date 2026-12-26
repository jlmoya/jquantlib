/*
 Copyright (C) 2008 Richard Gomes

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

package org.jquantlib.math.randomnumbers;

import org.jquantlib.methods.montecarlo.Sample;

/**
 * This class implements a powerful pseudo-random number generator developed by Makoto Matsumoto and Takuji Nishimura
 * during 1996-1997.
 *
 * <p>This generator features an extremely long period
 * (2<sup>19937</sup>-1) and 623-dimensional equidistribution up to 32 bits accuracy. The home page for this generator
 * is located at <a href="http://www.math.sci.hiroshima-u.ac.jp/~m-mat/MT/emt.html">
 * http://www.math.sci.hiroshima-u.ac.jp/~m-mat/MT/emt.html</a>.</p>
 *
 * <p>This generator is described in a paper by Makoto Matsumoto and
 * Takuji Nishimura in 1998: <a href="http://www.math.sci.hiroshima-u.ac.jp/~m-mat/MT/ARTICLES/mt.pdf">Mersenne Twister:
 * A 623-Dimensionally Equidistributed Uniform Pseudo-Random Number Generator</a>, ACM Transactions on Modeling and
 * Computer Simulation, Vol. 8, No. 1, JANUARY 1998, pp 3--30</p>
 *
 * <p>The class is implemented as a specialization of the standard
 * <code>java.util.Random</code> class. This allows to use it in
 * algorithms expecting a standard random generator, and hence benefit from a better generator without code change.</p>
 *
 * <p>This class is mainly a Java port of the 2002-01-26 version of
 * the generator written in C by Makoto Matsumoto and Takuji Nishimura. Here is their original copyright:</p>
 *
 * <table border="0" width="80%" cellpadding="10" align="center" bgcolor="#E0E0E0">
 * <tr><td>Copyright (C) 1997 - 2002, Makoto Matsumoto and Takuji Nishimura,
 *     All rights reserved.</td></tr>
 *
 * <tr><td>Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 * <ol>
 *   <li>Redistributions of source code must retain the above copyright
 *       notice, this list of conditions and the following disclaimer.</li>
 *   <li>Redistributions in binary form must reproduce the above copyright
 *       notice, this list of conditions and the following disclaimer in the
 *       documentation and/or other materials provided with the distribution.</li>
 *   <li>The names of its contributors may not be used to endorse or promote
 *       products derived from this software without specific prior written
 *       permission.</li>
 * </ol></td></tr>
 *
 * <tr><td><strong>THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND
 * CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
 * INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
 * MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED.  IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS
 * BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY,
 * OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY
 * OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE
 * USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH
 * DAMAGE.</strong></td></tr>
 * </table>
 *
 * @author Makoto Matsumoto and Takuji Nishimura (C version), Luc Maisonobe (Java port)
 * @version $Id: MersenneTwister.java 1666 2005-12-15 16:37:55Z luc $
 */
public class MersenneTwisterUniformRng implements RandomNumberGenerator, Cloneable {

    private static final int N = 624;
    private static final int M = 397;
    private static final int MATRIX_A = 0x9908b0df;
    private static final int DEFAULT_SEED = 5489;
    private static final long serialVersionUID = 7666069655872848609L;
    private int[] mt;
    private int mti;

    @Override
    public MersenneTwisterUniformRng copy() {
        try {
            final MersenneTwisterUniformRng result = (MersenneTwisterUniformRng) super.clone();
            result.mt = mt.clone();
            return result;
        } catch (final CloneNotSupportedException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** Creates a new random number generator with a random seed. */
    public MersenneTwisterUniformRng() {
        this(0L);
    }

    /**
     * Creates a new random number generator using a single int seed.
     *
     * @param seed the initial seed (32 bits integer); with 0 it is a random one, taken from {@link SeedGenerator}
     */
    public MersenneTwisterUniformRng(final int seed) {
        mt = new int[N];
        setSeed(seed);
    }

    /**
     * Creates a new random number generator using an int array seed.
     *
     * @param seed the initial seed (32 bits integers array), if null a random one
     */
    public MersenneTwisterUniformRng(final int[] seed) {
        mt = new int[N];
        setSeed(seed);
    }

    /**
     * Creates a new random number generator using a single long seed.
     *
     * @param seed the initial seed (64 bits integer); with 0 it is a random one, taken from {@link SeedGenerator}
     */
    public MersenneTwisterUniformRng(final long seed) {
        mt = new int[N];
        setSeed(seed);
    }

    /**
     * The generator of the C++ standard library, {@code std::mt19937}: it takes zero as a seed like any other, where
     * the constructors take a random one.
     *
     * @param seed the initial seed (32 bits integer)
     */
    public static MersenneTwisterUniformRng ofSeed(final int seed) {
        final MersenneTwisterUniformRng generator = new MersenneTwisterUniformRng(DEFAULT_SEED);
        generator.initialize(seed);
        return generator;
    }

    /**
     * Reinitialize the generator as if just built with the given int seed.
     * <p>
     * The state of the generator is exactly the same as a new generator built with the same seed.
     * </p>
     *
     * @param seed the initial seed (32 bits integer); with 0 it is a random one, taken from {@link SeedGenerator}
     */
    public void setSeed(final int seed) {
        initialize(seed != 0 ? seed : SeedGenerator.getInstance().get());
    }

    private void initialize(final long seed) {
        // a seed above 2^31 arrives as a negative int; without the mask its sign goes into the shift below
        long longMT = seed & 0xffffffffL;
        mt[0] = (int) longMT;
        for ( mti = 1; mti < N; ++mti ) {
            // See Knuth TAOCP Vol2. 3rd Ed. P.106 for multiplier.
            // initializer from the 2002-01-09 C version by Makoto Matsumoto
            longMT = (1812433253L * (longMT ^ (longMT >> 30)) + mti) & 0xffffffffL;
            mt[mti] = (int) longMT;
        }
    }

    /**
     * Reinitialize the generator as if just built with the given int array seed.
     * <p>
     * The state of the generator is exactly the same as a new generator built with the same seed.
     * </p>
     *
     * @param seed the initial seed (32 bits integers array), if null a random one
     */
    public void setSeed(final int[] seed) {

        if ( seed == null ) {
            setSeed(0L);
            return;
        }

        initialize(19650218L);
        int i = 1;
        int j = 0;

        for ( int k = Math.max(N, seed.length); k != 0; k-- ) {
            final long l0 = (mt[i] & 0x7fffffffL) | ((mt[i] < 0) ? 0x80000000L : 0x0L);
            final long l1 = (mt[i - 1] & 0x7fffffffL) | ((mt[i - 1] < 0) ? 0x80000000L : 0x0L);
            final long l = (l0 ^ ((l1 ^ (l1 >> 30)) * 1664525L)) + seed[j] + j; // non linear
            mt[i] = (int) (l & 0xffffffffL);
            i++;
            j++;
            if ( i >= N ) {
                mt[0] = mt[N - 1];
                i = 1;
            }
            if ( j >= seed.length ) {
                j = 0;
            }
        }

        for ( int k = N - 1; k != 0; k-- ) {
            final long l0 = (mt[i] & 0x7fffffffL) | ((mt[i] < 0) ? 0x80000000L : 0x0L);
            final long l1 = (mt[i - 1] & 0x7fffffffL) | ((mt[i - 1] < 0) ? 0x80000000L : 0x0L);
            final long l = (l0 ^ ((l1 ^ (l1 >> 30)) * 1566083941L)) - i; // non linear
            mt[i] = (int) (l & 0xffffffffL);
            i++;
            if ( i >= N ) {
                mt[0] = mt[N - 1];
                i = 1;
            }
        }

        mt[0] = 0x80000000; // MSB is 1; assuring non-zero initial array

    }

    /**
     * Reinitialize the generator as if just built with the given long seed.
     * <p>
     * The state of the generator is exactly the same as a new generator built with the same seed via the {@code (int)}
     * constructor — i.e. the long is narrowed to its low 32 bits and dispatched to the {@code init_genrand}-style
     * {@link #setSeed(int)} path. This matches the C++ reference, where
     * {@code MersenneTwisterUniformRng(unsigned long seed)} runs {@code seedInitialization(seed)}, which assigns
     * {@code mt[0] = s & 0xffffffffUL} and continues with the standard {@code init_genrand} recurrence.
     * </p>
     *
     * <p>
     * A scalar seed selects the single-word initialization algorithm. Splitting a long into two words
     * would select {@code init_by_array} and generate a different sequence.
     * C++ source location: {@code ql/math/randomnumbers/mt19937uniformrng.cpp}, function
     * {@code MersenneTwisterUniformRng::seedInitialization}.
     * </p>
     *
     * <p>
     * For
     * {@code seed = 123456} the first 10 {@code uint32} draws are
     * {@code 545331265, 2211535594, 4152021490, 3857419313, 1118735928, 3031474347, 3853601519, 3345048107, 1618127707,
     * 4001288224}.
     * </p>
     *
     * @param seed the initial seed (low 32 bits used, matching C++ {@code unsigned long} semantics); with 0 it is a
     *             random one, taken from {@link SeedGenerator}
     */
    public void setSeed(final long seed) {
        if ( mt == null ) {
            // this is probably a spurious call from base class constructor,
            // we do nothing and wait for the setSeed in our own
            // constructors after array allocation
            return;
        }
        initialize(seed != 0L ? seed : SeedGenerator.getInstance().get());
    }

    /**
     * Generate next pseudorandom number.
     * <p>
     * This method is the core generation algorithm. As per {@link java.util.Random Random } contract, it is used by all
     * the public generation methods for the various primitive types {@link java.util.Random#nextBoolean nextBoolean},
     * {@link java.util.Random#nextBytes nextBytes}, {@link java.util.Random#nextDouble nextDouble},
     * {@link java.util.Random#nextFloat nextFloat}, {@link java.util.Random#nextGaussian nextGaussian},
     * {@link java.util.Random#nextInt() nextInt} and {@link java.util.Random#nextLong nextLong}.
     * </p>
     *
     * @param bits number of random bits to produce
     */
    protected int next(final int bits) {
        if (mti >= N)
            twist();
        return temper(mt[mti++]) >>> (32 - bits);
    }

    private void twist() {
        for (int i = 0; i < N - M; ++i)
            mt[i] = mt[i + M] ^ twistBits(mt[i], mt[i + 1]);
        for (int i = N - M; i < N - 1; ++i)
            mt[i] = mt[i + (M - N)] ^ twistBits(mt[i], mt[i + 1]);
        mt[N - 1] = mt[M - 1] ^ twistBits(mt[N - 1], mt[0]);
        mti = 0;
    }

    private static int twistBits(final int high, final int low) {
        final int y = (high & 0x80000000) | (low & 0x7fffffff);
        // Select 0 or MATRIX_A without a table lookup (QuantLib v1.44.1 mt19937uniformrng.cpp:125-140).
        return (y >>> 1) ^ (-(y & 1) & MATRIX_A);
    }

    private static int temper(int y) {
        y ^= (y >>> 11);
        y ^= (y << 7) & 0x9d2c5680;
        y ^= (y << 15) & 0xefc60000;
        return y ^ (y >>> 18);
    }

    long[] nextInt32Sequence(final int dimension) {
        // Fixed-size arrays avoid the fill loop for short draws within a single block.
        final int i = mti;
        if (dimension > N - i)
            return batch(dimension);

        final long[] result;
        switch (dimension) {
            case 1 -> result = new long[] { word(i) };
            case 2 -> result = new long[] { word(i), word(i + 1) };
            case 3 -> result = new long[] { word(i), word(i + 1), word(i + 2) };
            case 4 -> result = new long[] { word(i), word(i + 1), word(i + 2), word(i + 3) };
            default -> { return batch(dimension); }
        }
        mti += dimension;
        return result;
    }

    private long word(final int index) {
        return temper(mt[index]) & 0xffffffffL;
    }

    private long[] batch(final int dimension) {
        final long[] result = new long[dimension];
        int offset = 0;
        while (offset < dimension) {
            if (mti >= N)
                twist();
            final int count = Math.min(dimension - offset, N - mti);
            for (int i = 0; i < count; ++i)
                result[offset + i] = word(mti + i);
            mti += count;
            offset += count;
        }
        return result;
    }

    @Override
    public long nextInt32() {
        // C++ uses unsigned long; mask high 32 bits off the sign-extended
        // Java long so the value lies in [0, 2^32-1] exactly as in C++.
        // Fixes negative-uniform bug in next() that surfaced when the inverse
        // cumulative normal (MTBrownianGenerator path) is fed values outside (0,1).
        // (matches C++ mt19937uniformrng.hpp.)
        return next(32) & 0xFFFFFFFFL;
    }

    public Sample< Double > next() /* @ReadOnly */ {
        return new Sample< Double >(nextReal(), 1.0);
    }

    /** A random number in the open interval (0, 1). */
    public double nextReal() {
        return (nextInt32() + 0.5) / 4294967296.0;
    }

}
