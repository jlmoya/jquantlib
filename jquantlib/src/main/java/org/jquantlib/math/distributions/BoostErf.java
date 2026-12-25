/*
 (C) Copyright John Maddock 2006.
 (C) Copyright Matt Borland 2024.

 Java port of erf_imp and erf_inv_imp in Boost.Math
 (boost/math/special_functions/erf.hpp and detail/erf_inv.hpp).
 Use, modification and distribution are subject to the
 Boost Software License, Version 1.0. (See
 http://www.boost.org/LICENSE_1_0.txt)
 */
package org.jquantlib.math.distributions;

import org.jquantlib.QL;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Boost's complementary error function and its inverse, in double precision. C++ QuantLib takes the normal distribution from Boost
 * in some places, and other formulas for the same function differ in the last bits.
 */
final class BoostErf {

    /** {@code y + p(x) / q(x)}, with coefficients from the lowest power up. */
    private record Rational(double y, double[] p, double[] q) {
        double ratio(final double x) {
            return polynomial(p, x) / polynomial(q, x);
        }
    }

    /** For z below 0.5, 1.5, 2.5, 4.5 and 28. */
    private static final Rational[] ERF = {
        new Rational(1.044948577880859375f,
            new double[] {0.0834305892146531832907, -0.338165134459360935041, -0.0509990735146777432841,
                -0.00772758345802133288487, -0.000322780120964605683831},
            new double[] {1.0, 0.455004033050794024546, 0.0875222600142252549554, 0.00858571925074406212772,
                0.000370900071787748000569}),
        new Rational(0.405935764312744140625f,
            new double[] {-0.098090592216281240205, 0.178114665841120341155, 0.191003695796775433986,
                0.0888900368967884466578, 0.0195049001251218801359, 0.00180424538297014223957},
            new double[] {1.0, 1.84759070983002217845, 1.42628004845511324508, 0.578052804889902404909,
                0.12385097467900864233, 0.0113385233577001411017, 0.337511472483094676155e-5}),
        new Rational(0.50672817230224609375f,
            new double[] {-0.0243500476207698441272, 0.0386540375035707201728, 0.04394818964209516296,
                0.0175679436311802092299, 0.00323962406290842133584, 0.000235839115596880717416},
            new double[] {1.0, 1.53991494948552447182, 0.982403709157920235114, 0.325732924782444448493,
                0.0563921837420478160373, 0.00410369723978904575884}),
        new Rational(0.5405750274658203125f,
            new double[] {0.00295276716530971662634, 0.0137384425896355332126, 0.00840807615555585383007,
                0.00212825620914618649141, 0.000250269961544794627958, 0.113212406648847561139e-4},
            new double[] {1.0, 1.04217814166938418171, 0.442597659481563127003, 0.0958492726301061423444,
                0.0105982906484876531489, 0.000479411269521714493907}),
        new Rational(0.5579090118408203125f,
            new double[] {0.00628057170626964891937, 0.0175389834052493308818, -0.212652252872804219852,
                -0.687717681153649930619, -2.5518551727311523996, -3.22729451764143718517,
                -2.8175401114513378771},
            new double[] {1.0, 2.79257750980575282228, 11.0567237927800161565, 15.930646027911794143,
                22.9367376522880577224, 13.5064170191802889145, 5.48409182238641741584})
    };

    /** For p up to 0.5, q from 0.25, and then x = sqrt(-log(q)) below 3, 6, 18, 44 and above. */
    private static final Rational[] INVERSE = {
        new Rational(0.0891314744949340820313f,
            new double[] {-0.000508781949658280665617, -0.00836874819741736770379, 0.0334806625409744615033,
                -0.0126926147662974029034, -0.0365637971411762664006, 0.0219878681111168899165,
                0.00822687874676915743155, -0.00538772965071242932965},
            new double[] {1.0, -0.970005043303290640362, -1.56574558234175846809, 1.56221558398423026363,
                0.662328840472002992063, -0.71228902341542847553, -0.0527396382340099713954,
                0.0795283687341571680018, -0.00233393759374190016776, 0.000886216390456424707504}),
        new Rational(2.249481201171875f,
            new double[] {-0.202433508355938759655, 0.105264680699391713268, 8.37050328343119927838,
                17.6447298408374015486, -18.8510648058714251895, -44.6382324441786960818,
                17.445385985570866523, 21.1294655448340526258, -3.67192254707729348546},
            new double[] {1.0, 6.24264124854247537712, 3.9713437953343869095, -28.6608180499800029974,
                -20.1432634680485188801, 48.5609213108739935468, 10.8268667355460159008,
                -22.6436933413139721736, 1.72114765761200282724}),
        new Rational(0.807220458984375f,
            new double[] {-0.131102781679951906451, -0.163794047193317060787, 0.117030156341995252019,
                0.387079738972604337464, 0.337785538912035898924, 0.142869534408157156766,
                0.0290157910005329060432, 0.00214558995388805277169, -0.679465575181126350155e-6,
                0.285225331782217055858e-7, -0.681149956853776992068e-9},
            new double[] {1.0, 3.46625407242567245975, 5.38168345707006855425, 4.77846592945843778382,
                2.59301921623620271374, 0.848854343457902036425, 0.152264338295331783612,
                0.01105924229346489121}),
        new Rational(0.93995571136474609375f,
            new double[] {-0.0350353787183177984712, -0.00222426529213447927281, 0.0185573306514231072324,
                0.00950804701325919603619, 0.00187123492819559223345, 0.000157544617424960554631,
                0.460469890584317994083e-5, -0.230404776911882601748e-9, 0.266339227425782031962e-11},
            new double[] {1.0, 1.3653349817554063097, 0.762059164553623404043, 0.220091105764131249824,
                0.0341589143670947727934, 0.00263861676657015992959, 0.764675292302794483503e-4}),
        new Rational(0.98362827301025390625f,
            new double[] {-0.0167431005076633737133, -0.00112951438745580278863, 0.00105628862152492910091,
                0.000209386317487588078668, 0.149624783758342370182e-4, 0.449696789927706453732e-6,
                0.462596163522878599135e-8, -0.281128735628831791805e-13, 0.99055709973310326855e-16},
            new double[] {1.0, 0.591429344886417493481, 0.138151865749083321638, 0.0160746087093676504695,
                0.000964011807005165528527, 0.275335474764726041141e-4, 0.282243172016108031869e-6}),
        new Rational(0.99714565277099609375f,
            new double[] {-0.0024978212791898131227, -0.779190719229053954292e-5, 0.254723037413027451751e-4,
                0.162397777342510920873e-5, 0.396341011304801168516e-7, 0.411632831190944208473e-9,
                0.145596286718675035587e-11, -0.116765012397184275695e-17},
            new double[] {1.0, 0.207123112214422517181, 0.0169410838120975906478, 0.000690538265622684595676,
                0.145007359818232637924e-4, 0.144437756628144157666e-6, 0.509761276599778486139e-9}),
        new Rational(0.99941349029541015625f,
            new double[] {-0.000539042911019078575891, -0.28398759004727721098e-6, 0.899465114892291446442e-6,
                0.229345859265920864296e-7, 0.225561444863500149219e-9, 0.947846627503022684216e-12,
                0.135880130108924861008e-14, -0.348890393399948882918e-21},
            new double[] {1.0, 0.0845746234001899436914, 0.00282092984726264681981, 0.468292921940894236786e-4,
                0.399968812193862100054e-6, 0.161809290887904476097e-8, 0.231558608310259605225e-11})
    };

