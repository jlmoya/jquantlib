/*
 (C) Copyright John Maddock 2006-7, 2013-20.
 (C) Copyright Paul A. Bristow 2007, 2013-14.
 (C) Copyright Nikhar Agrawal 2013-14.
 (C) Copyright Christopher Kormanyos 2013-14, 2020, 2024.

 Java port of the gamma functions in Boost.Math (boost/math/special_functions/gamma.hpp, lanczos.hpp,
 detail/igamma_large.hpp, detail/igamma_inverse.hpp and detail/lgamma_small.hpp).
 Use, modification and distribution are subject to the
 Boost Software License, Version 1.0. (See
 http://www.boost.org/LICENSE_1_0.txt)
 */
package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Boost's gamma functions for positive shapes, in double precision. C++ QuantLib takes them from Boost where it needs more
 * accuracy than its own {@link GammaFunction} and {@link IncompleteGamma} have.
 */
public final class BoostGamma {

    private static final double EPSILON = Math.ulp(1.0);
    private static final double ROOT_EPSILON = Math.sqrt(EPSILON);
    private static final double EULER = 0.57721566490153286061;
    private static final double LOG_MAX = 709.0;
    private static final double LOG_MIN = -708.0;
    private static final int MAX_TERMS = 1000000;

    /** Lanczos approximation with 13 terms. */
    private static final double G = 6.02468004077673;
    private static final double[] LANCZOS = {
        23531376880.41076, 42919803642.6491, 35711959237.35567, 17921034426.03721, 6039542586.352028,
        1439720407.3117216, 248874557.86205417, 31426415.585400194, 2876370.6289353725, 186056.26539522348,
        8071.672002365816, 210.82427775157936, 2.5066282746310002};
    private static final double[] LANCZOS_SCALED = {
        56906521.913471565, 103794043.11634454, 86363131.2881386, 43338889.32467614, 14605578.087685067,
        3481712.154980646, 601859.6171681099, 75999.29304014542, 6955.999602515376, 449.9445569063168,
        19.519927882476175, 0.5098416655656676, 0.006061842346248907};
    private static final double[] LANCZOS_DENOMINATOR = {
        0.0, 39916800.0, 120543840.0, 150917976.0, 105258076.0, 45995730.0, 13339535.0, 2637558.0, 357423.0, 32670.0,
        1925.0, 66.0, 1.0};

    /** Temme's expansion for large shapes: polynomials in z, one for each power of 1/a. */
    private static final double[][] TEMME = {
        {
            -0.3333333333333333, 0.08333333333333333, -0.014814814814814815, 0.0011574074074074073,
            0.0003527336860670194, -0.0001787551440329218, 3.919263178522438e-05, -2.1854485106799924e-06,
            -1.85406221071516e-06, 8.296711340953087e-07, -1.7665952736826078e-07, 6.707853543401498e-09,
            1.0261809784240309e-08, -4.382036018453353e-09, 9.14769958223679e-10},
        {
            -0.001851851851851852, -0.003472222222222222, 0.0026455026455026454, -0.0009902263374485596,
            0.00020576131687242798, -4.018775720164609e-07, -1.8098550334489977e-05, 7.64916091608111e-06,
            -1.6120900894563446e-06, 4.647127802807434e-09, 1.378633446915721e-07, -5.752545603517705e-08,
            1.1951628599778148e-08},
        {
            0.004133597883597883, -0.0026813271604938273, 0.0007716049382716049, 2.0093878600823047e-06,
            -0.00010736653226365161, 5.2923448829120125e-05, -1.2760635188618728e-05, 3.423578734096138e-08,
            1.3721957309062932e-06, -6.298992138380055e-07, 1.4280614206064242e-07},
        {
            0.0006494341563786008, 0.00022947209362139917, -0.0004691894943952557, 0.00026772063206283885,
            -7.561801671883977e-05, -2.396505113867297e-07, 1.1082654115347302e-05, -5.6749528269915965e-06,
            1.4230900732435883e-06},
        {
            -0.0008618882909167117, 0.0007840392217200666, -0.0002990724803031902, -1.4638452578843418e-06,
            6.641498215465122e-05, -3.968365047179435e-05, 1.1375726970678419e-05},
        {
            -0.00033679855336635813, -6.972813758365858e-05, 0.0002772753244959392, -0.00019932570516188847,
            6.797780477937208e-05, 1.419062920643967e-07, -1.3594048189768693e-05, 8.018470256334202e-06,
            -2.291481176508095e-06},
        {
            0.0005313079364639922, -0.0005921664373536939, 0.0002708782096718045, 7.902353232660328e-07,
            -8.153969367561969e-05, 5.61168275310625e-05, -1.8329116582843375e-05},
        {
            0.00034436760689237765, 5.171790908260592e-05, -0.00033493161081142234, 0.0002812695154763237,
            -0.00010976582244684731},
        {
            -0.0006526239185953094, 0.0008394987206720873, -0.000438297098541721},
        {
            -0.0005967612901927463}};

