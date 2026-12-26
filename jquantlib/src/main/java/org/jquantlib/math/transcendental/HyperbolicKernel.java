package org.jquantlib.math.transcendental;

/**
 * Correctly rounded {@code sinh}, {@code cosh} and {@code tanh} for IEEE-754 binary64, round to nearest.
 *
 * <p>Algorithms and constants ported from CORE-MATH ({@code src/binary64/sinh/sinh.c}, Copyright (c) 2023-2026 Alexei
 * Sibidanov and Paul Zimmermann; {@code src/binary64/cosh/cosh.c}, Copyright (c) 2023-2025 Alexei Sibidanov;
 * {@code src/binary64/tanh/tanh.c}, Copyright (c) 2023-2026 Alexei Sibidanov, Cyprien Peignier, Paul Zimmermann;
 * MIT-licensed; see {@code https://core-math.gitlabpages.inria.fr/}).
 *
 * <p>Near zero a polynomial is used, elsewhere {@code exp(|x|)} and {@code exp(-|x|)} with the tables of
 * {@link ExpKernel}. When the error bound of the fast path does not decide the rounding, the calculation is repeated in
 * double-double arithmetic, and the few arguments for which that does not decide it either have their results in a table.
 */
final class HyperbolicKernel {

    /** The bits of a mantissa. */
    private static final long MANTISSA = 0x000fffffffffffffL;

    /** The bits of the largest argument of which sinh and cosh are finite, 710.47586. */
    private static final long MAX = 0x408633ce8fb9f87dL;

    /** 4096/ln(2) */
    private static final double INV_L2 = 0x1.71547652b82fep+12;
    /** ln(2)/4096 in three parts */
    private static final double L2H = 0x1.62e42ffp-13;
    private static final double L2L = 0x1.718432a1b0e26p-47;
    private static final double L2LL = 0x1.9ff0342542fc3p-102;

    /** Fast path: coefficients of (exp(x) - 1)/x for sinh and cosh. */
    private static final double[] CH = { 0x1p+0, 0x1p-1, 0x1.5555555aaaaaep-3, 0x1.55555551c98cp-5 };
    /** Fast path: coefficients of (exp(2x) - 1)/x for tanh. */
    private static final double[] CH2 = { 0x1p+1, 0x1p+1, 0x1.55555557e54ffp+0, 0x1.55555553a12f4p-1 };

    /** Accurate path: the first coefficients of (exp(x) - 1)/x. */
    private static final double[][] EXP = {
            { 0x1p+0, 0x1.6c16bd194535dp-94 },
            { 0x1p-1, -0x1.8259d904fd34fp-93 },
            { 0x1.5555555555555p-3, 0x1.53e93e9f26e62p-57 },
    };

    private static final double[][] SINH_ZERO = {
            { 0x1.5555555555555p-3, 0x1.555555555552fp-57 },
            { 0x1.1111111111111p-7, 0x1.11111115cf00dp-63 },
            { 0x1.a01a01a01a01ap-13, 0x1.a0011c925b85cp-73 },
            { 0x1.71de3a556c734p-19, -0x1.b4e2835532bcdp-73 },
            { 0x1.ae64567f54482p-26, -0x1.defcf17a6ab79p-81 },
    };
    private static final double[][] COSH_ZERO = {
            { 0x1p-1, -0x1.c7e8db669f624p-111 },
            { 0x1.5555555555555p-5, 0x1.5555555556135p-59 },
            { 0x1.6c16c16c16c17p-10, -0x1.f49f4a6e838f2p-65 },
            { 0x1.a01a01a01a01ap-16, 0x1.a4ffbe15316aap-76 },
    };
    private static final double[][] TANH_ZERO = {
            { -0x1.5555555555555p-2, -0x1.5555555554cc4p-56 },
            { 0x1.1111111111111p-3, 0x1.111110f8c0178p-59 },
            { -0x1.ba1ba1ba1ba1cp-5, 0x1.7917c1d676ff5p-59 },
            { 0x1.664f4882c10fap-6, -0x1.9d5cb27c0af28p-63 },
            { -0x1.226e355e6c23cp-7, -0x1.c9674586913f3p-61 },
            { 0x1.d6d3d0e157db3p-9, -0x1.71376fa06ce94p-65 },
            { -0x1.7da36452b5e46p-10, -0x1.aba8d51bd9cp-65 },
            { 0x1.3558247faa32dp-11, -0x1.e0cfb423aedfdp-65 },
            { -0x1.f57d76ea30928p-13, -0x1.c30601213cae9p-67 },
    };

