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
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2011, 2012, 2013, 2023 Andre Miemiec
 Copyright (C) 2012 Samuel Tebege

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.experimental.swaptions;

import org.jquantlib.QL;
import org.jquantlib.cashflow.*;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Ops;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.SVD;
import org.jquantlib.math.solvers1D.Bisection;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swaption.BachelierSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;

/**
 * Pricing engine for irregular swaptions. The irregular swap is replicated by a basket of regular ones, and the price is
 * the sum of the prices of the swaptions on them.
 *
 * <p>References:
 * <ol>
 *   <li>P.S. Hagan: <i>Methodology for Callable Swaps and Bermudan 'Exercise into Swaptions'</i></li>
 *   <li>P.J. Hunt, J.E. Kennedy: <i>Implied interest rate pricing models</i>, Finance Stochast. 2, 275-293 (1998)</li>
 * </ol>
 *
 * @see <a href="https://github.com/lballabio/QuantLib/blob/master/ql/experimental/swaptions/haganirregularswaptionengine.hpp">haganirregularswaptionengine.hpp</a>
 */
public class HaganIrregularSwaptionEngine extends IrregularSwaption.EngineImpl {

    private final Handle< YieldTermStructure > termStructure_;
    private final Handle< SwaptionVolatilityStructure > volatilityStructure_;

    public HaganIrregularSwaptionEngine(final Handle< SwaptionVolatilityStructure > volatilityStructure) {
        this(volatilityStructure, new Handle< YieldTermStructure >());
    }

    public HaganIrregularSwaptionEngine(final Handle< SwaptionVolatilityStructure > volatilityStructure,
            final Handle< YieldTermStructure > termStructure) {
        super();
        this.termStructure_ = termStructure;
        this.volatilityStructure_ = volatilityStructure;
        this.termStructure_.addObserver(this);
        this.volatilityStructure_.addObserver(this);
    }

    //
    // implements PricingEngine
    //

    @Override
    public void calculate() /* @ReadOnly */ {
        final IrregularSwaption.ArgumentsImpl args = (IrregularSwaption.ArgumentsImpl) getArguments();

        final Exercise exercise = args.exercise;
        QL.require(exercise.type() == Exercise.Type.European, "swaption must be european");

        IrregularSwap swap = args.swap;

        // ---- Reshuffle spread from float to fixed ----
        // Find the fixed-coupon adjustment such that the swap NPV stays
        // constant after removing the floating-leg spread.
        final Leg fixedLeg = swap.fixedLeg();
        final double fxdLgBPS = CashFlows.bps(fixedLeg, termStructure_.currentLink(), true, null, null);

        final Leg floatLeg = swap.floatingLeg();
        final double fltLgNPV = CashFlows.npv(floatLeg, termStructure_.currentLink(), true, null, null);
        final double fltLgBPS = CashFlows.bps(floatLeg, termStructure_.currentLink(), true, null, null);

        final Leg floatCFS = new Leg();
        for ( final CashFlow cf : floatLeg ) {
            QL.require(cf instanceof IborCoupon, "dynamic cast of float leg coupon failed.");
            final IborCoupon coupon = (IborCoupon) cf;
            final IborCoupon newCpn = new IborCoupon(coupon.date(), coupon.nominal(), coupon.accrualStartDate(),
                    coupon.accrualEndDate(), coupon.fixingDays(), (IborIndex) coupon.index(), coupon.gearing(), 0.0,
                    coupon.referencePeriodStart(), coupon.referencePeriodEnd(), coupon.dayCounter(),
                    coupon.isInArrears());
            if ( !newCpn.isInArrears() ) {
                newCpn.setPricer(new BlackIborCouponPricer());
            }
            floatCFS.add(newCpn);
        }

        final double sprdLgNPV = fltLgNPV - CashFlows.npv(floatCFS, termStructure_.currentLink(), true, null, null);
        final double avgSpread = sprdLgNPV / fltLgBPS / 10000.0;
        final double cpnAdjustment = avgSpread * fltLgBPS / fxdLgBPS;

        final Leg fixedCFS = new Leg();
        for ( final CashFlow cf : fixedLeg ) {
            QL.require(cf instanceof FixedRateCoupon, "dynamic cast of fixed leg coupon failed.");
            final FixedRateCoupon coupon = (FixedRateCoupon) cf;
            final FixedRateCoupon newCpn = new FixedRateCoupon(coupon.date(), coupon.nominal(),
                    coupon.rate() - cpnAdjustment, coupon.dayCounter(), coupon.accrualStartDate(),
                    coupon.accrualEndDate(), coupon.referencePeriodStart(), coupon.referencePeriodEnd());
            fixedCFS.add(newCpn);
        }

        // Spread-removed irregular swap
        swap = new IrregularSwap(args.swap.type(), fixedCFS, floatCFS);

        // Sets up the basket per Hagan
        final Basket basket = new Basket(swap, termStructure_, volatilityStructure_);

        // ---- Solve for lambda via Bisection ----
        final Bisection s1d = new Bisection();
        final double minLambda = -0.5;
        final double maxLambda = 0.5;
        s1d.setMaxEvaluations(10000);
        s1d.setLowerBound(minLambda);
        s1d.setUpperBound(maxLambda);
        s1d.solve(basket, 1.0e-8, 0.01, minLambda, maxLambda);

        // ---- Sum the prices of the regular swaptions ----
        ((IrregularSwaption.ResultsImpl) getResults()).value = HKPrice(basket, exercise);
    }