    /** Logarithm of gamma between 2 and 3, 1 and 1.5, 1.5 and 2: {@code y + p(x) / q(x)}. */
    private static final double[] SMALL_Y = {0.15896368026733398, 0.5281534194946289, 0.45201730728149414};
    private static final double[][] SMALL_P = {
        {
            -0.01803556856784494, 0.02512664961998968, 0.049410315156753225, 0.0172491608709614,
            -0.0002594535632054381, -0.0005410098692152044, -3.245886498259485e-05},
        {
            0.04906224540690395, -0.09691175301595212, -0.4149833583594954, -0.4065671242119384, -0.1584135863906922,
            -0.024014982064857155, -0.0010034668769627955},
        {
            -0.029232972183027003, 0.14421626775719232, -0.14244039073863127, 0.05428096940550536,
            -0.008505359768683364, 0.0004311713426792973}};
    private static final double[][] SMALL_Q = {
        {
            1.0, 1.962029871977952, 1.4801966942423133, 0.5413914320717209, 0.09885042511280101, 0.008213096746488934,
            0.00022493629192211576, -2.2335276320861708e-07},
        {
            1.0, 3.0234982984646304, 3.4873958536072385, 1.9141558827442668, 0.5071377386143635, 0.05770397226904519,
            0.001957681026011072},
        {
            1.0, -1.5016935605448505, 0.846973248876495, -0.22009515181499575, 0.02558279715597587,
            -0.0010066679553914337, -8.271935218912905e-07}};

    private BoostGamma() {
    }

    /** Logarithm of the gamma function. */
    public static double lgamma(final double z) {
        QL.require(z > 0.0, "argument of lgamma must be positive");
        if (z < ROOT_EPSILON) {
            return 4.0 * z < EPSILON ? -JQuantMath.log(z) : JQuantMath.log(1.0 / z - EULER);
        }
        if (z < 15.0) {
            return lgammaSmall(z, z - 1.0, z - 2.0);
        }
        if (z < 100.0) {
            return JQuantMath.log(tgamma(z));
        }
        double result = (JQuantMath.log(z + G - 0.5) - 1.0) * (z - 0.5);
        if (result * EPSILON < 20.0) {
            result += JQuantMath.log(lanczos(LANCZOS_SCALED, z));
        }
        return result;
    }

    /** Regularized lower incomplete gamma function. */
    public static double gammaP(final double a, final double x) {
        return incomplete(a, x, false);
    }

    /** Regularized upper incomplete gamma function. */
    public static double gammaQ(final double a, final double x) {
        return incomplete(a, x, true);
    }

    /** Derivative of {@link #gammaP} by x, the density of the gamma distribution. */
    public static double gammaPDerivative(final double a, final double x) {
        QL.require(a > 0.0, "shape of the incomplete gamma function must be positive");
        QL.require(x >= 0.0, "argument of the incomplete gamma function must not be negative");
        if (x == 0.0) {
            QL.require(a >= 1.0, "the density of a gamma distribution with this shape is infinite at zero");
            return a == 1.0 ? 1.0 : 0.0;
        }
        final double prefix = regularisedPrefix(a, x);
        return prefix == 0.0 ? JQuantMath.exp(a * JQuantMath.log(x) - x - lgamma(a) - JQuantMath.log(x)) : prefix / x;
    }