    // The hard cases: argument, result, and which way the result is to be rounded.
    private static final double[][] SINH_DB = {
            { 0x1.364303e1ad8f6p-2, 0x1.3b07e0c779ddap-2, -0x1.bcp-106 },
            { 0x1.4169f234f23b9p-2, 0x1.46b7b3b358f99p-2, -0x1p-56 },
            { 0x1.616cc75d49226p-2, 0x1.687bd068c1c1ep-2, 0x1.ap-111 },
            { 0x1.ae3773250e7d2p-2, 0x1.bafc3479fc9ccp-2, -0x1p-105 },
            { 0x1.b7efa91915c95p-2, 0x1.c59869f17b483p-2, -0x1p-104 },
            { 0x1.d68039861ab53p-2, 0x1.e73b46abb01e1p-2, -0x1.2p-109 },
            { 0x1.e90f16eb88c09p-2, 0x1.fbdd4a37760b7p-2, -0x1.f8p-108 },
            { 0x1.a3fc7e4dd47d1p-1, 0x1.d4b21ebf542fp-1, 0x1.ep-107 },
            { 0x1.aa3b649a96091p-1, 0x1.dd32c5ed1e93p-1, 0x1.8ap-106 },
            { 0x1.c13876341b62ep-1, 0x1.fd1d7f1c8170cp-1, 0x1.72p-105 },
            { 0x1.2f5d3b178914ap+0, 0x1.7b8516ffd2406p+0, -0x1.28p-104 },
            { 0x1.3ffc12b81cbc2p+0, 0x1.9a0ff413a1af3p+0, 0x1.cp-107 },
            { 0x1.44f65dff00782p+0, 0x1.a38a3c3227609p+0, -0x1p-103 },
            { 0x1.7346e3c591a14p+0, 0x1.01e9cfa77b855p+1, 0x1p-102 },
            { 0x1.b6e2c73f41415p+0, 0x1.57e377b3f0b4bp+1, -0x1p-102 },
            { 0x1.dc5059d4e507dp+0, 0x1.9168c60ed5256p+1, 0x1.c6p-104 },
            { 0x1.f737f1e8378c7p+0, 0x1.bffd3f94f40fbp+1, 0x1.a4p-104 },
            { 0x1.3359640329982p+1, 0x1.5e40df3f985bep+2, 0x1.97p-102 },
            { 0x1.58a4ff5adac35p+1, 0x1.d671928665bddp+2, 0x1p-102 },
            { 0x1.8c0a26d055288p+1, 0x1.6056b06a21918p+3, -0x1.bep-102 },
            { 0x1.bc3c2d0c95f52p+1, 0x1.00fef7383a978p+4, 0x1.61p-100 },
            { 0x1.0a19aebb51e9p+3, 0x1.fee8f69c4cd25p+10, 0x1.48p-95 },
            { 0x1.3eb8f61734227p+3, 0x1.4ab1cf45e4e26p+13, 0x1p-90 },
            { 0x1.43a81752eabe7p+3, 0x1.81d364845ecfap+13, -0x1p-90 },
            { 0x1.16369cd53bb69p+4, 0x1.0fbc6c02b1c9p+24, -0x1.9p-81 },
            { 0x1.20e29ea8b51e2p+4, 0x1.08b8abba28abcp+25, 0x1.9bp-79 },
            { 0x1.92a5c27afbe82p+4, 0x1.3c81f9a247253p+35, 0x1p-67 },
            { 0x1.a1e4f11b513d7p+4, 0x1.9a65b6c2e2185p+36, -0x1.bcp-70 },
            { 0x1.c089fcf166171p+4, 0x1.5c452e0e37569p+39, 0x1.4p-69 },
            { 0x1.e42a98b3a0be5p+4, 0x1.938768ca4f8aap+42, 0x1.6dp-62 },
            { 0x1.04db52248cbb8p+5, 0x1.0794072349523p+46, 0x1.0e8p-57 },
            { 0x1.21bc021eeb97ep+5, 0x1.3065064a170fbp+51, 0x1.088p-52 },
            { 0x1.39fc4d3bb711p+5, 0x1.8a4e90733b95ep+55, 0x1.6ep-50 },
            { 0x1.3c895d86e96c9p+5, 0x1.0f33837882a6p+56, -0x1.28p-49 },
            { 0x1.e07e71bfcf06fp+5, 0x1.91ec4412c344fp+85, 0x1p-24 },
            { 0x1.f7216c4b435c9p+5, 0x1.a97e7be23e65ap+89, -0x1p-15 },
            { 0x1.6474c604cc0d7p+6, 0x1.7a8f65ad009bdp+127, -0x1.08p+20 },
            { 0x1.7a60ee15e3e9dp+6, 0x1.62e4dc3bbf53fp+135, 0x1.bp+29 },
            { 0x1.1f0da93354198p+7, 0x1.0bd73b73fc74cp+206, 0x1.59p+102 },
            { 0x1.54cd1fea7663ap+7, 0x1.c90810d354618p+244, 0x1.2p+135 },
            { 0x1.556c678d5e976p+7, 0x1.37e7ac4e7f9b3p+245, 0x1.02p+141 },
            { 0x1.7945e34b18a9ap+7, 0x1.1b0e4936a8c9bp+271, -0x1.fap+166 },
            { 0x1.2da9e5e6af0bp+8, 0x1.27d6fe867d6f6p+434, 0x1.0ap+329 },
            { 0x1.54ceba01331d5p+8, 0x1.9a86785b5ef3ep+490, -0x1.22p+386 },
            { 0x1.9e7b643238a14p+8, 0x1.f5da7fe652978p+596, 0x1p+493 },
            { 0x1.c7206c1b753e4p+8, 0x1.8670de0b68cadp+655, -0x1.78p+548 },
            { 0x1.d6479eba7c971p+8, 0x1.62a88613629b6p+677, -0x1.4p+568 },
            { 0x1.eb9914d4ac1c8p+8, 0x1.2b67eff65dce8p+708, -0x1.02p+603 },
            { 0x1.0bc04af1b09f5p+9, 0x1.7b1d97c902985p+771, 0x1.56p+666 },
            { 0x1.26ee1a46d8c8bp+9, 0x1.fbe20477df4a7p+849, -0x1.55p+745 },
            { 0x1.4a869881f72acp+9, 0x1.9ea7540a3d1f9p+952, -0x1.2dp+848 },
    };
    private static final double[][] COSH_DB = {
            { 0x1.9a5e3cbe1985ep-4, 0x1.01492f72f984bp+0, -0x1p-107 },
            { 0x1.52a11832e847dp-3, 0x1.0381e68cac923p+0, 0x1p-104 },
            { 0x1.bf0305e2c6c37p-3, 0x1.061f4c39e16f2p+0, 0x1p-107 },
            { 0x1.17326ffc09f68p-2, 0x1.099318a43ac8p+0, 0x1p-104 },
            { 0x1.3d27bf16d8bdbp-2, 0x1.0c6091056e06ap+0, -0x1p-107 },
            { 0x1.03923f2b47c07p-1, 0x1.219c1989e3373p+0, -0x1p-54 },
            { 0x1.a6031cd5f93bap-1, 0x1.5bff041b260fep+0, -0x1p-107 },
            { 0x1.104b648f113a1p+0, 0x1.9efdca62b700ap+0, -0x1p-109 },
            { 0x1.1585720f35cd9p+0, 0x1.a5bf3acfde4b2p+0, 0x1p-105 },
            { 0x1.e9cc7ed2e1a7ep+0, 0x1.bb0ff220d8eb5p+1, -0x1p-53 },
            { 0x1.43180ea854696p+1, 0x1.91f1122b6b63ap+2, 0x1p-102 },
            { 0x1.725811dcf6782p+2, 0x1.45ea160ddc71fp+7, -0x1p-100 },
            { 0x1.5afd56f7d565bp+3, 0x1.8ff8e0ccea7cp+14, 0x1p-90 },
            { 0x1.759a2ad4c4d56p+3, 0x1.cb62eec26bd78p+15, -0x1p-92 },
            { 0x1.7fce95ea5c653p+3, 0x1.3bf8009648dcp+16, 0x1p-88 },
            { 0x1.743d5609348acp+4, 0x1.7a87a8bb7fa28p+32, -0x1p-22 },
            { 0x1.e07e71bfcf06fp+5, 0x1.91ec4412c344fp+85, 0x1p-24 },
            { 0x1.6474c604cc0d7p+6, 0x1.7a8f65ad009bdp+127, -0x1p+20 },
            { 0x1.54cd1fea7663ap+7, 0x1.c90810d354618p+244, 0x1p+135 },
            { 0x1.2da9e5e6af0bp+8, 0x1.27d6fe867d6f6p+434, 0x1p+329 },
            { 0x1.d6479eba7c971p+8, 0x1.62a88613629b6p+677, -0x1p+568 },
    };
    private static final double[][] TANH_DB = {
            { 0x1.ac343b179fec4p-3, 0x1.a612499c53078p-3, 0x1p-57 },
            { 0x1.00764a988bf73p-2, 0x1.f676484c0703bp-3, -0x1p-104 },
            { 0x1.17d1e8a63711fp-2, 0x1.110e96a6c2d96p-2, -0x1p-105 },
            { 0x1.291c601a05276p-2, 0x1.210b7d0c03743p-2, 0x1p-56 },
            { 0x1.36f33d51c264dp-2, 0x1.2dbb7b1c91363p-2, -0x1p-106 },
            { 0x1.43eaea23649c3p-2, 0x1.39877ed028641p-2, -0x1p-55 },
            { 0x1.d88d7550b2826p-2, 0x1.b9a3637366afdp-2, 0x1p-56 },
            { 0x1.e611aa58ab608p-2, 0x1.c493dc899e4a6p-2, -0x1p-55 },
            { 0x1.01efe7ac8c15dp-1, 0x1.dc3fe1b524821p-2, -0x1p-104 },
            { 0x1.1005ec0bccabbp-1, 0x1.f20b1c8557dedp-2, -0x1p-55 },
            { 0x1.33dfeb0fa4bfep-1, 0x1.1372f9ee76e99p-1, 0x1p-55 },
            { 0x1.49f24ac5cac35p-1, 0x1.22c495ff06104p-1, -0x1p-104 },
    };

