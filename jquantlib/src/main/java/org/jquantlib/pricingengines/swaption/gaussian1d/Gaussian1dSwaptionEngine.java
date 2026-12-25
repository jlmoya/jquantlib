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
 Copyright (C) 2013 Peter Caspers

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
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

import java.util.List;

/**
 * One-factor Gaussian1d-model swaption engine (standard).
 * <p>
 * Java port of C++ QuantLib v1.42.1 {@code ql/pricingengines/swaption/gaussian1dswaptionengine.{hpp,cpp}} (commit
 * {@code 099987f0ca2c11c505dc4348cdb9ce01a598e1e5}). Phase 2j WI-2.1.
 *
 * <p>Backward-induction integration on a Gaussian1d state grid: at each
 * exercise date the conditional continuation value is interpolated with a natural cubic spline (Lagrange end
 * conditions) and then convolved with the conditional Gaussian transition density via
 * {@link Gaussian1dModel#gaussianShiftedPolynomialIntegral}. The exercise value at each grid point is the
 * (sign-adjusted) net swap NPV divided by the model numeraire, evaluated at that state.
 *
 * <h3>Java port deviations from C++ v1.42.1</h3>
 * <ul>
 * <li>The C++ engine extends
 *     {@code GenericModelEngine<Gaussian1dModel, Swaption::arguments,
 *     Swaption::results>} which carries the model handle, observer wiring and
 *     refresh contract. The Java {@link Gaussian1dModel} hierarchy does not
 *     yet expose a {@code GenericModelEngine} mirror, so this class extends
 *     {@link Swaption.EngineImpl} (the existing Java base for swaption
 *     engines) and stores the model + discount-curve handles directly,
 *     mirroring {@link
 *     org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine}.
 * <li>The C++ engine accepts both {@code shared_ptr<Gaussian1dModel>} and
 *     {@code Handle<Gaussian1dModel>} via overloaded ctors. Java collapses to
 *     the single direct-reference form (Java has no "handle of model"
 *     pattern in current use).
 * <li>OpenMP parallelism around the inner state-grid loop is omitted (no
 *     analogue exists in the JQuantLib engine layer). The serial loop matches
 *     the C++ semantics exactly.
 * <li>Java {@link Swaption.ArgumentsImpl} stores the underlying
 *     {@link VanillaSwap} reference directly (see Swaption.java and the
 *     analogous note on {@link
 *     org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine}) — so
 *     fixed/floating coupon data are read from
 *     {@code args.swap.fixedLeg()} / {@code args.swap.floatingLeg()} (or the
 *     legs of {@code args.ois}) rather
 *     than from the C++ {@code arguments_.fixedCoupons / fixedPayDates /
 *     floatingFixingDates / floatingPayDates / floatingAccrualTimes /
 *     floatingSpreads / nominal} projections that {@code FixedVsFloatingSwap}
 *     would otherwise populate.
 * </ul>
 *
 * <p><strong>Settlement contract.</strong> Mirrors C++:
 * {@link Settlement.Method#ParYieldCurve} (cash settled) is rejected.
 * Physical and {@link Settlement.Method#CollateralizedCashPrice} are accepted.
 *
 * @see Gaussian1dModel
 * @see Swaption
 */
public class Gaussian1dSwaptionEngine extends Swaption.EngineImpl {

