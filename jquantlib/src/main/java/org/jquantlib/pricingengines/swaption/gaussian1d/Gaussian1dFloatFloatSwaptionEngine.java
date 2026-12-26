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
 Copyright (C) 2013, 2015 Peter Caspers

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
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.*;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.pricingengines.GenericModelEngine;
import org.jquantlib.pricingengines.swaption.BasketGeneratingEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

import java.util.*;

/**
 * One-factor Gaussian1d-model pricing engine for {@link FloatFloatSwaption}. Mirrors C++
 * {@code ql/pricingengines/swaption/gaussian1dfloatfloatswaptionengine.{hpp,cpp}}.
 *
 * <p>The values of the option and of the underlying swap are carried back together on a {@link Gaussian1dGrid}, over
 * the exercise dates and the fixing dates of both legs. The C++ engine is also a {@code BasketGeneratingEngine};
 * without multiple inheritance {@code calibrationBasket} asks an inner {@link BasketGeneratingEngine} that calls the
 * four hooks of this class.
 *
 * @see Gaussian1dNonstandardSwaptionEngine
 */
public class Gaussian1dFloatFloatSwaptionEngine
        extends GenericModelEngine< Gaussian1dModel, FloatFloatSwaption.Arguments, FloatFloatSwaption.Results > {

    private final int integrationPoints_;
    private final double stddevs_;
    private final boolean extrapolatePayoff_;
    private final boolean flatPayoffExtrapolation_;
    private final Handle< Quote > oas_;
    private final Handle< YieldTermStructure > discountCurve_;
    private final boolean includeTodaysExercise_;

    // ── constructors ──────────────────────────────────────────────────────────
    private final Probabilities probabilities_;

    /**
     * Defaults: 64 pts, 7.0 stddevs, extrapolate=true, flatExtrapolation=false, empty OAS, empty discountCurve,
     * includeTodaysExercise=false, Probabilities.None.
     */
    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model) {
        this(model, 64, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(), false,
                Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model) {
        this(model, 64, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(), false,
                Probabilities.None);
    }

    /** Common ctor: integration pts + stddevs only. */
    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs) {
        this(model, integrationPoints, stddevs, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs) {
        this(model, integrationPoints, stddevs, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                false, Probabilities.None);
    }

    /** Five-arg form: extrapolation flags, no OAS / discountCurve. */
    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), false, Probabilities.None);
    }

    // ── accessors ─────────────────────────────────────────────────────────────

    /** Full constructor. */
    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve,
            final boolean includeTodaysExercise, final Probabilities probabilities) {
        this(new Handle< Gaussian1dModel >(model), integrationPoints, stddevs, extrapolatePayoff,
                flatPayoffExtrapolation, oas, discountCurve, includeTodaysExercise, probabilities);
    }

    /** With a model that can be exchanged. */
    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve,
            final boolean includeTodaysExercise, final Probabilities probabilities) {
        super(model, new FloatFloatSwaption.ArgumentsImpl(), new FloatFloatSwaption.ResultsImpl());
        this.integrationPoints_ = integrationPoints;
        this.stddevs_ = stddevs;
        this.extrapolatePayoff_ = extrapolatePayoff;
        this.flatPayoffExtrapolation_ = flatPayoffExtrapolation;
        this.oas_ = (oas != null) ? oas : new Handle< Quote >();
        this.discountCurve_ = (discountCurve != null) ? discountCurve : new Handle< YieldTermStructure >();
        this.includeTodaysExercise_ = includeTodaysExercise;
        this.probabilities_ = probabilities;

        if ( !this.oas_.empty() ) {
            this.oas_.addObserver(this);
        }
        if ( !this.discountCurve_.empty() ) {
            this.discountCurve_.addObserver(this);
        }
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints) {
        this(model, integrationPoints, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints) {
        this(model, integrationPoints, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, false, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, false, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas,
                new Handle< YieldTermStructure >(), false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas,
                new Handle< YieldTermStructure >(), false, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve, false,
                Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve, false,
                Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve,
            final boolean includeTodaysExercise) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve,
                includeTodaysExercise, Probabilities.None);
    }

    public Gaussian1dFloatFloatSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve,
            final boolean includeTodaysExercise) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve,
                includeTodaysExercise, Probabilities.None);
    }

    public int integrationPoints() {
        return integrationPoints_;
    }

    public double stddevs() {
        return stddevs_;
    }

    public boolean extrapolatePayoff() {
        return extrapolatePayoff_;
    }

    public boolean flatPayoffExtrapolation() {
        return flatPayoffExtrapolation_;
    }

    // ── calculate() ───────────────────────────────────────────────────────────

    public Handle< Quote > oas() {
        return oas_;
    }

    /** The explicit discounting curve, or the current model's curve when none was supplied. */
    public Handle< YieldTermStructure > discountingCurve() {
        return discountCurve_.empty() ? model().termStructure() : discountCurve_;
    }

    public Handle< YieldTermStructure > discountCurve() {
        return discountingCurve();
    }

    public boolean includeTodaysExercise() {
        return includeTodaysExercise_;
    }

    // ── calibrationBasket() ───────────────────────────────────────────────────

    public Probabilities probabilities() {
        return probabilities_;
    }

    // ── BasketGeneratingEngine hooks ──────────────────────────────────────────
    // Promoted to package-private so the anonymous BGE subclass can access them.

    @Override
    public void calculate() /* @ReadOnly */ {
        final FloatFloatSwaption.ArgumentsImpl args = (FloatFloatSwaption.ArgumentsImpl) arguments_;
        final Instrument.ResultsImpl results = (Instrument.ResultsImpl) results_;

        QL.require(args.settlementMethod != Settlement.Method.ParYieldCurve,
                "cash settled (ParYieldCurve) swaptions not priced with " + "Gaussian1dFloatFloatSwaptionEngine");

        final Date settlement = model().termStructure().currentLink().referenceDate();

        final List< Date > exerciseDates = args.exercise.dates();
        if ( exerciseDates.get(exerciseDates.size() - 1).le(settlement) ) {
            results.value = 0.0;
            return;
        }

        final double[] res = npvs(settlement, 0.0, includeTodaysExercise_, true);

        results.value = res[0];
        results.additionalResults().put("underlyingValue", Double.valueOf(res[1]));
    }

    /**
     * The values of the option and of the underlying swap at {@code expiry} in the state {@code y}. Mirrors C++
     * {@code npvs}.
     */
    private double[] npvs(final Date expiry, final double y, final boolean includeExerciseOnExpiry,
            final boolean considerProbabilities) {
        final FloatFloatSwaption.ArgumentsImpl args = (FloatFloatSwaption.ArgumentsImpl) arguments_;
        final Exercise exercise = args.exercise;

        // ── Build event-date list (union of exercise + leg1 + leg2 fixing) ───
        final List< Date > exDates = exercise.dates();
        final var eventSet = new TreeSet< Date >(new java.util.Comparator< Date >() {
            @Override
            public int compare(final Date a, final Date b) {
                return a.compareTo(b);
            }
        });
        eventSet.addAll(exDates);
        for ( final Date d : args.leg1FixingDates )
            eventSet.add(d);
        for ( final Date d : args.leg2FixingDates )
            eventSet.add(d);

        // Drop events <= (expiry - (includeExerciseOnExpiry ? 1 : 0))
        // i.e., upper_bound(expiry - 1) when including, upper_bound(expiry) when not.
        final Date threshold = expiry.add(includeExerciseOnExpiry ? -1 : 0);
        final List< Date > events = new ArrayList<>();
        for ( final Date d : eventSet ) {
            if ( d.gt(threshold) )
                events.add(d);
        }

        int idx = events.size() - 1;

        final Option.Type type = (args.type == VanillaSwap.Type.Payer) ? Option.Type.Call : Option.Type.Put;

        final Gaussian1dGrid grid = new Gaussian1dGrid(model(), stddevs_, integrationPoints_, extrapolatePayoff_,
                flatPayoffExtrapolation_, type);
        final int gridSize = grid.size();
        final double[] npv0 = new double[gridSize];
        final double[] npv1 = new double[gridSize];
        final double[] npv0a = new double[gridSize];
        final double[] npv1a = new double[gridSize];

        int alive = 0;
        for ( final Date d : exDates ) {
            if ( d.gt(threshold) ) {
                alive++;
            }
        }
        // one grid for each exercise date that is alive, the last one for no exercise at all
        final boolean withProbabilities = considerProbabilities && probabilities_ != Probabilities.None;
        final double[][] npvp0 = new double[withProbabilities ? alive + 1 : 0][gridSize];
        final double[][] npvp1 = new double[npvp0.length][gridSize];
        int exIdx = alive;

        final InterestRateIndex index1 = args.index1;
        final InterestRateIndex index2 = args.index2;
        QL.require(index1 instanceof IborIndex || index1 instanceof SwapIndex || index1 instanceof SwapSpreadIndex,
                "index1 must be ibor or swap or swap spread index");
        QL.require(index2 instanceof IborIndex || index2 instanceof SwapIndex || index2 instanceof SwapSpreadIndex,
                "index2 must be ibor or swap or swap spread index");

        // Pre-build hash sets for membership tests (mirrors std::find usage)
        final Set< Date > exSet = new HashSet<>(exDates);
        final Set< Date > leg1FixSet = new HashSet<>(args.leg1FixingDates);
        final Set< Date > leg2FixSet = new HashSet<>(args.leg2FixingDates);

        Date expiry0;
        double event0Time;
        double event1Time = Constants.NULL_REAL;

        // do { ... } while (--idx >= -1)
        do {
            boolean isEventDate = true;
            if ( idx == -1 ) {
                expiry0 = expiry;
                isEventDate = false;
            } else {
                expiry0 = events.get(idx);
                if ( expiry0.equals(expiry) ) {
                    idx = -1; // avoid double rollback
                }
            }

            final boolean isExercise = exSet.contains(expiry0);
            final boolean isLeg1Fixing = leg1FixSet.contains(expiry0);
            final boolean isLeg2Fixing = leg2FixSet.contains(expiry0);

            event0Time = Math.max(model().termStructure().currentLink().timeFromReference(expiry0), 0.0);

            final boolean afterExpiry = expiry0.gt(expiry);
            final int kMax = afterExpiry ? gridSize : 1;

            final CubicInterpolation later = grid.spline(npv1);
            final CubicInterpolation latera = grid.spline(npv1a);
            final CubicInterpolation[] laterp = new CubicInterpolation[npvp1.length];
            for ( int m = 0; m < laterp.length; m++ ) {
                laterp[m] = grid.spline(npvp1[m]);
            }

            for ( int k = 0; k < kMax; k++ ) {
                double price = 0.0;
                double pricea = 0.0;

                if ( event1Time != Constants.NULL_REAL ) {
                    final double zSpreadDf = oas_.empty()
                            ? 1.0
                            : JQuantMath.exp(-oas_.currentLink().value() * (event1Time - event0Time));
                    final Array states = grid.statesFrom(afterExpiry ? grid.state(k) : y, event0Time, event1Time);
                    price = grid.expectation(later, states, zSpreadDf);
                    pricea = grid.expectation(latera, states, zSpreadDf);
                    if ( withProbabilities ) {
                        // C++ takes the state 0 here at the expiry, not y
                        final Array from = afterExpiry ? states : grid.statesFrom(0.0, event0Time, event1Time);
                        for ( int m = 0; m < npvp0.length; m++ ) {
                            npvp0[m][k] = grid.expectation(laterp[m], from, zSpreadDf);
                        }
                    }
                }

                npv0[k] = price;
                npv0a[k] = pricea;

                // ── Event date processing ──────────────────────────────────
                if ( isEventDate ) {
                    final double zk = afterExpiry ? grid.state(k) : y;

                    if ( isLeg1Fixing ) {
                        applyLegFixing(args, true, expiry0, event0Time, zk, k, npv0a);
                    }

                    if ( isLeg2Fixing ) {
                        applyLegFixing(args, false, expiry0, event0Time, zk, k, npv0a);
                    }

                    if ( isExercise ) {
                        double exerciseValue = (type == Option.Type.Call ? 1.0 : -1.0) * npv0a[k];
                        if ( exercise instanceof RebatedExercise rebated ) {
                            final int j = exDates.indexOf(expiry0);
                            final Date rebateDate = rebated.rebatePaymentDate(j);
                            final double zSpreadDf = oas_.empty() ? 1.0
                                    : JQuantMath.exp(-oas_.currentLink().value() * model().termStructure().currentLink()
                                            .dayCounter().yearFraction(expiry0, rebateDate));
                            // C++ discounts the rebate at the initial state, on the model's own curve
                            exerciseValue += rebated.rebate(j) * model().zerobond(rebateDate, expiry0, 0.0) * zSpreadDf
                                    / model().numeraire(event0Time, zk, discountCurve_);
                        }

                        if ( withProbabilities ) {
                            final double exercised = probabilities_ == Probabilities.Naive ? 1.0
                                    : 1.0 / (model().zerobond(event0Time, 0.0, 0.0, discountCurve_) * model().numeraire(
                                            event0Time, grid.state(k), discountCurve_));
                            if ( exIdx == alive ) {
                                npvp0[alive][k] = exercised;
                            }
                            if ( exerciseValue >= npv0[k] ) {
                                npvp0[exIdx - 1][k] = exercised;
                                for ( int m = exIdx; m < npvp0.length; m++ ) {
                                    npvp0[m][k] = 0.0;
                                }
                            }
                        }

                        npv0[k] = Math.max(npv0[k], exerciseValue);
                    }
                }
            }

            if ( isExercise ) {
                exIdx--;
            }

            System.arraycopy(npv0, 0, npv1, 0, gridSize);
            System.arraycopy(npv0a, 0, npv1a, 0, gridSize);
            for ( int m = 0; m < npvp0.length; m++ ) {
                System.arraycopy(npvp0[m], 0, npvp1[m], 0, gridSize);
            }

            event1Time = event0Time;

        } while ( --idx >= -1 );

        if ( withProbabilities ) {
            final double[] prob = new double[npvp1.length];
            for ( int m = 0; m < prob.length; m++ ) {
                prob[m] = npvp1[m][0] * (probabilities_ == Probabilities.Naive ? 1.0
                        : model().numeraire(0.0, 0.0, discountCurve_));
            }
            ((Instrument.ResultsImpl) results_).additionalResults().put("probabilities", prob);
        }

        // Final scale by initial numeraire
        final double num = model().numeraire(event1Time, y, discountCurve_);
        final double sign = (type == Option.Type.Call ? 1.0 : -1.0);
        return new double[] { npv1[0] * num, npv1a[0] * num * sign };
    }

    /** The rate that {@code index} fixes at {@code fixing}, seen from the state {@code y} at {@code date}. */
    private double fixingFrom(final InterestRateIndex index, final Date fixing, final Date date, final double y) {
        if ( index instanceof SwapIndex cms ) {
            return model().swapRate(fixing, cms.tenor(), date, y, cms);
        }
        if ( index instanceof SwapSpreadIndex spread ) {
            return spread.gearing1() * fixingFrom(spread.swapIndex1(), fixing, date, y)
                    + spread.gearing2() * fixingFrom(spread.swapIndex2(), fixing, date, y);
        }
        return model().forwardRate(fixing, date, y, (IborIndex) index);
    }

    /**
     * Takes the coupons of one leg that fix at {@code expiry0} into the value of the underlying swap: the first leg is
     * paid, the second one received.
     *
     * @param zk the state at {@code expiry0}, and {@code k} its place in {@code npv0a}
     */
    private void applyLegFixing(final FloatFloatSwaption.ArgumentsImpl args, final boolean isLeg1, final Date expiry0,
            final double event0Time, final double zk, final int k, final double[] npv0a) {

        final InterestRateIndex index = isLeg1 ? args.index1 : args.index2;
        final double sign = isLeg1 ? -1.0 : 1.0;
        final List< Date > fixDates = isLeg1 ? args.leg1FixingDates : args.leg2FixingDates;
        final List< Date > payDates = isLeg1 ? args.leg1PayDates : args.leg2PayDates;
        final List< Double > spreads = isLeg1 ? args.leg1Spreads : args.leg2Spreads;
        final List< Double > gearings = isLeg1 ? args.leg1Gearings : args.leg2Gearings;
        final List< Double > coupons = isLeg1 ? args.leg1Coupons : args.leg2Coupons;
        final List< Double > capped = isLeg1 ? args.leg1CappedRates : args.leg2CappedRates;
        final List< Double > floored = isLeg1 ? args.leg1FlooredRates : args.leg2FlooredRates;
        final List< Double > accrTimes = isLeg1 ? args.leg1AccrualTimes : args.leg2AccrualTimes;
        final boolean[] isRedemp = isLeg1 ? args.leg1IsRedemptionFlow : args.leg2IsRedemptionFlow;
        final double[] nominal = isLeg1 ? args.nominal1 : args.nominal2;

        // Find index j such that fixDates[j] == expiry0 (first match)
        int j = 0;
        while ( j < fixDates.size() && !expiry0.equals(fixDates.get(j)) )
            j++;
        if ( j == fixDates.size() )
            return; // shouldn't happen if we got here

        // C++ uses zSpreadDf computed once from event0 → payDates[j] for the
        // first iteration; new pay dates inside the loop reuse it (mirroring
        // C++ which captures it before the inner do/while).
        final double zSpreadDf;
        if ( oas_.empty() ) {
            zSpreadDf = 1.0;
        } else {
            final double yf = model().termStructure().currentLink().dayCounter().yearFraction(expiry0, payDates.get(j));
            zSpreadDf = JQuantMath.exp(-oas_.currentLink().value() * yf);
        }

        boolean done = false;
        do {
            final double amount;
            if ( isRedemp[j] ) {
                amount = coupons.get(j);
            } else {
                final double estFixing = fixingFrom(index, fixDates.get(j), expiry0, zk);
                double rate = spreads.get(j) + gearings.get(j) * estFixing;
                final double cap = capped.get(j);
                final double floor = floored.get(j);
                if ( cap != FloatFloatSwap.NULL_REAL )
                    rate = Math.min(cap, rate);
                if ( floor != FloatFloatSwap.NULL_REAL )
                    rate = Math.max(floor, rate);

                amount = rate * nominal[j] * accrTimes.get(j);
            }

            npv0a[k] += sign * amount * model().zerobond(payDates.get(j), expiry0, zk, discountCurve_)
                    / model().numeraire(event0Time, zk, discountCurve_) * zSpreadDf;

            if ( j < fixDates.size() - 1 ) {
                j++;
                done = !expiry0.equals(fixDates.get(j));
            } else {
                done = true;
            }
        } while ( !done );
    }

    /**
     * Generates a calibration basket for a given exercise schedule.
     *
     * <p>Mirrors C++ {@code FloatFloatSwaption::calibrationBasket()} which
     * delegates to {@code BasketGeneratingEngine::calibrationBasket()}. Phase 2k Track B wiring.
     *
     * @param exercise           exercise schedule
     * @param standardSwapBase   standard swap index for basket construction
     * @param swaptionVolatility vol surface
     * @param basketType         Naive or MaturityStrikeByDeltaGamma
     * @return list of calibration helper instruments
     */
    public java.util.List< org.jquantlib.model.BlackCalibrationHelper > calibrationBasket(
            final org.jquantlib.exercise.Exercise exercise, final org.jquantlib.indexes.SwapIndex standardSwapBase,
            final org.jquantlib.termstructures.SwaptionVolatilityStructure swaptionVolatility,
            final BasketGeneratingEngine.CalibrationBasketType basketType) {

        final Gaussian1dFloatFloatSwaptionEngine self = this;
        // discountCurve() accessor resolves to model ts if empty
        final Handle< YieldTermStructure > discTs = discountCurve_;
        final BasketGeneratingEngine bge = new BasketGeneratingEngine(model_, oas_, discTs) {
            @Override
            protected double underlyingNpv(final Date expiry, final double y) {
                return self.underlyingNpv(expiry, y);
            }

            @Override
            protected VanillaSwap.Type underlyingType() {
                return self.underlyingType();
            }

            @Override
            protected Date underlyingLastDate() {
                return self.underlyingLastDate();
            }

            @Override
            protected double[] initialGuess(final Date expiry) {
                return self.initialGuess(expiry);
            }
        };
        return bge.calibrationBasket(exercise, standardSwapBase, swaptionVolatility, basketType);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Mirrors C++ {@code underlyingNpv(expiry, y)}. */
    double underlyingNpv(final Date expiry, final double y) {
        return npvs(expiry, y, true, false)[1];
    }

    /** Mirrors C++ {@code underlyingType()}. */
    VanillaSwap.Type underlyingType() {
        return ((FloatFloatSwaption.ArgumentsImpl) arguments_).swap.type();
    }

    /** Mirrors C++ {@code underlyingLastDate()} — last leg pay date. */
    Date underlyingLastDate() {
        final FloatFloatSwaption.ArgumentsImpl args = (FloatFloatSwaption.ArgumentsImpl) arguments_;
        final Date l1 = args.leg1PayDates.get(args.leg1PayDates.size() - 1);
        final Date l2 = args.leg2PayDates.get(args.leg2PayDates.size() - 1);
        return (l2.ge(l1) ? l2 : l1).clone();
    }

    /**
     * Mirrors C++ {@code initialGuess(expiry)}: returns (nominalAvg1, weightedMaturity1, 0.03).
     */
    double[] initialGuess(final Date expiry) {
        final FloatFloatSwaption.ArgumentsImpl args = (FloatFloatSwaption.ArgumentsImpl) arguments_;
        final List< Date > resetDates = args.leg1ResetDates;
        final Date justBefore = expiry.add(-1);
        int idx1 = 0;
        while ( idx1 < resetDates.size() && !resetDates.get(idx1).gt(justBefore) )
            idx1++;

        double nominalSum1 = 0.0;
        for ( int i = idx1; i < resetDates.size(); i++ ) {
            nominalSum1 += args.nominal1[i];
        }
        final int countLeft = resetDates.size() - idx1;
        QL.require(countLeft > 0, "no leg1 resets after expiry");
        final double nominalAvg1 = nominalSum1 / countLeft;

        double weightedMaturity1 = 0.0;
        for ( int i = idx1; i < resetDates.size(); i++ ) {
            weightedMaturity1 += args.leg1AccrualTimes.get(i) * args.nominal1[i];
        }
        weightedMaturity1 /= nominalAvg1;

        return new double[] { nominalAvg1, weightedMaturity1, 0.03 };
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