    private HyperbolicKernel() {
    }

    static double sinh(final double x) {
        return Math.copySign(1.0, x) * sinhOfPositive(Math.abs(x));
    }

    private static double sinhOfPositive(final double x) {
        final long bits = Double.doubleToRawLongBits(x);
        if ( bits < 0x3fd0000000000000L ) { // x < 0.25
            if ( bits < 0x3e57137449123ef7L ) {
                return Math.fma(x, 0x1p-55, x);
            }
            final double x2 = x * x;
            final double x3 = x2 * x;
            final double x4 = x2 * x2;
            final double p = x3 * ((0x1.5555555555555p-3 + x2 * 0x1.111111111151ep-7)
                    + x4 * ((0x1.a01a019d0c767p-13 + x2 * 0x1.71de444a96e11p-19) + x4 * 0x1.ae8465375242p-26));
            final double e = x3 * 0x1.cp-53;
            final double lb = x + (p - e);
            final double ub = x + (p + e);
            return lb == ub ? lb : sinhZero(x);
        }
        if ( bits > MAX ) {
            return x + Double.POSITIVE_INFINITY; // infinity or NaN
        }
        return combine(x, bits, -1.0, SINH_DB);
    }

    static double cosh(final double x) {
        final double ax = Math.abs(x);
        final long bits = Double.doubleToRawLongBits(ax);
        if ( bits < 0x3fc0000000000000L ) { // |x| < 0.125
            if ( bits < 0x3e50000000000000L ) {
                return Math.fma(ax, 0x1p-55, 1.0);
            }
            final double x2 = ax * ax;
            final double x4 = x2 * x2;
            final double p = x2 * ((0x1p-1 + x2 * 0x1.5555555555554p-5)
                    + x4 * ((0x1.6c16c16c1d0cp-10 + x2 * 0x1.a01a0075066b4p-16) + x4 * 0x1.27faff8dcc1c8p-22));
            final double e = x2 * 0x1.84p-51;
            final double lb = 1.0 + (p - e);
            final double ub = 1.0 + (p + e);
            return lb == ub ? lb : coshZero(ax);
        }
        if ( bits > MAX ) {
            return ax + Double.POSITIVE_INFINITY; // infinity or NaN
        }
        return combine(ax, bits, 1.0, COSH_DB);
    }