    /** The x for which {@code gammaP(a, x)} is p. */
    public static double gammaPInv(final double a, final double p) {
        return inverse(a, p, 1.0 - p, false);
    }

    /** The x for which {@code gammaQ(a, x)} is q. */
    public static double gammaQInv(final double a, final double q) {
        return inverse(a, 1.0 - q, q, true);
    }

    /** Beta function. */
    static double beta(final double x, final double y) {
        final double a = Math.max(x, y);
        final double b = Math.min(x, y);
        final double c = a + b;
        final double agh = a + G - 0.5;
        final double bgh = b + G - 0.5;
        final double cgh = c + G - 0.5;
        double result = lanczos(LANCZOS_SCALED, a) * (lanczos(LANCZOS_SCALED, b) / lanczos(LANCZOS_SCALED, c));
        final double ambh = a - 0.5 - b;
        if (Math.abs(b * ambh) < cgh * 100.0 && a > 100.0) {
            result *= JQuantMath.exp(ambh * Math.log1p(-b / cgh));
        } else {
            result *= JQuantMath.pow(agh / cgh, ambh);
        }
        return result * JQuantMath.pow(agh * bgh / (cgh * cgh), b) * Math.sqrt(Math.E / bgh);
    }

    static double tgamma(final double z) {
        if (z < ROOT_EPSILON) {
            return 1.0 / z - EULER;
        }
        if (z == Math.floor(z) && z <= 23.0) {
            double factorial = 1.0;
            for (int i = 2; i < z; i++) {
                factorial *= i;
            }
            return factorial;
        }
        final double zgh = z + G - 0.5;
        final double sum = lanczos(LANCZOS, z);
        if (z * JQuantMath.log(zgh) > LOG_MAX) {
            final double half = JQuantMath.pow(zgh, z / 2.0 - 0.25);
            return sum * (half / JQuantMath.exp(zgh)) * half;
        }
        return sum * (JQuantMath.pow(zgh, z - 0.5) / JQuantMath.exp(zgh));
    }

    private static double incomplete(final double a, final double x, final boolean upper) {
        QL.require(a > 0.0, "shape of the incomplete gamma function must be positive");
        QL.require(x >= 0.0, "argument of the incomplete gamma function must not be negative");
        if (x == 0.0) {
            return upper ? 1.0 : 0.0;
        }
        if (x == Double.POSITIVE_INFINITY) {
            return upper ? 0.0 : 1.0;
        }

        if (a < 30.0 && a <= x + 1.0 && x < LOG_MAX) {
            final double whole = Math.floor(a);
            if (whole == a && x > 0.6) {
                return complementIf(!upper, finiteQ(a, x));
            }
            if (Math.abs(whole - a) == 0.5 && x > 0.2) {
                return complementIf(!upper, finiteHalfQ(a, x));
            }
        }
        if (x < ROOT_EPSILON && a > 1.0) {
            // above 170 the gamma function overflows and the power is zero
            return complementIf(upper, a > 170.0 ? 0.0 : JQuantMath.pow(x, a) / tgamma(a + 1.0) * (1.0 - a * x / (a + 1.0)));
        }
        if (x > 1000.0 && (a < x || Math.abs(a - 50.0) / x < 1.0)) {
            return complementIf(!upper, regularisedPrefix(a, x) / x * largeArgumentSeries(a, x));
        }
        if (x < 1.1) {
            final boolean lower = x < 0.5 ? -0.4 / JQuantMath.log(x) < a : x * 0.75 < a;
            return lower ? lowerSeries(a, x, upper) : smallUpperPart(a, x, !upper);
        }
        if (a > 20.0) {
            final double sigma = Math.abs((x - a) / a);
            if (a > 200.0 ? 20.0 / a > sigma * sigma : sigma < 0.4) {
                return complementIf(x >= a != upper, temme(a, x));
            }
        }
        if (x - 1.0 / (3.0 * x) < a) {
            return lowerSeries(a, x, upper);
        }
        final double prefix = regularisedPrefix(a, x);
        return complementIf(!upper, prefix == 0.0 ? 0.0 : prefix * upperFraction(a, x));
    }

