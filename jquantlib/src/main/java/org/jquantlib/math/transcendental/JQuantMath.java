package org.jquantlib.math.transcendental;

/**
 * Transcendental functions rounded as C++ rounds them on macOS (Apple's libm). With random arguments {@code exp}, {@code log}
 * and {@code pow} differ from C++ in the last digit in at most 0.15% of the cases, {@code sinh}, {@code cosh} and
 * {@code tanh} in 0.6%, and {@code sin} and {@code cos} in 4%; those of {@link java.lang.Math} differ in up to 10%, and
 * the hyperbolic ones in up to 45%. All other code of the library calls these, see {@code MathCallsTest}.
 *
 * <p>Why: JVM {@code Math.exp} carries up to ~1 ULP of slack relative to
 * libc++; that slack propagates through the QuantLib port and limits the EXACT tolerance tier across
 * transcendental-bearing tests (Phase 2f A13). Phase 2i ports correctly-rounded transcendental algorithms to remove the
 * floor.
 *
 * <p>Algorithm source: <a href="https://core-math.gitlabpages.inria.fr/">CORE-MATH</a>
 * (Sibidanov et al., Inria; MIT-licensed). CORE-MATH provides correctly-rounded implementations of double-precision
 * transcendental functions across all IEEE-754 rounding modes. Per-primitive attribution and per-file licensing lives
 * in the corresponding kernel class Javadoc (e.g. {@link ExpKernel}).
 *
 * <p>Note: an earlier port draft used FreeBSD msun ({@code e_*.c} / {@code s_*.c},
 * BSD-licensed) — that algorithm family was discarded after Phase 2i WI-1.1 surfaced that msun has the same ~1 ULP
 * slack as JVM {@code Math.exp} and does NOT match libc++/Apple-libm. See {@code docs/migration/phase2i-design.md}
 * Addendum for the Option D pivot.
 */
public final class JQuantMath {

    private JQuantMath() {
    }

    /** Correctly rounded {@code exp(x)} as CORE-MATH's {@code cr_exp}. */
    public static double exp(double x) {
        return ExpKernel.exp(x);
    }

    /**
     * Bit-exact correctly-rounded {@code cos(x)} matching CORE-MATH {@code cr_cos} across all IEEE-754 binary64 inputs
     * in round-to-nearest-even mode.
     */
    public static double cos(double x) {
        return SinCosKernel.cos(x);
    }

    /**
     * Bit-exact correctly-rounded {@code sin(x)} matching CORE-MATH {@code cr_sin} across all IEEE-754 binary64 inputs
     * in round-to-nearest-even mode.
     */
    public static double sin(double x) {
        return SinCosKernel.sin(x);
    }

    /**
     * Bit-exact correctly-rounded {@code log(x)} matching CORE-MATH {@code cr_log} across all IEEE-754 binary64 inputs
     * in round-to-nearest-even mode.
     */
    public static double log(double x) {
        return LogKernel.log(x);
    }

    /** Correctly rounded {@code sinh(x)} as CORE-MATH's {@code cr_sinh}. */
    public static double sinh(double x) {
        return HyperbolicKernel.sinh(x);
    }

    /** Correctly rounded {@code cosh(x)} as CORE-MATH's {@code cr_cosh}. */
    public static double cosh(double x) {
        return HyperbolicKernel.cosh(x);
    }

    /** Correctly rounded {@code tanh(x)} as CORE-MATH's {@code cr_tanh}. */
    public static double tanh(double x) {
        return HyperbolicKernel.tanh(x);
    }

    /** {@code std::erf(x)}, to about half a unit in the last place; see {@link ErfKernel}. */
    public static double erf(double x) {
        return ErfKernel.erf(x);
    }

    /**
     * Correctly rounded {@code pow(x, y)} as CORE-MATH's {@code cr_pow}, except for the very rare results that lie within
     * 2<sup>-113</sup> of the middle between two doubles, where {@link Math#pow} decides; see {@link PowKernel}.
     */
    public static double pow(double x, double y) {
        return PowKernel.pow(x, y);
    }

    /**
     * {@code std::hypot(x, y)} to the last bit: the square of the smaller number is added to that of the larger one with one
     * rounding. Very large and very small numbers are scaled before.
     */
    public static double hypot(double x, double y) {
        final double a = Math.abs(x);
        final double b = Math.abs(y);
        if (Double.isInfinite(a) || Double.isInfinite(b)) {
            return Double.POSITIVE_INFINITY;
        }
        final double large = Math.max(a, b);
        final double small = Math.min(a, b);
        final double scale = large > 0x1.0p500 ? 0x1.0p-600 : large < 0x1.0p-450 ? 0x1.0p600 : 1.0;
        final double p = large * scale;
        final double q = small * scale;
        return Math.sqrt(Math.fma(q, q, p * p)) / scale;
    }
}