    static double tanh(final double x) {
        return Math.copySign(1.0, x) * tanhOfPositive(Math.abs(x));
    }

    private static double tanhOfPositive(final double x) {
        final long bits = Double.doubleToRawLongBits(x);
        if ( bits >= 0x40330fc1931f09caL ) {
            return bits > 0x7ff0000000000000L ? x : 1.0;
        }
        if ( bits < 0x3fd0000000000000L ) { // x < 0.25
            return tanhSmall(x, bits);
        }
        // tanh(x) = 1 - 2 exp(-2x)/(1 + exp(-2x))
        final double v0 = Math.fma(x, -2.0 * INV_L2, 0x1.8000004p+25);
        final long jt = Double.doubleToRawLongBits(v0);
        final double t = Double.longBitsToDouble(jt & -(1L << 27)) - 0x1.8p25;
        final int i1 = (int) (jt >>> 27) & 0x3f;
        final int i0 = (int) (jt >>> 33) & 0x3f;
        final long ie = (jt << 13) >> 52;
        final double sp = Double.longBitsToDouble((1023 + ie) << 52);
        final double t0h = ExpKernel.T0_HI[i0];
        final double t1h = ExpKernel.T1_HI[i1];
        final double h = t0h * t1h;
        final double th = h * sp;
        final double tl = (t0h * ExpKernel.T1_LO[i1] + t1h * ExpKernel.T0_LO[i0] + Math.fma(t0h, t1h, -h)) * sp;
        final double[] lo = new double[1];
        if ( bits < 0x400d76c8b4395810L ) { // x < 3.683
            final double dx = (-0.5 * L2H * t - x) + 0.5 * L2L * t;
            final double dx2 = dx * dx;
            final double p = dx * ((CH2[0] + dx * CH2[1]) + dx2 * (CH2[2] + dx * CH2[3]));
            final double eh = fastTwoSum(th, tl + th * p, lo);
            final double el = lo[0];
            final double qh = fastTwoSum(1.0, eh, lo);
            final double ql = el + lo[0];
            final double rqh = 1.0 / qh;
            final double rql = (ql * rqh + Math.fma(rqh, qh, -1.0)) * -rqh;
            final double ph = multiplyAndSum(eh, el, rqh, rql, lo);
            final double pl = lo[0];
            final double e = eh * 0x1.0dp-62;
            final double rh = 2.0 * fastTwoSum(0.5, -ph, lo);
            final double rl = 2.0 * (lo[0] - pl);
            final double lb = rh + (rl - e);
            final double ub = rh + (rl + e);
            if ( lb == ub ) {
                return lb;
            }
        } else {
            final double dx = Math.fma(-0x1.62e42fefa39efp-14, t, -x);
            final double dx2 = dx * dx;
            final double p = dx * ((CH2[0] + dx * CH2[1]) + dx2 * (CH2[2] + dx * CH2[3]));
            final double r = th + (p + ((2.0 * 0x1.3p-55) * x)) * th;
            final double e = r * 0x1.1p-49;
            final double rh = (2.0 * r) / (1.0 + r);
            final double lb = 1.0 - (rh + e);
            final double ub = 1.0 - (rh - e);
            if ( lb == ub ) {
                return lb;
            }
        }
        final double eh = expAccurate(-2.0 * x, t, th, tl, true, lo);
        final double el = lo[0];
        double qh = fastTwoSum(1.0, eh, lo);
        qh = fastTwoSum(qh, el + lo[0], lo);
        final double ql = lo[0];
        final double rqh = 1.0 / qh;
        final double rql = (ql * rqh + Math.fma(rqh, qh, -1.0)) * -rqh;
        final double ph = multiplyAndSum(eh, el, rqh, rql, lo);
        final double pl = lo[0];
        double rh = fastTwoSum(0.5, -ph, lo);
        rh = fastTwoSum(rh, lo[0] - pl, lo);
        final double result = 2.0 * rh + 2.0 * lo[0];
        return isNearPowerOfTwo(lo[0], 32) ? database(TANH_DB, x, result) : result;
    }