    private static double complementIf(final boolean complement, final double value) {
        final double v = Math.min(value, 1.0);
        return complement ? 1.0 - v : v;
    }

    /** {@code x^a exp(-x) / gamma(a)}. */
    private static double regularisedPrefix(final double a, final double x) {
        if (a < 1.0) {
            return JQuantMath.pow(x, a) * JQuantMath.exp(-x) / tgamma(a);
        }
        final double agh = a + G - 0.5;
        final double d = (x - a - G + 0.5) / agh;
        double prefix;
        if (Math.abs(d * d * a) <= 100.0 && a > 150.0) {
            prefix = JQuantMath.exp(a * log1pmx(d) + x * (0.5 - G) / agh);
        } else {
            final double alx = a * JQuantMath.log(x / agh);
            final double amx = a - x;
            final double low = Math.min(alx, amx);
            final double high = Math.max(alx, amx);
            if (low > LOG_MIN && high < LOG_MAX) {
                prefix = JQuantMath.pow(x / agh, a) * JQuantMath.exp(amx);
            } else if (low / 2.0 > LOG_MIN && high / 2.0 < LOG_MAX) {
                final double root = JQuantMath.pow(x / agh, a / 2.0) * JQuantMath.exp(amx / 2.0);
                prefix = root * root;
            } else if (low / 4.0 > LOG_MIN && high / 4.0 < LOG_MAX && x > a) {
                final double root = JQuantMath.pow(x / agh, a / 4.0) * JQuantMath.exp(amx / 4.0);
                prefix = root * root;
                prefix *= prefix;
            } else if (amx / a > LOG_MIN && amx / a < LOG_MAX) {
                prefix = JQuantMath.pow(x * JQuantMath.exp(amx / a) / agh, a);
            } else {
                prefix = JQuantMath.exp(alx + amx);
            }
        }
        return prefix * Math.sqrt(agh / Math.E) / lanczos(LANCZOS_SCALED, a);
    }

    private static double lowerSeries(final double a, final double x, final boolean upper) {
        final double prefix = regularisedPrefix(a, x);
        if (upper && prefix < 1.0e-290) {
            return 1.0;
        }
        // for the upper function the one that it is subtracted from is part of the sum
        double sum = upper ? -a / prefix : 0.0;
        double term = 1.0;
        for (int i = 1; i < MAX_TERMS; i++) {
            sum += term;
            if (Math.abs(term) <= Math.abs(EPSILON * sum)) {
                break;
            }
            term *= x / (a + i);
        }
        final double result = prefix * sum / a;
        return upper ? -result : Math.min(result, 1.0);
    }

    /** For small a and x, where the upper function needs its own series. */
    private static double smallUpperPart(final double a, final double x, final boolean lower) {
        final double gamma1pm1 = tgamma1pm1(a);
        final double gamma = (gamma1pm1 + 1.0) / a;
        final double powm1 = powm1(x, a);
        final double start = (gamma1pm1 - powm1) / a;
        final double p = powm1 + 1.0;
        double sum = ((lower ? gamma : 0.0) - start) / p;
        double power = -x;
        for (int n = 1; n < MAX_TERMS; n++) {
            final double term = power / (a + n);
            sum += term;
            if (Math.abs(term) <= Math.abs(EPSILON * sum)) {
                break;
            }
            power *= -x / (n + 1);
        }
        return (lower ? p * sum : -p * sum) / gamma;
    }

    /** Upper function of an integer shape. */
    private static double finiteQ(final double a, final double x) {
        double term = JQuantMath.exp(-x);
        double sum = term;
        for (int n = 1; n < a; n++) {
            term = term / n * x;
            sum += term;
        }
        return sum;
    }

