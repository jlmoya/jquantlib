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

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2013 Peter Caspers
 Copyright (C) 2026 Kyrylo Protsenko

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/

package org.jquantlib.pricingengines.swaption.gaussian1d;

import org.jquantlib.QL;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.Ops;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

import java.util.ArrayList;
import java.util.List;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Swaption engine using Jamshidian's decomposition under a one-factor Gaussian short-rate model
 * ({@link Gaussian1dModel}).
 *
 * <p>C++ parity: {@code ql/pricingengines/swaption/gaussian1djamshidianswaptionengine.{hpp,cpp}} (v1.44.1).
 *
 * <h3>Algorithm</h3>
 * <p>For European payer (receiver) swaptions on coupon bonds, Jamshidian's
 * decomposition rewrites the swaption payoff as a portfolio of bond options on zero-coupon bonds. The engine:
 * <ol>
 *   <li>Locates the critical short-rate {@code y*} at which the coupon bond
 *       equals the nominal at the exercise date by solving an equation via
 *       Brent's method. The bond pays the fixed coupons, and the nominal at the
 *       end of the last floating period.</li>
 *   <li>Converts each coupon to a bond-option strike
 *       {@code K_i = P(exercise, T_i; y*) / P(exercise, T_start; y*)}.</li>
 *   <li>Prices each bond option using
 *       {@link Gaussian1dModel#zerobondOption(Option.Type, Date, Date, Date, double)},
 *       which performs a cubic-spline Gaussian quadrature over the model's
 *       state-variable grid.</li>
 *   <li>Sums the weighted bond-option prices.</li>
 * </ol>
 * Floating coupons that are paid after the end of their period are worth less. The difference is taken from the curve of
 * today, without a convexity adjustment.
 *
 * <h3>Java port deviations from C++</h3>
 * <ul>
 *   <li>C++ {@code rStarFinder::operator()(Rate)} is the cost function for the
 *       Brent solver; Java exposes it as the {@link Ops.DoubleOp#op(double)}
 *       contract on the {@link RStarFinder} inner class.</li>
 * </ul>
 *
 * @see Gaussian1dModel#zerobondOption(Option.Type, Date, Date, Date, double)
 * @see JamshidianSwaptionEngine (Phase 1 / Hull-White specialisation)
 */
public class Gaussian1dJamshidianSwaptionEngine extends Swaption.EngineImpl {

    private final Gaussian1dModel model_;

    /**
     * Construct with a Gaussian1d model. The model supplies its own term structure, so no separate
     * {@code Handle<YieldTermStructure>} is needed.
     *
     * @param model non-null Gaussian1dModel (typically a
     *              {@link org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr} instance)
     */
    public Gaussian1dJamshidianSwaptionEngine(final Gaussian1dModel model) {
        super();
        QL.require(model != null, "no model specified");
        this.model_ = model;
        this.model_.addObserver(this);
    }

    /** @return the underlying Gaussian1d model. */
    public Gaussian1dModel model() {
        return model_;
    }

    // ──────────────────────────────────────────────────────────────────────
    // PricingEngine implementation
    // ──────────────────────────────────────────────────────────────────────

    @Override
    public void calculate() {
        final Swaption.ArgumentsImpl args = (Swaption.ArgumentsImpl) arguments_;
        final Swaption.ResultsImpl results = (Swaption.ResultsImpl) results_;

        QL.require(args.settlementMethod != Settlement.Method.ParYieldCurve,
                "cash settled (ParYieldCurve) swaptions not priced with " + "Gaussian1dJamshidianSwaptionEngine");

        final Exercise exercise = args.exercise;
        QL.require(exercise.type() == Exercise.Type.European,
                "cannot use the Jamshidian decomposition on exotic swaptions");

        if ( !(args.swap.spread() == 0.0) ) {
            throw new LibraryException("non zero spread (" + number(args.swap.spread()) + ") not allowed");
        }

        final double nominal = args.nominal;
        QL.require(nominal != Constants.NULL_REAL, "non-constant nominals are not supported yet");

        final Date[] fixedResetDates = args.fixedResetDates.toArray(new Date[0]);
        final int n = fixedResetDates.length;

        // only the coupons that start on or after the exercise date
        final Date exerciseDate = exercise.date(0);
        final Date searchKey = exerciseDate.sub(1);  // exerciseDate - 1 day
        int startIndex = n;  // default: all coupons before exercise
        for ( int i = 0; i < n; i++ ) {
            if ( fixedResetDates[i].gt(searchKey) ) {
                startIndex = i;
                break;
            }
        }

        final Date valueDate = fixedResetDates[startIndex];

        final List< Double > flows = new ArrayList<>(args.fixedCoupons);
        flows.add(nominal);
        final double[] amounts = flows.stream().mapToDouble(Double::doubleValue).toArray();
        final List< Date > payDates = new ArrayList<>(args.fixedPayDates);
        payDates.add(args.swap.floatingSchedule().dates().getLast());
        final Date[] times = payDates.toArray(new Date[0]);

        final RStarFinder finder = new RStarFinder(model(), parNominal(args, valueDate), exerciseDate, valueDate,
                times, amounts, startIndex);
        final Brent solver = new Brent();
        final double minStrike = -8.0;
        final double maxStrike = 8.0;
        solver.setMaxEvaluations(10000);
        solver.setLowerBound(minStrike);
        solver.setUpperBound(maxStrike);
        final double rStar = solver.solve(finder, 1.0e-8, 0.0, minStrike, maxStrike);

        // Payer swaption → option on put on each bond (lower bond price = exercise)
        final Option.Type w = (args.type == VanillaSwap.Type.Payer) ? Option.Type.Put : Option.Type.Call;

        double value = 0.0;
        for ( int i = startIndex; i < amounts.length; i++ ) {
            // the strike of each option is the price of its bond in the critical state
            final double strike = model().zerobond(times[i], exerciseDate, rStar)
                    / model().zerobond(valueDate, exerciseDate, rStar);
            value += amounts[i] * model().zerobondOption(w, exerciseDate, valueDate, times[i], strike);
        }
        results.value = value;
    }

    /**
     * What the remaining floating coupons, with the nominal at the end of the last period, are worth on the value date.
     * <p>
     * A coupon that is paid at the end of its period is worth {@code N (dfStart/dfEnd - 1) dfEnd}, so all of them with
     * the nominal are worth the nominal. A later one is worth {@code N (dfStart/dfEnd - 1) dfPay}. The options on the
     * bonds cannot have a payment date for each coupon, so the difference {@code N (dfStart - dfEnd) (1 - dfPay/dfEnd)}
     * is taken as it is today.
     * <p>
     * C++ parity: gaussian1djamshidianswaptionengine.cpp:98-135.
     */
    private double parNominal(final Swaption.ArgumentsImpl args, final Date valueDate) {
        final YieldTermStructure curve = model().termStructure().currentLink();
        final List< Date > floatDates = args.swap.floatingSchedule().dates();
        final double dfValue = curve.discount(valueDate);
        double result = args.nominal;
        for ( int j = 0; j + 1 < floatDates.size() && j < args.floatingPayDates.size(); j++ ) {
            final Date accrualStart = floatDates.get(j);
            final Date accrualEnd = floatDates.get(j + 1);
            final Date payDate = args.floatingPayDates.get(j);
            if ( accrualStart.ge(valueDate) && payDate.gt(accrualEnd) ) {
                final double dfStart = curve.discount(accrualStart);
                final double dfEnd = curve.discount(accrualEnd);
                final double dfPay = curve.discount(payDate);
                result -= args.nominal * (dfStart - dfEnd) * (1.0 - dfPay / dfEnd) / dfValue;
            }
        }
        return result;
    }

    // ──────────────────────────────────────────────────────────────────────
    // Inner classes
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Brent cost function: f(y) = strike - sum_{i=startIndex}^{n-1} amounts[i] * zerobond(T_i, exerciseDate, y) /
     * zerobond(valueDate, exerciseDate, y).
     *
     * <p>Root y* is the standardized short rate at which the coupon bond
     * present-valued at the exercise date equals the floating leg (strike). Mirrors C++
     * {@code Gaussian1dJamshidianSwaptionEngine::rStarFinder}.
     */
    static final class RStarFinder implements Ops.DoubleOp {

        private final Gaussian1dModel model_;
        private final double strike_;       // what the floating leg is worth
        private final Date maturityDate_;   // = exercise date
        private final Date valueDate_;      // = fixedResetDates[startIndex]
        private final int startIndex_;
        private final Date[] times_;        // those of the bonds
        private final double[] amounts_;

        RStarFinder(final Gaussian1dModel model, final double nominal, final Date maturityDate, final Date valueDate,
                final Date[] payDates, final double[] amounts, final int startIndex) {
            this.model_ = model;
            this.strike_ = nominal;
            this.maturityDate_ = maturityDate;
            this.valueDate_ = valueDate;
            this.startIndex_ = startIndex;
            this.times_ = payDates;
            this.amounts_ = amounts;
        }

        /**
         * C++ operator()(Rate y):
         * <pre>
         *   value = strike
         *   for i in [startIndex, size):
         *       dbValue = zerobond(T_i, maturity, y) / zerobond(valueDate, maturity, y)
         *       value -= amounts[i] * dbValue
         *   return value
         * </pre>
         */
        @Override
        public double op(final double y) {
            double value = strike_;
            final double B = model_.zerobond(valueDate_, maturityDate_, y);
            final int size = times_.length;
            for ( int i = startIndex_; i < size; i++ ) {
                final double dbValue = model_.zerobond(times_[i], maturityDate_, y) / B;
                value -= amounts_[i] * dbValue;
            }
            return value;
        }
    }
}