    /** (exp(x) + sign exp(-x))/2 for 0.125 <= x < 710.48, the common part of sinh (sign = -1) and cosh (sign = 1). */
    private static double combine(final double x, final long bits, final double sign, final double[][] hardCases) {
        final double v0 = Math.fma(x, INV_L2, 0x1.8000002p+26);
        final long jt = Double.doubleToRawLongBits(v0);
        final double t = Double.longBitsToDouble(jt & -(1L << 26)) - 0x1.8p26;
        final long il = (jt << 14) >>> 40;
        final long jl = -il;
        final int i1 = (int) il & 0x3f;
        final int i0 = (int) (il >> 6) & 0x3f;
        final long ie = il >> 12;
        final int j1 = (int) jl & 0x3f;
        final int j0 = (int) (jl >> 6) & 0x3f;
        final long je = jl >> 12;
        final double t0h = ExpKernel.T0_HI[i0];
        final double t1h = ExpKernel.T1_HI[i1];
        double th = t0h * t1h;
        double tl = t0h * ExpKernel.T1_LO[i1] + t1h * ExpKernel.T0_LO[i0] + Math.fma(t0h, t1h, -th);
        final double dx = (x - L2H * t) + L2L * t;
        final double dx2 = dx * dx;
        final double pp = dx * ((CH[0] + dx * CH[1]) + dx2 * (CH[2] + dx * CH[3]));

        if ( bits > 0x40425e4f7b2737faL ) { // x > 36.74: exp(-x) is too small to matter
            final double sp = Double.longBitsToDouble((1021 + ie) << 52);
            final double rl = tl + th * pp;
            final double e = 0x1.1b6p-63 * th;
            final double lb = th + (rl - e);
            final double ub = th + (rl + e);
            if ( lb == ub ) {
                return (lb * sp) * 2.0;
            }
            final double[] lo = new double[1];
            th = expAccurate(x, t, th, tl, false, lo);
            th = fastTwoSum(th, lo[0], lo);
            tl = lo[0];
            final double result = (th + tl) * 2.0 * sp;
            return isNearPowerOfTwo(tl, 8) ? database(hardCases, x, result) : result;
        }

        final double sp = Double.longBitsToDouble((1022 + ie) << 52);
        final double sm = Double.longBitsToDouble((1022 + je) << 52);
        final double q0h = ExpKernel.T0_HI[j0];
        final double q1h = ExpKernel.T1_HI[j1];
        double qh = q0h * q1h;
        double ql = q0h * ExpKernel.T1_LO[j1] + q1h * ExpKernel.T0_LO[j0] + Math.fma(q0h, q1h, -qh);
        th *= sp;
        tl *= sp;
        qh *= sm;
        ql *= sm;
        final double mx = -dx;
        final double pm = mx * ((CH[0] + mx * CH[1]) + dx2 * (CH[2] + mx * CH[3]));

        double rh;
        double rl;
        final double e;
        if ( x > 5.0 ) {
            rh = th;
            rl = (tl + sign * (qh + qh * pm)) + th * pp;
            e = 0x1.202p-63 * rh;
        } else {
            rh = th + sign * qh;
            rl = ((th - rh) + sign * qh) + sign * (ql + qh * pm) + (tl + th * pp);
            e = 0x1.c0ap-62 * rh;
        }
        final double lb = rh + (rl - e);
        final double ub = rh + (rl + e);
        if ( lb == ub ) {
            return lb;
        }

        final double[] lo = new double[1];
        th = expAccurate(x, t, th, tl, false, lo);
        tl = lo[0];
        if ( bits > 0x403f666666666666L ) { // x > 31.4
            ql = 0.0;
        } else {
            qh = expAccurate(-x, -t, qh, ql, false, lo);
            ql = lo[0];
        }
        rh = th + sign * qh;
        rl = (((th - rh) + sign * qh) + sign * ql) + tl;
        rh = fastTwoSum(rh, rl, lo);
        rl = lo[0];
        final double result = rh + rl;
        return isNearPowerOfTwo(rl, 8) ? database(hardCases, x, result) : result;
    }