    /**
     * Computes irregular swaption price via the Hunt-Kennedy super-replication sum: each basket weight times the
     * corresponding regular swaption NPV.
     */
    public double HKPrice(final Basket basket, final Exercise exercise) {
        QL.require(volatilityStructure_.currentLink().volatilityType() == VolatilityType.Normal,
                "swaptionEngine: only normal volatility implemented.");

        final PricingEngine swaptionEngine = new BachelierSwaptionEngine(termStructure_, volatilityStructure_);

        final Array weights = basket.weights();
        double npv = 0.0;
        for ( int i = 0; i < weights.size(); ++i ) {
            final VanillaSwap pvSwap = basket.component(i);
            final Swaption swaption = new Swaption(pvSwap, exercise);
            swaption.setPricingEngine(swaptionEngine);
            npv += weights.get(i) * swaption.NPV();
        }
        return npv;
    }

    //
    // helper class
    //

    /**
     * Helper holding the basket of vanilla swaps that super-replicates the irregular swap, parameterised by Lagrange
     * multiplier {@code lambda}.
     */
    public static class Basket implements Ops.DoubleOp {

        private final IrregularSwap swap_;
        private final Handle< YieldTermStructure > termStructure_;
        private final Handle< SwaptionVolatilityStructure > volatilityStructure_;
        private final PricingEngine engine_;
        private final java.util.List< Double > fairRates_ = new java.util.ArrayList< Double >();
        private final java.util.List< Double > annuities_ = new java.util.ArrayList< Double >();
        private final java.util.List< Date > expiries_ = new java.util.ArrayList< Date >();
        private double targetNPV_ = 0.0;
        private double lambda_ = 0.0;

        public Basket(final IrregularSwap swap, final Handle< YieldTermStructure > termStructure,
                final Handle< SwaptionVolatilityStructure > volatilityStructure) {
            this.swap_ = swap;
            this.termStructure_ = termStructure;
            this.volatilityStructure_ = volatilityStructure;

            this.engine_ = new DiscountingSwapEngine(termStructure_);
            swap_.setPricingEngine(engine_);
            this.targetNPV_ = swap_.NPV();

            // Build standard swaps
            final Leg fixedLeg = swap_.fixedLeg();
            final Leg floatLeg = swap_.floatingLeg();

            final Leg fixedCFS = new Leg();

            for ( int i = 0; i < fixedLeg.size(); ++i ) {
                QL.require(fixedLeg.get(i) instanceof FixedRateCoupon, "dynamic cast of fixed leg coupon failed.");
                final FixedRateCoupon coupon = (FixedRateCoupon) fixedLeg.get(i);
                expiries_.add(coupon.date());

                final FixedRateCoupon newCpn = new FixedRateCoupon(coupon.date(), 1.0, coupon.rate(),
                        coupon.dayCounter(), coupon.accrualStartDate(), coupon.accrualEndDate(),
                        coupon.referencePeriodStart(), coupon.referencePeriodEnd());

                fixedCFS.add(newCpn);

                annuities_.add(10000.0 * CashFlows.bps(fixedCFS, termStructure_.currentLink(), true, null, null));

                final Leg floatCFS = new Leg();
                for ( final CashFlow cf : floatLeg ) {
                    QL.require(cf instanceof IborCoupon, "dynamic cast of float leg coupon failed.");
                    final IborCoupon fcpn = (IborCoupon) cf;
                    if ( fcpn.date().le(expiries_.get(i)) ) {
                        final IborCoupon newFloat = new IborCoupon(fcpn.date(), 1.0, fcpn.accrualStartDate(),
                                fcpn.accrualEndDate(), fcpn.fixingDays(), (IborIndex) fcpn.index(), 1.0, fcpn.spread(),
                                fcpn.referencePeriodStart(), fcpn.referencePeriodEnd(), fcpn.dayCounter(),
                                fcpn.isInArrears());
                        if ( !newFloat.isInArrears() ) {
                            newFloat.setPricer(new BlackIborCouponPricer());
                        }
                        floatCFS.add(newFloat);
                    }
                }

                final double floatLegNPV = CashFlows.npv(floatCFS, termStructure_.currentLink(), true, null, null);
                fairRates_.add(floatLegNPV / annuities_.get(i));
            }
        }