    /** Upper function of an integer and a half. */
    private static double finiteHalfQ(final double a, final double x) {
        final double e = BoostErf.erfc(Math.sqrt(x));
        if (e == 0.0 || a < 1.0) {
            return e;
        }
        double term = JQuantMath.exp(-x) / Math.sqrt(Math.PI * x) * x / 0.5;
        double sum = term;
        for (int n = 2; n < a; n++) {
            term = term / (n - 0.5) * x;
            sum += term;
        }
        return e + sum;
    }

    private static double largeArgumentSeries(final double a, final double x) {
        double sum = 0.0;
        double term = 1.0;
        double factor = a - 1.0;
        for (int i = 0; i < MAX_TERMS; i++) {
            sum += term;
            if (Math.abs(term) <= Math.abs(EPSILON * sum)) {
                break;
            }
            term *= factor / x;
            factor -= 1.0;
        }
        return sum;
    }

    /** Continued fraction by Lentz's method. */
    private static double upperFraction(final double a, final double x) {
        double b = x - a + 3.0;
        final double first = a - 1.0;
        double f = b == 0.0 ? 16.0 * Double.MIN_NORMAL : b;
        double c = f;
        double d = 0.0;
        for (int k = 2; k < MAX_TERMS; k++) {
            final double ak = k * (a - k);
            b += 2.0;
            d = b + ak * d;
            if (d == 0.0) {
                d = 16.0 * Double.MIN_NORMAL;
            }
            c = b + ak / c;
            if (c == 0.0) {
                c = 16.0 * Double.MIN_NORMAL;
            }
            d = 1.0 / d;
            final double delta = c * d;
            f *= delta;
            if (Math.abs(delta - 1.0) <= EPSILON) {
                break;
            }
        }
        return 1.0 / (x - a + 1.0 + first / f);
    }

    private static double temme(final double a, final double x) {
        final double phi = -log1pmx((x - a) / a);
        final double y = a * phi;
        final double z = x < a ? -Math.sqrt(2.0 * phi) : Math.sqrt(2.0 * phi);
        final double[] powers = new double[TEMME.length];
        for (int i = 0; i < powers.length; i++) {
            powers[i] = polynomial(TEMME[i], z);
        }
        final double correction = polynomial(powers, 1.0 / a) * JQuantMath.exp(-y) / Math.sqrt(2.0 * Math.PI * a);
        return (x < a ? -correction : correction) + BoostErf.erfc(Math.sqrt(y)) / 2.0;
    }

    private static double lgammaSmall(final double z0, final double z0m1, final double z0m2) {
        double z = z0;
        double zm1 = z0m1;
        double zm2 = z0m2;
        double result = 0.0;
        if (zm1 == 0.0 || zm2 == 0.0) {
            return 0.0;
        }
        if (z > 2.0) {
            if (z >= 3.0) {
                do {
                    z -= 1.0;
                    result += JQuantMath.log(z);
                } while (z >= 3.0);
                zm2 = z - 2.0;
            }
            return result + small(0, zm2 * (z + 1.0), zm2);
        }
        if (z < 1.0) {
            result = -JQuantMath.log(z);
            zm2 = zm1;
            zm1 = z;
            z += 1.0;
        }
        return result + (z <= 1.5 ? small(1, zm1 * zm2, zm1) : small(2, zm2 * zm1, -zm2));
    }

    private static double small(final int i, final double factor, final double x) {
        return factor * SMALL_Y[i] + factor * (polynomial(SMALL_P[i], x) / polynomial(SMALL_Q[i], x));
    }

    /** {@code gamma(1 + z) - 1} for positive z. */
    private static double tgamma1pm1(final double z) {
        return z < 2.0 ? Math.expm1(lgammaSmall(z + 1.0, z, z - 1.0)) : tgamma(1.0 + z) - 1.0;
    }

    /** {@code x^y - 1}. */
    private static double powm1(final double x, final double y) {
        if (Math.abs(y * (x - 1.0)) < 0.5 || Math.abs(y) < 0.2) {
            final double l = y * JQuantMath.log(x);
            if (l < 0.5) {
                return Math.expm1(l);
            }
        }
        return JQuantMath.pow(x, y) - 1.0;
    }