    private static double tanhSmall(final double x, final long bits) {
        if ( bits <= 0x3e4d12ed0af1a27fL ) {
            return bits == 0L ? x : Math.fma(x, -0x1p-55, x);
        }
        final double x2 = x * x;
        final double x3 = x2 * x;
        final double x4 = x2 * x2;
        final double x8 = x4 * x4;
        final double p1 = (-0x1.226e17d1bc09bp-7 + x2 * 0x1.d6c64dfba2565p-9)
                + x4 * (-0x1.7bdd094d327afp-10 + x2 * 0x1.1535ad0c31d0ep-11);
        double p0 = (-0x1.5555555555555p-2 + x2 * 0x1.1111111110f33p-3)
                + x4 * (-0x1.ba1ba1b9b8ea6p-5 + x2 * 0x1.664f4838e0a43p-6);
        p0 += x8 * p1;
        p0 *= x3;
        final double rh = x + p0;
        final double rl = p0 - (rh - x);
        final double e = x3 * 0x1.c0p-52;
        final double lb = rh + (rl - e);
        final double ub = rh + (rl + e);
        return lb == ub ? lb : tanhZero(x);
    }

    // ---------------- accurate paths near zero ----------------

    private static double sinhZero(final double x) {
        final double x2 = x * x;
        final double x2l = Math.fma(x, x, -x2);
        final double[] lo = { x2 * (0x1.6124613aef206p-33 + x2 * (0x1.ae7f36beea815p-41 + x2 * 0x1.95785063cd974p-49)) };
        final double y1 = polynomial(x2, x2l, SINH_ZERO, false, lo);
        final double h = y1 * x;
        lo[0] = Math.fma(y1, x, -h) + lo[0] * x;
        return sumNearZero(x, multiply(h, lo[0], x2, x2l, lo), lo);
    }