    private final Gaussian1dModel model_;
    private final int integrationPoints_;
    private final double stddevs_;
    private final boolean extrapolatePayoff_;
    private final boolean flatPayoffExtrapolation_;
    private final Handle< YieldTermStructure > discountCurve_;
    private final Probabilities probabilities_;
    /**
     * Defaults: 64 integration points, 7.0 stddevs, extrapolate=true, flatExtrapolation=false, empty discountCurve,
     * Probabilities.None.
     */
    public Gaussian1dSwaptionEngine(final Gaussian1dModel model) {
        this(model, 64, 7.0, true, false, new Handle< YieldTermStructure >(), Probabilities.None);
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Constructors (mirror gaussian1dswaptionengine.hpp 1:1, defaults
    //   collapsed via overloads)
    // ──────────────────────────────────────────────────────────────────────
    //

    /**
     * Override integration density / std-dev cap; extrapolate=true, flatExtrapolation=false, empty discountCurve,
     * Probabilities.None.
     */
    public Gaussian1dSwaptionEngine(final Gaussian1dModel model, final int integrationPoints, final double stddevs) {
        this(model, integrationPoints, stddevs, true, false, new Handle< YieldTermStructure >(), Probabilities.None);
    }

    /** Common five-arg form (defaults discountCurve and probabilities). */
    public Gaussian1dSwaptionEngine(final Gaussian1dModel model, final int integrationPoints, final double stddevs,
            final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation,
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    /** Six-arg form: explicit discount curve, probabilities default to None. */
    public Gaussian1dSwaptionEngine(final Gaussian1dModel model, final int integrationPoints, final double stddevs,
            final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< YieldTermStructure > discountCurve) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, discountCurve,
                Probabilities.None);
    }

    /** Full ctor — mirrors C++ shared_ptr constructor. */
    public Gaussian1dSwaptionEngine(final Gaussian1dModel model, final int integrationPoints, final double stddevs,
            final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< YieldTermStructure > discountCurve, final Probabilities probabilities) {
        super();
        QL.require(model != null, "no model specified");
        this.model_ = model;
        this.integrationPoints_ = integrationPoints;
        this.stddevs_ = stddevs;
        this.extrapolatePayoff_ = extrapolatePayoff;
        this.flatPayoffExtrapolation_ = flatPayoffExtrapolation;
        this.discountCurve_ = (discountCurve != null) ? discountCurve : new Handle< YieldTermStructure >();
        this.probabilities_ = probabilities;

        this.model_.addObserver(this);
        if ( !this.discountCurve_.empty() ) {
            this.discountCurve_.addObserver(this);
        }
    }

    public Gaussian1dSwaptionEngine(final Gaussian1dModel model, final int integrationPoints) {
        this(model, integrationPoints, 7.0, true, false, new Handle< YieldTermStructure >(), Probabilities.None);
    }

    public Gaussian1dSwaptionEngine(final Gaussian1dModel model, final int integrationPoints, final double stddevs,
            final boolean extrapolatePayoff) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, false, new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    /**
     * Mirrors {@code std::upper_bound(begin, end, value) - begin}: returns the lowest index {@code i} such that
     * {@code dates[i] > value}. When the value is &gt;= all elements, returns {@code dates.size()}.
     */
    private static int upperBoundIndex(final List< Date > dates, final Date value) {
        // Linear scan — date lists are short (≤ ~50 elements typical).
        // Mirrors C++ semantics exactly: strict greater-than.
        int n = dates.size();
        for ( int i = 0; i < n; i++ ) {
            if ( dates.get(i).gt(value) ) {
                return i;
            }
        }
        return n;
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Accessors
    // ──────────────────────────────────────────────────────────────────────
    //

    public Gaussian1dModel model() {
        return model_;
    }

    public int integrationPoints() {
        return integrationPoints_;
    }

    public double stddevs() {
        return stddevs_;
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Engine: calculate()
    // ──────────────────────────────────────────────────────────────────────
    //

    public boolean extrapolatePayoff() {
        return extrapolatePayoff_;
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Helpers
    // ──────────────────────────────────────────────────────────────────────
    //

    public boolean flatPayoffExtrapolation() {
        return flatPayoffExtrapolation_;
    }

    public Handle< YieldTermStructure > discountCurve() {
        return discountCurve_;
    }

    public Probabilities probabilities() {
        return probabilities_;
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        final Swaption.ArgumentsImpl args = (Swaption.ArgumentsImpl) arguments_;
        final Swaption.ResultsImpl results = (Swaption.ResultsImpl) results_;

        // C++ QL_REQUIREs (gaussian1dswaptionengine.cpp lines 28-33).
        QL.require(args.settlementMethod != Settlement.Method.ParYieldCurve,
                "cash settled (ParYieldCurve) swaptions not priced with " + "Gaussian1dSwaptionEngine");

        final VanillaSwap swap = args.swap;
        final OvernightIndexedSwap ois = args.ois;
        final double nominal = swap != null ? swap.nominal() : ois.nominal();
        QL.require(!Double.isNaN(nominal) && nominal != Constants.NULL_REAL,
                "non-constant nominals are not supported yet");

        final Date settlement = model_.termStructure().currentLink().referenceDate();

        // ── Expired? ──
        final Exercise exercise = args.exercise;
        final List< Date > exerciseDates = exercise.dates();
        if ( exerciseDates.get(exerciseDates.size() - 1).le(settlement) ) {
            results.value = 0.0;
            return;
        }

        // ── Index bookkeeping ──
        // C++: idx = exerciseDates.size() - 1, walked downward.
        int idx = exerciseDates.size() - 1;
        // C++: minIdxAlive = upper_bound(exerciseDates, settlement) - begin().
        // I.e. the lowest index whose exercise date is strictly after settlement.
        int minIdxAlive = upperBoundIndex(exerciseDates, settlement);

        final VanillaSwap.Type swapType = swap != null ? swap.type() : ois.type();
        final Option.Type type = (swapType == VanillaSwap.Type.Payer) ? Option.Type.Call : Option.Type.Put;

        final Schedule fixedSchedule = swap != null ? swap.fixedSchedule() : ois.fixedSchedule();
        final Schedule floatSchedule = swap != null ? swap.floatingSchedule() : ois.overnightSchedule();
        final List< Date > fixedDates = fixedSchedule.dates();
        final List< Date > floatDates = floatSchedule.dates();

        // Pre-extract leg cashflows once so we don't pay per-iteration cast
        // costs. Sized once: same as fixed/float cashflow counts (C++ uses
        // arguments_.fixedCoupons / floatingCoupons / floatingAccrualTimes /
        // floatingSpreads — Java pulls equivalents from the legs).
        final Leg fixedLeg = swap != null ? swap.fixedLeg() : ois.fixedLeg();
        final Leg floatLeg = swap != null ? swap.floatingLeg() : ois.overnightLeg();
        final int nFixed = fixedLeg.size();
        final int nFloat = floatLeg.size();
        final double[] fixedAmounts = new double[nFixed];
        final Date[] fixedPayDates = new Date[nFixed];
        for ( int i = 0; i < nFixed; i++ ) {
            final FixedRateCoupon c = (FixedRateCoupon) fixedLeg.get(i);
            fixedAmounts[i] = c.amount();
            fixedPayDates[i] = c.date();
        }
        final double[] floatAccrual = new double[nFloat];
        final double[] floatSpreads = new double[nFloat];
        final Date[] floatFixingDates = new Date[nFloat];
        final Date[] floatPayDates = new Date[nFloat];
        final IborIndex iborIdx = swap != null ? swap.iborIndex() : ois.overnightIndex();
        for ( int i = 0; i < nFloat; i++ ) {
            final FloatingRateCoupon c = (FloatingRateCoupon) floatLeg.get(i);
            floatAccrual[i] = c.accrualPeriod();
            floatSpreads[i] = c.spread();
            floatFixingDates[i] = c.fixingDate();
            floatPayDates[i] = c.date();
        }

        // ── State-grid arrays ──
        final Gaussian1dGrid grid = new Gaussian1dGrid(model_, stddevs_, integrationPoints_, extrapolatePayoff_,
                flatPayoffExtrapolation_, type);
        final int gridSize = grid.size();
        final double[] npv0 = new double[gridSize];
        final double[] npv1 = new double[gridSize];
        // one grid for each exercise date that is alive, the last one for no exercise at all
        final boolean withProbabilities = probabilities_ != Probabilities.None;
        final double[][] npvp0 = new double[withProbabilities ? idx - minIdxAlive + 2 : 0][gridSize];
        final double[][] npvp1 = new double[npvp0.length][gridSize];

        // C++ uses Null<Real>() as a sentinel for "no expiry1Time set yet".
        // We use NaN — equivalently checked via Double.isNaN — because
        // Constants.NULL_REAL == Double.MAX_VALUE which is a valid time.
        final double SENTINEL = Double.NaN;
        double expiry1Time = SENTINEL;
        Date expiry0;
        double expiry0Time;

        do {
            if ( idx == minIdxAlive - 1 ) {
                expiry0 = settlement;
            } else {
                expiry0 = exerciseDates.get(idx);
            }
            expiry0Time = Math.max(model_.termStructure().currentLink().timeFromReference(expiry0), 0.0);

            // upper_bound(fixedDates / floatDates, expiry0 - 1)
            final Date justBefore = expiry0.add(-1);
            final int j1 = upperBoundIndex(fixedDates, justBefore);
            final int k1 = upperBoundIndex(floatDates, justBefore);

            final boolean afterSettlement = expiry0.gt(settlement);
            final int kMax = afterSettlement ? gridSize : 1;
            final CubicInterpolation later = grid.spline(npv1);
            final CubicInterpolation[] laterp = new CubicInterpolation[npvp1.length];
            for ( int m = 0; m < laterp.length; m++ ) {
                laterp[m] = grid.spline(npvp1[m]);
            }

            for ( int k = 0; k < kMax; k++ ) {
                final double zk = grid.state(k);
                double price = 0.0;

                // Continuation-value convolution from the previously-computed
                // npv1 grid (only valid once we have an expiry1Time).
                if ( !Double.isNaN(expiry1Time) ) {
                    final Array states = grid.statesFrom(afterSettlement ? zk : 0.0, expiry0Time, expiry1Time);
                    price = grid.expectation(later, states, 1.0);
                    for ( int m = 0; m < npvp0.length; m++ ) {
                        npvp0[m][k] = grid.expectation(laterp[m], states, 1.0);
                    }
                }

                npv0[k] = price;

                if ( afterSettlement ) {
                    // Floating-leg NPV at state z[k].
                    double floatingLegNpv = 0.0;
                    for ( int l = k1; l < nFloat; l++ ) {
                        final double fwd = model_.forwardRate(floatFixingDates[l], expiry0, zk, iborIdx);
                        floatingLegNpv +=
                                nominal * floatAccrual[l] * (floatSpreads[l] + fwd) * model_.zerobond(floatPayDates[l],
                                        expiry0, zk, discountCurve_);
                    }
                    // Fixed-leg NPV at state z[k].
                    double fixedLegNpv = 0.0;
                    for ( int l = j1; l < nFixed; l++ ) {
                        fixedLegNpv +=
                                fixedAmounts[l] * model_.zerobond(fixedPayDates[l], expiry0, zk, discountCurve_);
                    }
                    final double exerciseValue =
                            (type == Option.Type.Call ? 1.0 : -1.0) * (floatingLegNpv - fixedLegNpv) / model_.numeraire(
                                    expiry0Time, zk, discountCurve_);

                    if ( withProbabilities ) {
                        final double exercised = probabilities_ == Probabilities.Naive ? 1.0
                                : 1.0 / (model_.zerobond(expiry0Time, 0.0, 0.0, discountCurve_) * model_.numeraire(
                                        expiry0Time, zk, discountCurve_));
                        if ( idx == exerciseDates.size() - 1 ) {
                            npvp0[npvp0.length - 1][k] = exercised;
                        }
                        if ( exerciseValue >= npv0[k] ) {
                            npvp0[idx - minIdxAlive][k] = exercised;
                            for ( int m = idx - minIdxAlive + 1; m < npvp0.length; m++ ) {
                                npvp0[m][k] = 0.0;
                            }
                        }
                    }

                    npv0[k] = Math.max(npv0[k], exerciseValue);
                }
            }

            // Swap roles: npv1 becomes "yesterday's" continuation grid for the
            // next iteration. C++ uses npv1.swap(npv0); — we copy npv0 into
            // npv1 and zero npv0 for the next pass.
            System.arraycopy(npv0, 0, npv1, 0, gridSize);
            for ( int m = 0; m < npvp0.length; m++ ) {
                System.arraycopy(npvp0[m], 0, npvp1[m], 0, gridSize);
            }
            // npv0 will be overwritten next iteration — no zero needed for
            // semantics, but reset to keep state predictable for k=0 branch.

            expiry1Time = expiry0Time;

        } while ( --idx >= minIdxAlive - 1 );

        results.value = npv1[0] * model_.numeraire(0.0, 0.0, discountCurve_);

        if ( withProbabilities ) {
            final double[] prob = new double[npvp1.length];
            for ( int m = 0; m < prob.length; m++ ) {
                prob[m] = npvp1[m][0] * (probabilities_ == Probabilities.Naive ? 1.0
                        : model_.numeraire(0.0, 0.0, discountCurve_));
            }
            results.additionalResults().put("probabilities", prob);
        }
    }

    /**
     * Whether the engine also gives, as the additional result "probabilities", the probability of an exercise at each
     * date that is alive and, last, of no exercise at all. Mirrors C++ {@code enum Probabilities}.
     */
    public enum Probabilities {
        None,
        /** in the measure of the model */
        Naive,
        /** in the forward measure of the exercise date, so as the undiscounted price of a digital */
        Digital
    }
}
