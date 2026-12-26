/*
 Copyright (C) 2009 Jose Coll
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.
 */

/*
 Copyright (C) 2004 Ferdinando Ametrano
 */

package org.jquantlib.pricingengines;

import org.jquantlib.QL;
import org.jquantlib.instruments.AssetOrNothingPayoff;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Option.Type;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.CumulativeNormalDistribution;
import org.jquantlib.math.transcendental.JQuantMath;

/**
 * Analytic formula for American exercise payoff at-hit options.
 *
 * <p>Java port of QuantLib v1.44.1 {@code AmericanPayoffAtHit} (ql/pricingengines/americanpayoffathit.cpp).
 *
 * <p>Phase 5e.5b-CFC-d-53: fix legacy bug — the 2009 port used
 * {@code variance >= Math.E} (Euler's number ~2.718) which made any realistic variance fall through to the untested
 * else branch with {@code cum_d1 = cum_d2 = 0}.  The C++ reference uses {@code QL_EPSILON} (machine epsilon) here.
 *
 * @author Jose Coll (original 2009 port)
 * @author JQuantLib migration (epsilon fix, 2026)
 */
public class AmericanPayoffAtHit {

    private final double spot;
    private final double variance;
    private final double stdDev;
    private final double strike, forward;
    private final double mu, lambda, muPlusLambda, muMinusLambda, log_H_S;
    private final double alpha, beta, DalphaDd1, DbetaDd2;
    private final double cum_d1, cum_d2, n_d1, n_d2;
    private final boolean inTheMoney;

    private final transient double X;
    private transient double K;
    private transient double D1, D2;

    /** The logarithm of N(x), with the asymptotic tail where N(x) underflows. */
    public static double logCumulativeNormal(final double x) {
        if ( x > -30.0 ) {
            return JQuantMath.log(new CumulativeNormalDistribution().op(x));
        }
        final double z2 = 1.0 / (x * x);
        return -0.5 * x * x - JQuantMath.log(-x) - 0.5 * JQuantMath.log(Constants.M_TWOPI)
                + Math.log1p(-z2 * (1.0 - z2 * (3.0 - 15.0 * z2)));
    }

    public AmericanPayoffAtHit(final double spot, final double discount, final double dividendDiscount,
            final double variance, final StrikedTypePayoff strikedTypePayoff) {
        QL.require(spot > 0.0, "positive spot value required");
        QL.require(discount > 0.0, "positive discount required");
        QL.require(dividendDiscount > 0.0, "positive dividend discount required");
        QL.require(variance >= 0.0, "negative variance not allowed");

        this.spot = spot;
        this.variance = variance;
        this.stdDev = Math.sqrt(variance);
        this.strike = strikedTypePayoff.strike();
        this.log_H_S = JQuantMath.log(strike / spot);

        final Option.Type optionType = strikedTypePayoff.optionType();

        final double cumMinusD1, cumMinusD2;
        double alpha, beta, DalphaDd1, DbetaDd2, forward, X;

        // Phase 5e.5b-CFC-d-53: was Math.E (legacy bug); C++ uses QL_EPSILON.
        if ( variance >= Constants.QL_EPSILON ) {
            if ( discount == 0.0 && dividendDiscount == 0.0 ) {
                mu = -0.5;
                lambda = 0.5;
            } else if ( discount == 0.0 ) {
                throw new LibraryException("null discount not handled yet");
            } else {
                mu = JQuantMath.log(dividendDiscount / discount) / variance - 0.5;
                lambda = Math.sqrt(mu * mu - 2.0 * JQuantMath.log(discount) / variance);
            }
            D1 = log_H_S / stdDev + lambda * stdDev;
            D2 = D1 - 2.0 * lambda * stdDev;
            final CumulativeNormalDistribution f = new CumulativeNormalDistribution();
            cum_d1 = f.op(D1);
            cum_d2 = f.op(D2);
            // N(-d) directly, since 1 - N(d) loses the tail to cancellation
            cumMinusD1 = f.op(-D1);
            cumMinusD2 = f.op(-D2);
            n_d1 = f.derivative(D1);
            n_d2 = f.derivative(D2);
        } else {
            mu = JQuantMath.log(dividendDiscount / discount) / variance - 0.5;
            lambda = Math.sqrt(mu * mu - 2.0 * JQuantMath.log(discount) / variance);
            if ( log_H_S > 0 ) {
                cum_d1 = 1.0;
                cum_d2 = 1.0;
            } else {
                cum_d1 = 0.0;
                cum_d2 = 0.0;
            }
            n_d1 = 0.0;
            n_d2 = 0.0;
            cumMinusD1 = 1.0 - cum_d1;
            cumMinusD2 = 1.0 - cum_d2;
        }

        if ( optionType.equals(Type.Call) ) {
            if ( strike > spot ) {
                alpha = cumMinusD1;
                DalphaDd1 = -n_d1;
                beta = cumMinusD2;
                DbetaDd2 = -n_d2;
            } else {
                alpha = 0.5;
                DalphaDd1 = 0.0;
                beta = 0.5;
                DbetaDd2 = 0.0;
            }
        } else if ( optionType.equals(Type.Put) ) {
            if ( strike < spot ) {
                alpha = cum_d1;
                DalphaDd1 = n_d1;
                beta = cum_d2;
                DbetaDd2 = n_d2;
            } else {
                alpha = 0.5;
                DalphaDd1 = 0.0;
                beta = 0.5;
                DbetaDd2 = 0.0;
            }
        } else {
            throw new LibraryException("invalid option type");
        }

        muPlusLambda = mu + lambda;
        muMinusLambda = mu - lambda;
        inTheMoney = (optionType.equals(Type.Call) && strike < spot) || (optionType.equals(Type.Put) && strike > spot);

        if ( inTheMoney ) {
            forward = 1.0;
            X = 1.0;
        } else {
            forward = JQuantMath.pow(strike / spot, muPlusLambda);
            X = JQuantMath.pow(strike / spot, muMinusLambda);
            // At small variance a power can overflow where the probability that it multiplies underflows. The product
            // is finite, so it is taken in logs.
            final double sign = optionType.equals(Type.Call) ? -1.0 : 1.0;
            if ( !Double.isFinite(forward) && variance >= Constants.QL_EPSILON ) {
                alpha = JQuantMath.exp(muPlusLambda * log_H_S + logCumulativeNormal(sign * D1));
                DalphaDd1 = sign * JQuantMath.exp(
                        muPlusLambda * log_H_S - 0.5 * D1 * D1 - 0.5 * JQuantMath.log(Constants.M_TWOPI));
                forward = 1.0;
            }
            if ( !Double.isFinite(X) && variance >= Constants.QL_EPSILON ) {
                beta = JQuantMath.exp(muMinusLambda * log_H_S + logCumulativeNormal(sign * D2));
                DbetaDd2 = sign * JQuantMath.exp(
                        muMinusLambda * log_H_S - 0.5 * D2 * D2 - 0.5 * JQuantMath.log(Constants.M_TWOPI));
                X = 1.0;
            }
        }
        this.alpha = alpha;
        this.beta = beta;
        this.DalphaDd1 = DalphaDd1;
        this.DbetaDd2 = DbetaDd2;
        this.forward = forward;
        this.X = X;

        if (strikedTypePayoff instanceof CashOrNothingPayoff cnp) {
            K = cnp.getCashPayoff();
        }

        if (strikedTypePayoff instanceof AssetOrNothingPayoff aoo) {
            if ( inTheMoney ) {
                K = spot;
            } else {
                K = aoo.strike();
            }
        }
    }