    private static double coshZero(final double x) {
        final double x2 = x * x;
        final double x2l = Math.fma(x, x, -x2);
        final double[] lo = { x2 * (0x1.27e4fb7789f5cp-22
                + x2 * (0x1.1eed8eff9089cp-29 + x2 * (0x1.939749ce13dadp-37 + x2 * 0x1.ae9891efb6691p-45))) };
        final double y1 = polynomial(x2, x2l, COSH_ZERO, false, lo);
        final double result = sumNearZero(1.0, multiply(y1, lo[0], x2, x2l, lo), lo);
        return (Double.doubleToRawLongBits(lo[0]) & MANTISSA) == MANTISSA ? database(COSH_DB, x, result) : result;
    }

    private static double tanhZero(final double x) {
        final double x2 = x * x;
        final double x2l = Math.fma(x, x, -x2);
        final double[] lo = { x2 * (0x1.967e0a63ca836p-14 + x2 * (-0x1.497b99d2a77d1p-15
                + x2 * (0x1.0ae346258cbdep-16 + x2 * (-0x1.aade68fb2f076p-18 + x2 * 0x1.22e609bf8671fp-19)))) };
        final double y1 = polynomial(x2, x2l, TANH_ZERO, true, lo);
        final double h = y1 * x;
        final double y0 = fastTwoSum(h, Math.fma(y1, x, -h) + lo[0] * x, lo);
        final double result = sumNearZero(x, multiplyAndSum(y0, lo[0], x2, x2l, lo), lo);
        return x == TANH_DB[0][0] ? database(TANH_DB, x, result) : result;
    }