    private static final double[] ERF_SHIFT = {0.0, 0.5, 1.5, 3.5};
    private static final double[] INVERSE_SHIFT = {0.0, 0.25, 1.125, 3.0, 6.0, 18.0, 44.0};

    private BoostErf() {
    }

    static double erfc(final double x) {
        QL.require(!Double.isNaN(x), "argument of erfc is not a number");
        if (x < -0.5) {
            return 2.0 - erfcTail(-x);
        }
        if (x < 0.5) {
            return x < 0.0 ? 1.0 + erfSmall(-x) : 1.0 - erfSmall(x);
        }
        return erfcTail(x);
    }

    static double erfcInv(final double z) {
        QL.require(z > 0.0 && z < 2.0, "argument of the inverse erfc must be between 0 and 2");
        if (z > 1.0) {
            final double q = 2.0 - z;
            return -erfInv(1.0 - q, q);
        }
        return erfInv(1.0 - z, z);
    }

    private static double erfSmall(final double z) {
        if (z == 0.0) {
            return 0.0;
        }
        if (z < 1.0e-10) {
            return z * 1.125 + z * 0.003379167095512573896158903121545171688;
        }
        return z * (ERF[0].y + ERF[0].ratio(z * z));
    }

    private static double erfcTail(final double z) {
        if (z >= 28.0) {
            return 0.0;
        }
        if (z < 1.5) {
            return (ERF[1].y + ERF[1].ratio(z - ERF_SHIFT[1])) * (JQuantMath.exp(-z * z) / z);
        }
        final int i = z < 2.5 ? 2 : z < 4.5 ? 3 : 4;
        final double r = ERF[i].y + ERF[i].ratio(i == 4 ? 1.0 / z : z - ERF_SHIFT[i]);
        // z squared in two parts, so that the exponential keeps its accuracy
        final int exponent = Math.getExponent(z) + 1;
        final double hi = Math.scalb(Math.floor(Math.scalb(z, 26 - exponent)), exponent - 26);
        final double lo = z - hi;
        final double square = z * z;
        final double error = ((hi * hi - square) + 2.0 * hi * lo) + lo * lo;
        return r * (JQuantMath.exp(-square) * JQuantMath.exp(-error) / z);
    }

    private static double erfInv(final double p, final double q) {
        if (p <= 0.5) {
            final double g = p * (p + 10.0);
            return g * INVERSE[0].y + g * INVERSE[0].ratio(p);
        }
        if (q >= 0.25) {
            return Math.sqrt(-2.0 * JQuantMath.log(q)) / (INVERSE[1].y + INVERSE[1].ratio(q - INVERSE_SHIFT[1]));
        }
        final double x = Math.sqrt(-JQuantMath.log(q));
        final int i = x < 3.0 ? 2 : x < 6.0 ? 3 : x < 18.0 ? 4 : x < 44.0 ? 5 : 6;
        return INVERSE[i].y * x + INVERSE[i].ratio(x - INVERSE_SHIFT[i]) * x;
    }

    /** Even and odd powers apart, in Boost's order of operations. */
    private static double polynomial(final double[] a, final double x) {
        final double x2 = x * x;
        final int top = a.length - 1;
        double first = a[top];
        double second = a[top - 1];
        for (int i = top - 2; i >= 0; i -= 2) {
            first = first * x2 + a[i];
        }
        for (int i = top - 3; i >= 0; i -= 2) {
            second = second * x2 + a[i];
        }
        return top % 2 == 0 ? first + second * x : first * x + second;
    }
}