        /**
         * Computes a replication of the swap as a basket of vanilla swaps by solving a linear system of equations.
         * Returns the basket weights.
         */
        public Array compute(final double lambda) {
            this.lambda_ = lambda;

            final int n = swap_.fixedLeg().size();
            final Matrix arr = new Matrix(n, n);
            final Array rhs = new Array(n);

            // Fill matrix (upper-triangular block plus identity on the diagonal)
            for ( int r = 0; r < n; ++r ) {
                final FixedRateCoupon cpnR = (FixedRateCoupon) swap_.fixedLeg().get(r);
                for ( int c = r; c < n; ++c ) {
                    arr.set(r, c, (fairRates_.get(c) + lambda_) * cpnR.accrualPeriod());
                }
                arr.set(r, r, arr.get(r, r) + 1.0);
            }

            // RHS: nominal repayment + coupon accrual
            for ( int r = 0; r < n; ++r ) {
                final FixedRateCoupon cpnR = (FixedRateCoupon) swap_.fixedLeg().get(r);
                final double Nr = cpnR.nominal();
                if ( r < n - 1 ) {
                    final FixedRateCoupon cpnR1 = (FixedRateCoupon) swap_.fixedLeg().get(r + 1);
                    final double Nr1 = cpnR1.nominal();
                    rhs.set(r, Nr * cpnR.rate() * cpnR.accrualPeriod() + (Nr - Nr1));
                } else {
                    rhs.set(r, Nr * cpnR.rate() * cpnR.accrualPeriod() + Nr);
                }
            }

            return new SVD(arr).solveFor(rhs);
        }

        /** Defect function used by the bisection root-finder. */
        @Override
        public double op(final double lambda) {
            final Array weights = compute(lambda);
            double defect = -targetNPV_;
            for ( int i = 0; i < weights.size(); ++i ) {
                defect -= swap_.type().toInteger() * lambda * weights.get(i) * annuities_.get(i);
            }
            return defect;
        }

        /**
         * Constructs a vanilla swap component matching the i-th basket element by deriving conventions from the
         * underlying floating index.
         */
        public VanillaSwap component(final int i) {
            final IborCoupon iborCpn = (IborCoupon) swap_.floatingLeg().get(0);
            final IborIndex iborIndex = (IborIndex) iborCpn.index();

            final Period dummySwapLength = new Period(1, TimeUnit.Years);

            VanillaSwap memberSwap = new MakeVanillaSwap(dummySwapLength, iborIndex).withType(swap_.type())
                    .withEffectiveDate(swap_.startDate()).withTerminationDate(expiries_.get(i))
                    .withRule(DateGeneration.Rule.Backward).withDiscountingTermStructure(termStructure_).value();

            final double stdAnnuity = 10000.0
                    * CashFlows.bps(memberSwap.fixedLeg(), termStructure_.currentLink(), true, null, null);

            final double transformedRate = (fairRates_.get(i) + lambda_) * annuities_.get(i) / stdAnnuity;

            memberSwap = new MakeVanillaSwap(dummySwapLength, iborIndex, transformedRate).withType(swap_.type())
                    .withEffectiveDate(swap_.startDate()).withTerminationDate(expiries_.get(i))
                    .withRule(DateGeneration.Rule.Backward).withDiscountingTermStructure(termStructure_).value();

            return memberSwap;
        }

        public Array weights() {
            return compute(lambda_);
        }

        public double lambda() {
            return lambda_;
        }

        public IrregularSwap swap() {
            return swap_;
        }
    }
}