    /**
     * {@code a + (bh + lo)} rounded once: when the second part is a power of two, the sum may lie on the middle between
     * two numbers, and the sign of the third part decides. Leaves the second part in {@code lo}.
     */
    private static double sumNearZero(final double a, final double bh, final double[] lo) {
        final double bl = lo[0];
        final double y0 = fastTwoSum(a, bh, lo);
        double y1 = fastTwoSum(lo[0], bl, lo);
        long bits = Double.doubleToRawLongBits(y1);
        if ( (bits & MANTISSA) == 0L ) {
            bits += (Double.doubleToRawLongBits(lo[0]) ^ bits) < 0L ? -1L : 1L;
            y1 = Double.longBitsToDouble(bits);
        }
        lo[0] = y1;
        return y0 + y1;
    }

    // ---------------- double-double arithmetic; lo receives the lower part ----------------

    /** exp(x) for x near t ln(2)/4096, where th + tl is exp(t ln(2)/4096). */
    private static double expAccurate(final double x, final double t, final double th, final double tl,
            final boolean renormalize, final double[] lo) {
        final double dx = x - L2H * t;
        double dxl = L2L * t;
        final double dxll = L2LL * t + Math.fma(L2L, t, -dxl);
        final double dxh = dx + dxl;
        dxl = ((dx - dxh) + dxl) + dxll;
        lo[0] = dxh * (0x1.5555555555555p-5 + dxh * (0x1.11111113e93e9p-7 + dxh * 0x1.6c16c169400a7p-10));
        double fh = polynomial(dxh, dxl, EXP, renormalize, lo);
        fh = multiply(dxh, dxl, fh, lo[0], renormalize, lo);
        fh = multiply(th, tl, fh, lo[0], renormalize, lo);
        final double fl = lo[0];
        final double zh = th + fh;
        final double zl = (th - zh) + fh;
        final double uh = zh + tl;
        final double ul = ((zh - uh) + tl) + zl;
        final double vh = uh + fl;
        lo[0] = ((uh - vh) + fl) + ul;
        return vh;
    }

    /** The polynomial with the coefficients c; at entry lo is the part above them. */
    private static double polynomial(final double xh, final double xl, final double[][] c, final boolean renormalize,
            final double[] lo) {
        int i = c.length - 1;
        double ch = fastTwoSum(c[i][0], lo[0], lo);
        double cl = lo[0] + c[i][1];
        while ( --i >= 0 ) {
            ch = multiply(xh, xl, ch, cl, renormalize, lo);
            cl = lo[0];
            ch = fastTwoSum(c[i][0], ch, lo);
            cl = (cl + c[i][1]) + lo[0];
        }
        lo[0] = cl;
        return ch;
    }

    private static double multiply(final double xh, final double xl, final double ch, final double cl,
            final boolean renormalize, final double[] lo) {
        return renormalize ? multiplyAndSum(xh, xl, ch, cl, lo) : multiply(xh, xl, ch, cl, lo);
    }

    private static double multiply(final double xh, final double xl, final double ch, final double cl, final double[] lo) {
        final double h = xh * ch;
        lo[0] = Math.fma(xh, ch, -h) + xh * cl + xl * ch;
        return h;
    }

    private static double multiplyAndSum(final double xh, final double xl, final double ch, final double cl,
            final double[] lo) {
        final double h = xh * ch;
        return fastTwoSum(h, Math.fma(xh, ch, -h) + (xh * cl + xl * ch), lo);
    }

    /** x + y for |x| >= |y|, with the rounding error in lo. */
    private static double fastTwoSum(final double x, final double y, final double[] lo) {
        final double s = x + y;
        lo[0] = y - (s - x);
        return s;
    }

    // ---------------- hard cases ----------------

    /** The mantissa is at most n units away from zero: the calculation does not decide the rounding. */
    private static boolean isNearPowerOfTwo(final double low, final int n) {
        return ((Double.doubleToRawLongBits(low) + n) & MANTISSA) <= 2 * n;
    }

    /** The result for x > 0 from the table, or the calculated value if the table does not have it. */
    private static double database(final double[][] db, final double x, final double value) {
        int a = 0;
        int b = db.length - 1;
        while ( a <= b ) {
            final int m = (a + b) >>> 1;
            if ( db[m][0] < x ) {
                a = m + 1;
            } else if ( db[m][0] == x ) {
                return db[m][1] + db[m][2];
            } else {
                b = m - 1;
            }
        }
        return value;
    }
}
