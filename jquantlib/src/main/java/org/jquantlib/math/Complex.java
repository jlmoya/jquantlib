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

 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.math;

import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Minimal immutable double-precision complex number.
 *
 * <p>Phase 2f WI-3 A14 chose to port a small in-tree class rather than
 * pull in the Apache Commons Math dependency for the single use site (Heston BroadieKaya Fourier-inversion in
 * {@link org.jquantlib.processes.HestonProcess}). API surface is intentionally limited to what the Heston harness
 * needs: construction, components, +-*&#47; with both Complex and double, abs, exp, log, sqrt, pow(double), and unary
 * negation.
 *
 * <p>Branch-cut conventions match {@code std::complex<double>} on
 * libc++ (used by the C++ probe) — i.e. principal branch with cut along the negative real axis for log/sqrt and cut at
 * the negative real-axis-and-zero for abs2 (same as Java {@link Math#log}/{@link Math#sqrt} extended to complex via
 * Euler).
 *
 * <p>Products, quotients and {@link #exp()} treat infinite parts as {@code std::complex} does, by the rules of annex G of the C
 * standard: a number with an infinite part is infinite, also if the other part is NaN.
 *
 * <p>Products, quotients and {@link #abs()} are those of C++ on macOS to the last bit. {@link #log()} and {@link #pow(Complex)}
 * use {@link Math#atan2}, which differs from C++ in the last bit in about a sixth of the cases, and for the sine and the cosine
 * see {@link JQuantMath}.
 */
public final class Complex {

    public static final Complex ZERO = new Complex(0.0, 0.0);
    public static final Complex ONE = new Complex(1.0, 0.0);
    public static final Complex I = new Complex(0.0, 1.0);

    private final double re;
    private final double im;

    public Complex(final double real, final double imag) {
        this.re = real;
        this.im = imag;
    }

    public static Complex of(final double real, final double imag) {
        return new Complex(real, imag);
    }

    public static Complex real(final double r) {
        return new Complex(r, 0.0);
    }

    public double real() {
        return re;
    }

    public double imag() {
        return im;
    }

    public Complex add(final Complex o) {
        return new Complex(re + o.re, im + o.im);
    }

    public Complex add(final double s) {
        return new Complex(re + s, im);
    }

    public Complex sub(final Complex o) {
        return new Complex(re - o.re, im - o.im);
    }

    public Complex sub(final double s) {
        return new Complex(re - s, im);
    }

    public Complex mul(final Complex o) {
        final double x = re * o.re - im * o.im;
        final double y = re * o.im + im * o.re;
        return Double.isNaN(x) && Double.isNaN(y) ? productWithInfinity(o) : new Complex(x, y);
    }

    /** The product where the formula gives NaN for both parts: infinite if a factor or one of the partial products is. */
    private Complex productWithInfinity(final Complex o) {
        double a = re;
        double b = im;
        double c = o.re;
        double d = o.im;
        final boolean overflow = Double.isInfinite(a * c) || Double.isInfinite(b * d) || Double.isInfinite(a * d)
                || Double.isInfinite(b * c);
        boolean infinite = false;
        if ( isInfinite() ) {
            a = unit(a);
            b = unit(b);
            c = zeroForNaN(c);
            d = zeroForNaN(d);
            infinite = true;
        }
        if ( o.isInfinite() ) {
            c = unit(c);
            d = unit(d);
            a = zeroForNaN(a);
            b = zeroForNaN(b);
            infinite = true;
        }
        if ( !infinite && overflow ) {
            a = zeroForNaN(a);
            b = zeroForNaN(b);
            c = zeroForNaN(c);
            d = zeroForNaN(d);
            infinite = true;
        }
        return infinite
                ? new Complex(Double.POSITIVE_INFINITY * (a * c - b * d), Double.POSITIVE_INFINITY * (a * d + b * c))
                : new Complex(Double.NaN, Double.NaN);
    }

    private boolean isInfinite() {
        return Double.isInfinite(re) || Double.isInfinite(im);
    }

    private boolean isFinite() {
        return Double.isFinite(re) && Double.isFinite(im);
    }

    /** One for an infinite number and zero for all others, with the sign of the number. */
    private static double unit(final double x) {
        return Math.copySign(Double.isInfinite(x) ? 1.0 : 0.0, x);
    }

    private static double zeroForNaN(final double x) {
        return Double.isNaN(x) ? 0.0 : x;
    }

    public Complex mul(final double s) {
        return new Complex(re * s, im * s);
    }

    /**
     * As {@code __divdc3} of the runtime library of C++: the divisor is scaled by the power of two of its larger part, and each
     * sum of products is rounded once. For numbers of ordinary size the scaling changes no digit and is left out, as it costs time.
     */
    public Complex div(final Complex o) {
        if ( isOrdinary(re) && isOrdinary(im) && isOrdinary(o.re) && isOrdinary(o.im) && (o.re != 0.0 || o.im != 0.0) ) {
            final double norm = Math.fma(o.re, o.re, o.im * o.im);
            return new Complex(Math.fma(re, o.re, im * o.im) / norm, Math.fma(im, o.re, -(re * o.im)) / norm);
        }
        final double larger = CppMath.max(zeroForNaN(Math.abs(o.re)), zeroForNaN(Math.abs(o.im)));
        final int scale = larger == 0.0 || Double.isInfinite(larger) ? 0 : exponent(larger);
        final double c = Math.scalb(o.re, -scale);
        final double d = Math.scalb(o.im, -scale);
        final double norm = Math.fma(c, c, d * d);
        final double x = Math.scalb(Math.fma(re, c, im * d) / norm, -scale);
        final double y = Math.scalb(Math.fma(im, c, -(re * d)) / norm, -scale);
        return Double.isNaN(x) && Double.isNaN(y) ? quotientOfSpecialValues(o) : new Complex(x, y);
    }

    /** Zero, or so far from overflow and underflow that no step of a quotient of such numbers comes near them. */
    private static boolean isOrdinary(final double x) {
        final double size = Math.abs(x);
        return size >= 0x1.0p-200 && size <= 0x1.0p200 || size == 0.0;
    }

    /** The power of two of a finite number, also of a subnormal one. */
    private static int exponent(final double x) {
        return x < Double.MIN_NORMAL ? Math.getExponent(x * 0x1.0p54) - 54 : Math.getExponent(x);
    }

    /** The quotient where the formula gives NaN for both parts: a number by zero, infinity by a number, a number by infinity. */
    private Complex quotientOfSpecialValues(final Complex o) {
        if ( o.re == 0.0 && o.im == 0.0 ) {
            final double infinity = Math.copySign(Double.POSITIVE_INFINITY, o.re);
            return new Complex(infinity * re, infinity * im);
        }
        final double factor;
        final double a;
        final double b;
        final double c;
        final double d;
        if ( isInfinite() && o.isFinite() ) {
            factor = Double.POSITIVE_INFINITY;
            a = unit(re);
            b = unit(im);
            c = o.re;
            d = o.im;
        } else if ( isFinite() && o.isInfinite() ) {
            factor = 0.0;
            a = re;
            b = im;
            c = unit(o.re);
            d = unit(o.im);
        } else {
            return new Complex(Double.NaN, Double.NaN);
        }
        return new Complex(factor * (a * c + b * d), factor * (b * c - a * d));
    }

    public Complex div(final double s) {
        return new Complex(re / s, im / s);
    }

    public Complex neg() {
        return new Complex(-re, -im);
    }

    public double abs() {
        return JQuantMath.hypot(re, im);
    }

    public double abs2() {
        return re * re + im * im;
    }

    public double arg() {
        return Math.atan2(im, re);
    }

    public Complex conj() {
        return new Complex(re, -im);
    }

    /** Principal-branch complex exp: exp(re) * (cos(im) + i*sin(im)). That of a real number is real, also if it is infinite. */
    public Complex exp() {
        if ( im == 0.0 ) {
            return new Complex(JQuantMath.exp(re), im);
        }
        if ( Double.isInfinite(re) && !Double.isFinite(im) ) {
            return re > 0.0 ? new Complex(re, Double.NaN) : ZERO;
        }
        final double er = JQuantMath.exp(re);
        return new Complex(er * JQuantMath.cos(im), er * JQuantMath.sin(im));
    }

    /** Principal-branch complex log: ln|z| + i*arg(z). Cut along (-inf, 0]. */
    public Complex log() {
        return new Complex(JQuantMath.log(abs()), arg());
    }

    /**
     * The root with a real part that is not negative. C++ goes over the polar form, which takes several times as long and gives
     * the root of a negative number a real part of about 6e-17 times its size; here it is zero. The other digits are the same but
     * for the last one or two.
     */
    public Complex sqrt() {
        if ( Double.isInfinite(im) ) {
            return new Complex(Double.POSITIVE_INFINITY, im);
        }
        if ( Double.isInfinite(re) ) {
            return re > 0.0
                    ? new Complex(re, Double.isNaN(im) ? im : Math.copySign(0.0, im))
                    : new Complex(Double.isNaN(im) ? im : 0.0, Math.copySign(re, im));
        }
        if ( re == 0.0 && im == 0.0 ) {
            return new Complex(0.0, im);
        }
        final double larger = Math.sqrt(0.5 * abs() + 0.5 * Math.abs(re));
        final double smaller = 0.5 * Math.abs(im) / larger;
        return re >= 0.0
                ? new Complex(larger, Math.copySign(smaller, im))
                : new Complex(smaller, Math.copySign(larger, im));
    }

    /** {@code z^p = exp(p * log(z))}, also for zero: {@code 0^0} is not a number. */
    public Complex pow(final double p) {
        return pow(real(p));
    }

    /** {@code z^w = exp(w * log(z))} with the branch of {@link #log()}, also for zero: {@code 0^0} is not a number. */
    public Complex pow(final Complex w) {
        return w.mul(log()).exp();
    }

    @Override
    public String toString() {
        return "(" + re + (im < 0 ? "" : "+") + im + "i)";
    }

    @Override
    public boolean equals(final Object o) {
        if (!(o instanceof Complex c))
            return false;
        return Double.doubleToLongBits(re) == Double.doubleToLongBits(c.re)
                && Double.doubleToLongBits(im) == Double.doubleToLongBits(c.im);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(Double.doubleToLongBits(re)) ^ Long.hashCode(Double.doubleToLongBits(im));
    }
}