    public double value() {
        return K * (forward * alpha + X * beta);
    }

    public double delta() {
        final double tempDelta = -spot * stdDev;
        final double DalphaDs = DalphaDd1 / tempDelta;
        final double DbetaDs = DbetaDd2 / tempDelta;

        final double DforwardDs, DXDs;
        if ( inTheMoney ) {
            DforwardDs = 0.0;
            DXDs = 0.0;
        } else {
            DforwardDs = -muPlusLambda * forward / spot;
            DXDs = -muMinusLambda * X / spot;
        }

        return K * (DalphaDs * forward + alpha * DforwardDs + DbetaDs * X + beta * DXDs);
    }

    public double gamma() {
        final double tempDelta = -spot * stdDev;
        final double DalphaDs = DalphaDd1 / tempDelta;
        final double DbetaDs = DbetaDd2 / tempDelta;
        final double D2alphaDs2 = -DalphaDs / spot * (1 - D1 / stdDev);
        final double D2betaDs2 = -DbetaDs / spot * (1 - D2 / stdDev);

        final double DforwardDs, DXDs, D2forwardDs2, D2XDs2;
        if ( inTheMoney ) {
            DforwardDs = 0.0;
            DXDs = 0.0;
            D2forwardDs2 = 0.0;
            D2XDs2 = 0.0;
        } else {
            DforwardDs = -muPlusLambda * forward / spot;
            DXDs = -muMinusLambda * X / spot;
            D2forwardDs2 = muPlusLambda * forward / (spot * spot) * (1 + muPlusLambda);
            D2XDs2 = muMinusLambda * X / (spot * spot) * (1 + muMinusLambda);
        }

        return K * (D2alphaDs2 * forward + DalphaDs * DforwardDs + DalphaDs * DforwardDs + alpha * D2forwardDs2
                + D2betaDs2 * X + DbetaDs * DXDs + DbetaDs * DXDs + beta * D2XDs2);
    }

    public double rho(final double maturity) {
        QL.require(maturity > 0.0, "negative maturity not allowed");
        final double DalphaDr = -DalphaDd1 / (lambda * stdDev) * (1.0 + mu);
        final double DbetaDr = DbetaDd2 / (lambda * stdDev) * (1.0 + mu);
        final double DforwardDr, DXDr;
        if ( inTheMoney ) {
            DforwardDr = 0.0;
            DXDr = 0.0;
        } else {
            DforwardDr = forward * (1.0 + (1.0 + mu) / lambda) * log_H_S / variance;
            DXDr = X * (1.0 - (1.0 + mu) / lambda) * log_H_S / variance;
        }

        return maturity * K * (DalphaDr * forward + alpha * DforwardDr + DbetaDr * X + beta * DXDr);
    }

}