    /** {@code log(1 + x) - x}. */
    private static double log1pmx(final double x) {
        if (Math.abs(x) > 0.95) {
            return JQuantMath.log(1.0 + x) - x;
        }
        if (Math.abs(x) < EPSILON) {
            return -x * x / 2.0;
        }
        double sum = 0.0;
        double power = x;
        for (int k = 2; k < MAX_TERMS; k++) {
            power *= -x;
            final double term = power / k;
            sum += term;
            if (Math.abs(term) <= Math.abs(EPSILON * sum)) {
                break;
            }
        }
        return sum;
    }

    /**
     * Halley's method within a bracket. Boost begins closer to the solution; from there on the steps are the same, and the last
     * one leaves only rounding.
     */
    private static double inverse(final double a, final double p, final double q, final boolean upper) {
        QL.require(a > 0.0, "shape of the incomplete gamma function must be positive");
        QL.require(p >= 0.0 && p <= 1.0, "probability must be between zero and one");
        QL.require(q > 0.0, "the quantile of this probability is infinite");
        if (p == 0.0) {
            return 0.0;
        }

        // solve for the probability that was given, or for its complement if that is the smaller one
        final double given = upper ? q : p;
        final boolean useUpper = given > 0.9 != upper;
        final double target = given > 0.9 ? 1.0 - given : given;

        double min = 0.0;
        double max = Double.MAX_VALUE;
        double x = Math.max(firstGuess(a, p, q), Double.MIN_NORMAL);
        for (int i = 0; i < 400; i++) {
            final double f = (incomplete(a, x, useUpper) - target) * (useUpper ? -1.0 : 1.0);
            if (f == 0.0) {
                return x;
            }
            if (f > 0.0) {
                max = x;
            } else {
                min = x;
            }
            final double f1 = gammaPDerivative(a, x);
            final double step = 2.0 * f / (2.0 * f1 - f * ((a - x - 1.0) / x));
            if (Math.abs(step) <= Math.scalb(x, -20)) {
                // converges with the third power, so what remains is rounding
                return x - step;
            }
            double next = x - step;
            if (!(next > min && next < max) || step * f < 0.0) {
                next = max == Double.MAX_VALUE ? 2.0 * x : min == 0.0 ? x / 2.0 : 0.5 * (min + max);
            }
            x = next;
            if (max - min <= Math.ulp(min)) {
                return x;
            }
        }
        throw new LibraryException("no convergence in the inverse of the incomplete gamma function");
    }

    private static double firstGuess(final double a, final double p, final double q) {
        // the first term of the series, exact for small x
        final double small = JQuantMath.exp((JQuantMath.log(p) + lgamma(a + 1.0)) / a);
        if (small < 0.1 * (a + 1.0)) {
            return small / Math.max(1.0 - small / (a + 1.0), 0.5);
        }
        // Wilson and Hilferty
        final double s = q < 0.5 ? Math.sqrt(2.0) * BoostErf.erfcInv(2.0 * q) : -Math.sqrt(2.0) * BoostErf.erfcInv(2.0 * p);
        final double root = 1.0 - 1.0 / (9.0 * a) + s / (3.0 * Math.sqrt(a));
        return root > 0.0 ? a * root * root * root : small;
    }

    private static double lanczos(final double[] numerator, final double z) {
        if (z <= 1.0) {
            return polynomial(numerator, z) / polynomial(LANCZOS_DENOMINATOR, z);
        }
        final double r = 1.0 / z;
        double n = numerator[0];
        double d = LANCZOS_DENOMINATOR[0];
        for (int i = 1; i < numerator.length; i++) {
            n = n * r + numerator[i];
            d = d * r + LANCZOS_DENOMINATOR[i];
        }
        return n / d;
    }

    private static double polynomial(final double[] c, final double x) {
        double sum = c[c.length - 1];
        for (int i = c.length - 2; i >= 0; i--) {
            sum = sum * x + c[i];
        }
        return sum;
    }
}
