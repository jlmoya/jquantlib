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

/*
 Copyright (C) 2002, 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004 StatPro Italia srl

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

package org.jquantlib.pricingengines;

import java.util.Map;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.math.Constants;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

/**
 * Pricing engine for European vanilla options using analytical formulae
 * <p>
 * The correctness of the returned value is tested by reproducing results available in literature.
 * <li>the correctness of the returned <i>greeks</i> is tested by reproducing results available in literature.</li>
 * <li>the correctness of the returned greeks is tested by reproducing numerical derivatives.</li>
 * <li>the correctness of the returned implied volatility is tested by using it for reproducing the target value.</li>
 * <li>the <i>implied volatility</i> calculation is tested by checking that it does not modify the option.</li>
 * <li>the correctness of the returned value in case of <i>cash-or-nothing</i> binary payoff is tested by reproducing
 * results
 * available in literature.</li>
 * <li>the correctness of the returned value in case of <i>asset-or-nothing</i> binary payoff is tested by
 * reproducing results available in literature.</li>
 * <li>the correctness of the returned value in case of <i>gap-or-nothing</i> binary payoff is tested by
 * reproducing results available in literature.</li>
 * <li>the correctness of the returned <i>greeks</i> in case of <i>cash-or-nothing</i> binary payoff
 * is tested by reproducing numerical derivatives.</li>
 *
 * @author <Richard Gomes>
 * @see PricingEngine
 */
public class AnalyticEuropeanEngine extends OneAssetOption.EngineImpl {

    private static final String NOT_AN_EUROPEAN_OPTION = "not an European option";
    private static final String NON_STRIKED_PAYOFF_GIVEN = "non-striked payoff given";
    private static final String BLACK_SCHOLES_PROCESS_REQUIRED = "Black-Scholes process required";

    //
    // private final fields
    //

    private final GeneralizedBlackScholesProcess process;
    private final Handle< YieldTermStructure > discountCurve;
    private final OneAssetOption.ArgumentsImpl a;
    private final OneAssetOption.ResultsImpl r;
    private final Option.GreeksImpl greeks;
    private final Option.MoreGreeksImpl moreGreeks;

    //
    // public constructors
    //

    public AnalyticEuropeanEngine(final GeneralizedBlackScholesProcess process) {
        this(process, new Handle< YieldTermStructure >());
    }

    /**
     * Faithful port of C++ v1.42.1
     * {@code AnalyticEuropeanEngine(ext::shared_ptr<GeneralizedBlackScholesProcess>, Handle<YieldTermStructure>)}
     * (see {@code ql/pricingengines/vanilla/analyticeuropeanengine.cpp:34}).
     *
     * <p>When {@code discountCurve} is non-empty, the engine prices the
     * payoff with the supplied discount curve, while the forward {@code F = S
     * * Q / R} is still estimated from {@code process.riskFreeRate()}. This
     * lets callers split funding/collateral discounting from the spot-forward
     * estimation curve.
     */
    public AnalyticEuropeanEngine(final GeneralizedBlackScholesProcess process,
            final Handle< YieldTermStructure > discountCurve) {
        this.a = (OneAssetOption.ArgumentsImpl) arguments_;
        this.r = (OneAssetOption.ResultsImpl) results_;
        this.greeks = r.greeks();
        this.moreGreeks = r.moreGreeks();
        this.process = process;
        this.discountCurve = (discountCurve == null) ? new Handle< YieldTermStructure >() : discountCurve;
        this.process.addObserver(this);
        if ( !this.discountCurve.empty() ) {
            this.discountCurve.addObserver(this);
        }
    }

    //
    // implements PricingEngine
    //

    @Override
    public void calculate() /* @ReadOnly */ {
        QL.require(a.exercise.type() == Exercise.Type.European, NOT_AN_EUROPEAN_OPTION);
        QL.require(a.payoff instanceof StrikedTypePayoff, NON_STRIKED_PAYOFF_GIVEN);
        final StrikedTypePayoff payoff = (StrikedTypePayoff) a.payoff;

        // Mirror C++ v1.42.1 analyticeuropeanengine.cpp:42 — if no discount
        // curve was supplied, default to the process risk-free curve;
        // otherwise the supplied curve is used for the BlackCalculator df and
        // for the rho/rfdc day-counter. The forward-estimation discount
        // (riskFreeDiscountForFwdEstimation) always comes from the process.
        final YieldTermStructure discountPtr = discountCurve.empty()
                ? process.riskFreeRate().currentLink()
                : discountCurve.currentLink();

        /* @Variance */
        final double variance = process.blackVolatility().currentLink()
                .blackVariance(a.exercise.lastDate(), payoff.strike());
        /* @DiscountFactor */
        final double dividendDiscount = process.dividendYield().currentLink().discount(a.exercise.lastDate());
        /* @DiscountFactor */
        final double df = discountPtr.discount(a.exercise.lastDate());
        /* @DiscountFactor */
        final double riskFreeDiscountForFwdEstimation = process.riskFreeRate().currentLink().discount(
                a.exercise.lastDate());
        /* @Real */
        final double spot = process.stateVariable().currentLink().value();
        QL.require(spot > 0.0, "negative or null underlying given");
        /* @Real */
        final double forwardPrice = spot * dividendDiscount / riskFreeDiscountForFwdEstimation;
        final BlackCalculator black = new BlackCalculator(payoff, forwardPrice, Math.sqrt(variance), df);

        r.value = black.value();
        greeks.delta = black.delta(spot);
        moreGreeks.deltaForward = black.deltaForward();
        moreGreeks.elasticity = black.elasticity(spot);
        greeks.gamma = black.gamma(spot);

        final DayCounter rfdc = discountPtr.dayCounter();
        final DayCounter divdc = process.dividendYield().currentLink().dayCounter();
        final DayCounter voldc = process.blackVolatility().currentLink().dayCounter();
        final Date refDate = process.riskFreeRate().currentLink().referenceDate();
        /* @Time */
        double t = rfdc.yearFraction(refDate, a.exercise.lastDate());
        greeks.rho = black.rho(t);

        t = divdc.yearFraction(process.dividendYield().currentLink().referenceDate(), a.exercise.lastDate());
        greeks.dividendRho = black.dividendRho(t);

        t = voldc.yearFraction(process.blackVolatility().currentLink().referenceDate(), a.exercise.lastDate());
        greeks.vega = black.vega(t);
        try {
            greeks.theta = black.theta(spot, t);
            moreGreeks.thetaPerDay = black.thetaPerDay(spot, t);
        } catch ( final Exception e ) {
            greeks.theta = Constants.NULL_REAL;
            moreGreeks.thetaPerDay = Constants.NULL_REAL;
        }

        moreGreeks.strikeSensitivity = black.strikeSensitivity();
        moreGreeks.itmCashProbability = black.itmCashProbability();

        final double tte = process.blackVolatility().currentLink().timeFromReference(a.exercise.lastDate());
        final Map< String, Object > named = r.additionalResults();
        named.put("spot", spot);
        named.put("dividendDiscount", dividendDiscount);
        named.put("riskFreeDiscount", riskFreeDiscountForFwdEstimation);
        named.put("forward", forwardPrice);
        named.put("strike", payoff.strike());
        named.put("volatility", Math.sqrt(variance / tte));
        named.put("timeToExpiry", tte);
    }

}
