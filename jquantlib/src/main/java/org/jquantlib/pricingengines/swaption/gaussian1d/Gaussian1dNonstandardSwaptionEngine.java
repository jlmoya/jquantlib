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
import org.jquantlib.exercise.Exercise;
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.instruments.*;
import org.jquantlib.lang.exceptions.LibraryException;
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

import java.util.List;

import static org.jquantlib.util.DataFormatters.number;

/**
 * One-factor Gaussian1d-model pricing engine for {@link NonstandardSwaption}. Mirrors C++
 * {@code ql/pricingengines/swaption/gaussian1dnonstandardswaptionengine.{hpp,cpp}} (v1.44.1). Overnight coupons are
 * compounded as in {@link Gaussian1dSwaptionEngine}.
 *
 * <p>The value is carried back over the exercise dates on a {@link Gaussian1dGrid}. The C++ engine is also a
 * {@code BasketGeneratingEngine}; without multiple inheritance {@code calibrationBasket} asks an inner
 * {@link BasketGeneratingEngine} that calls the four hooks of this class.
 *
 * @see Gaussian1dSwaptionEngine
 */
public class Gaussian1dNonstandardSwaptionEngine
        extends GenericModelEngine< Gaussian1dModel, NonstandardSwaption.Arguments, NonstandardSwaption.Results > {

    // ── fields ────────────────────────────────────────────────────────────────
    private final int integrationPoints_;
    private final double stddevs_;
    private final boolean extrapolatePayoff_;
    private final boolean flatPayoffExtrapolation_;
    private final Handle< YieldTermStructure > discountCurve_;
    private final Handle< Quote > oas_;
    private final Probabilities probabilities_;
    /**
     * Defaults: 64 pts, 7.0 stddevs, extrapolate=true, flatExtrapolation=false, empty OAS, empty discountCurve,
     * Probabilities.None.
     */
    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model) {
        this(model, 64, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model) {
        this(model, 64, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    // ── constructors ──────────────────────────────────────────────────────────

    /** Common ctor: integration pts + stddevs only. */
    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs) {
        this(model, integrationPoints, stddevs, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs) {
        this(model, integrationPoints, stddevs, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    /** Five-arg form: extrapolation flags, no OAS / discountCurve. */
    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    /** Full constructor. */
    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve,
            final Probabilities probabilities) {
        this(new Handle< Gaussian1dModel >(model), integrationPoints, stddevs, extrapolatePayoff,
                flatPayoffExtrapolation, oas, discountCurve, probabilities);
    }

    /** With a model that can be exchanged. */
    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve,
            final Probabilities probabilities) {
        super(model, new NonstandardSwaption.ArgumentsImpl(), new NonstandardSwaption.ResultsImpl());
        this.integrationPoints_ = integrationPoints;
        this.stddevs_ = stddevs;
        this.extrapolatePayoff_ = extrapolatePayoff;
        this.flatPayoffExtrapolation_ = flatPayoffExtrapolation;
        this.oas_ = (oas != null) ? oas : new Handle< Quote >();
        this.discountCurve_ = (discountCurve != null) ? discountCurve : new Handle< YieldTermStructure >();
        this.probabilities_ = probabilities;

        if ( !this.oas_.empty() ) {
            this.oas_.addObserver(this);
        }
        if ( !this.discountCurve_.empty() ) {
            this.discountCurve_.addObserver(this);
        }
    }

    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints) {
        this(model, integrationPoints, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints) {
        this(model, integrationPoints, 7.0, true, false, new Handle< Quote >(), new Handle< YieldTermStructure >(),
                Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, false, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, false, new Handle< Quote >(),
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas,
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas,
                new Handle< YieldTermStructure >(), Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Gaussian1dModel model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve,
                Probabilities.None);
    }

    public Gaussian1dNonstandardSwaptionEngine(final Handle< Gaussian1dModel > model, final int integrationPoints,
            final double stddevs, final boolean extrapolatePayoff, final boolean flatPayoffExtrapolation,
            final Handle< Quote > oas, final Handle< YieldTermStructure > discountCurve) {
        this(model, integrationPoints, stddevs, extrapolatePayoff, flatPayoffExtrapolation, oas, discountCurve,
                Probabilities.None);
    }

    /**
     * Mirrors {@code std::upper_bound(begin, end, value) - begin}: returns lowest index i such that dates.get(i) &gt;
     * value.
     */
    private static int upperBoundIndex(final List< Date > dates, final Date value) {
        final int n = dates.size();
        for ( int i = 0; i < n; i++ ) {
            if ( dates.get(i).gt(value) ) {
                return i;
            }
        }
        return n;
    }

    // ── accessors ─────────────────────────────────────────────────────────────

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

    public Handle< YieldTermStructure > discountCurve() {
        return discountCurve_;
    }

    // ── calibrationBasket() ───────────────────────────────────────────────────

    public Handle< Quote > oas() {
        return oas_;
    }

    // ── BasketGeneratingEngine hooks ──────────────────────────────────────────
    // These implement the four virtual methods from C++ BasketGeneratingEngine; the inner class in
    // calibrationBasket below calls them.

    public Probabilities probabilities() {
        return probabilities_;
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        final NonstandardSwaption.ArgumentsImpl args = (NonstandardSwaption.ArgumentsImpl) arguments_;
        final Instrument.ResultsImpl results = (Instrument.ResultsImpl) results_;

        QL.require(args.settlementMethod != Settlement.Method.ParYieldCurve,
                "cash settled (ParYieldCurve) swaptions not priced with " + "Gaussian1dNonstandardSwaptionEngine");

        final Date settlement = model().termStructure().currentLink().referenceDate();

        final Exercise exercise = args.exercise;
        final List< Date > exerciseDates = exercise.dates();

        // Expired?
        if ( exerciseDates.get(exerciseDates.size() - 1).le(settlement) ) {
            results.value = 0.0;
            return;
        }

        // C++ index bookkeeping
        int idx = exerciseDates.size() - 1;
        int minIdxAlive = upperBoundIndex(exerciseDates, settlement);

        // Option type: Payer swaption → Call, Receiver → Put
        // (C++: type = arguments_.type == Swap::Payer ? Option::Call : Option::Put)
        final Option.Type type = (args.type == VanillaSwap.Type.Payer) ? Option.Type.Call : Option.Type.Put;

        // Leg data from ArgumentsImpl (populated by NonstandardSwap.setupArguments)
        final List< Date > fixedResetDates = args.fixedResetDates;
        final List< Date > fixedPayDates = args.fixedPayDates;
        final List< Double > fixedCoupons = args.fixedCoupons;

        final List< Date > floatingResetDates = args.floatingResetDates;
        final List< Date > floatingPayDates = args.floatingPayDates;
        final List< Date > floatingFixingDates = args.floatingFixingDates;
        final List< Double > floatingAccrualTimes = args.floatingAccrualTimes;
        final List< Double > floatingSpreads = args.floatingSpreads;
        final List< Double > floatingGearings = args.floatingGearings;
        final List< Double > floatingCoupons = args.floatingCoupons;
        final boolean[] floatingIsRedemption = args.floatingIsRedemptionFlow;

        final Gaussian1dFloatingRates floatingRates =
                new Gaussian1dFloatingRates(model(), args.swap.floatingLeg(), args.swap.iborIndex());

        final Gaussian1dGrid grid = new Gaussian1dGrid(model(), stddevs_, integrationPoints_, extrapolatePayoff_,
                flatPayoffExtrapolation_, type);
        final int gridSize = grid.size();
        final double[] npv0 = new double[gridSize];
        final double[] npv1 = new double[gridSize];
        // one grid for each exercise date that is alive, the last one for no exercise at all
        final boolean withProbabilities = probabilities_ != Probabilities.None;
        final double[][] npvp0 = new double[withProbabilities ? idx - minIdxAlive + 2 : 0][gridSize];
        final double[][] npvp1 = new double[npvp0.length][gridSize];

        double expiry1Time = Constants.NULL_REAL;
        Date expiry0;
        double expiry0Time;

        do {
            if ( idx == minIdxAlive - 1 ) {
                expiry0 = settlement;
            } else {
                expiry0 = exerciseDates.get(idx);
            }
            expiry0Time = Math.max(model().termStructure().currentLink().timeFromReference(expiry0), 0.0);

            // upper_bound(fixedResetDates, expiry0 - 1)
            final Date justBefore = expiry0.add(-1);
            final int j1 = upperBoundIndex(fixedResetDates, justBefore);
            final int k1 = upperBoundIndex(floatingResetDates, justBefore);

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

                if ( expiry1Time != Constants.NULL_REAL ) {
                    final double zSpreadDf = oas_.empty()
                            ? 1.0
                            : JQuantMath.exp(-oas_.currentLink().value() * (expiry1Time - expiry0Time));
                    final Array states = grid.statesFrom(afterSettlement ? zk : 0.0, expiry0Time, expiry1Time);
                    price = grid.expectation(later, states, zSpreadDf);
                    for ( int m = 0; m < npvp0.length; m++ ) {
                        npvp0[m][k] = grid.expectation(laterp[m], states, zSpreadDf);
                    }
                }

                npv0[k] = price;

                // ── Exercise value at state z[k] ───────────────────────────
                if ( afterSettlement ) {

                    // Floating leg NPV
                    double floatingLegNpv = 0.0;
                    for ( int l = k1; l < floatingCoupons.size(); l++ ) {
                        final double zSpreadDf;
                        if ( oas_.empty() ) {
                            zSpreadDf = 1.0;
                        } else {
                            final double yf = model().termStructure().currentLink().dayCounter()
                                    .yearFraction(expiry0, floatingPayDates.get(l));
                            zSpreadDf = JQuantMath.exp(-oas_.currentLink().value() * yf);
                        }

                        final double amount;
                        if ( floatingIsRedemption[l] ) {
                            amount = floatingCoupons.get(l);
                        } else {
                            final double fwd = floatingRates.rate(l, floatingFixingDates.get(l), expiry0, zk);
                            amount =
                                    (floatingGearings.get(l) * fwd + floatingSpreads.get(l)) * floatingAccrualTimes.get(
                                            l)
                                            // C++ uses floatingNominal[l]; Java accesses it
                                            // via the args field directly
                                            * args.floatingNominal[l];
                        }

                        floatingLegNpv +=
                                amount * model().zerobond(floatingPayDates.get(l), expiry0, zk, discountCurve_)
                                        * zSpreadDf;
                    }

                    // Fixed leg NPV
                    double fixedLegNpv = 0.0;
                    for ( int l = j1; l < fixedCoupons.size(); l++ ) {
                        final double zSpreadDf;
                        if ( oas_.empty() ) {
                            zSpreadDf = 1.0;
                        } else {
                            final double yf = model().termStructure().currentLink().dayCounter()
                                    .yearFraction(expiry0, fixedPayDates.get(l));
                            zSpreadDf = JQuantMath.exp(-oas_.currentLink().value() * yf);
                        }

                        fixedLegNpv += fixedCoupons.get(l) * model().zerobond(fixedPayDates.get(l), expiry0, zk,
                                discountCurve_) * zSpreadDf;
                    }

                    double rebate = 0.0;
                    if ( exercise instanceof RebatedExercise rebated ) {
                        final Date rebateDate = rebated.rebatePaymentDate(idx);
                        final double zSpreadDf = oas_.empty() ? 1.0
                                : JQuantMath.exp(-oas_.currentLink().value() * model().termStructure().currentLink()
                                        .dayCounter().yearFraction(expiry0, rebateDate));
                        rebate = rebated.rebate(idx) * model().zerobond(rebateDate, expiry0, zk, discountCurve_)
                                * zSpreadDf;
                    }

                    final double exerciseValue =
                            ((type == Option.Type.Call ? 1.0 : -1.0) * (floatingLegNpv - fixedLegNpv) + rebate)
                                    / model().numeraire(expiry0Time, zk, discountCurve_);

                    if ( withProbabilities ) {
                        final double exercised = probabilities_ == Probabilities.Naive ? 1.0
                                : 1.0 / (model().zerobond(expiry0Time, 0.0, 0.0, discountCurve_) * model().numeraire(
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

            System.arraycopy(npv0, 0, npv1, 0, gridSize);
            for ( int m = 0; m < npvp0.length; m++ ) {
                System.arraycopy(npvp0[m], 0, npvp1[m], 0, gridSize);
            }

            expiry1Time = expiry0Time;

        } while ( --idx >= minIdxAlive - 1 );

        results.value = npv1[0] * model().numeraire(0.0, 0.0, discountCurve_);

        if ( withProbabilities ) {
            final double[] prob = new double[npvp1.length];
            for ( int m = 0; m < prob.length; m++ ) {
                prob[m] = npvp1[m][0] * (probabilities_ == Probabilities.Naive ? 1.0
                        : model().numeraire(0.0, 0.0, discountCurve_));
            }
            results.additionalResults().put("probabilities", prob);
        }
    }

    /**
     * Generates a calibration basket for a given exercise schedule.
     *
     * <p>Mirrors C++ {@code NonstandardSwaption::calibrationBasket()} which
     * delegates to {@code BasketGeneratingEngine::calibrationBasket()}. The four BGE abstract hooks
     * ({@code underlyingNpv}, {@code underlyingType}, {@code underlyingLastDate}, {@code initialGuess}) are satisfied
     * by this engine's protected methods.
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

        // Build an anonymous BGE subclass that routes the 4 abstract hooks
        // back into this engine's protected methods.
        final Gaussian1dNonstandardSwaptionEngine self = this;
        final BasketGeneratingEngine bge = new BasketGeneratingEngine(model_, oas_, discountCurve_) {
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

    /**
     * Mirrors C++ {@code underlyingNpv(expiry, y)}. Computes the NPV of the non-standard swap cashflows conditional on
     * {@code y} at the expiry date.
     */
    protected double underlyingNpv(final Date expiry, final double y) {
        final NonstandardSwaption.ArgumentsImpl args = (NonstandardSwaption.ArgumentsImpl) arguments_;

        final int fixedIdx = upperBoundIndex(args.fixedResetDates, expiry.add(-1));
        final int floatIdx = upperBoundIndex(args.floatingResetDates, expiry.add(-1));

        final Gaussian1dFloatingRates floatingRates =
                new Gaussian1dFloatingRates(model(), args.swap.floatingLeg(), args.swap.iborIndex());

        final double swapType = (args.type == VanillaSwap.Type.Payer) ? 1.0 : -1.0;

        double npv = 0.0;
        for ( int i = fixedIdx; i < args.fixedCoupons.size(); i++ ) {
            final double zSpreadDf = oas_.empty()
                    ? 1.0
                    : JQuantMath.exp(-oas_.currentLink().value() * model().termStructure().currentLink().dayCounter()
                            .yearFraction(expiry, args.fixedPayDates.get(i)));
            npv -= args.fixedCoupons.get(i) * model().zerobond(args.fixedPayDates.get(i), expiry, y, discountCurve_)
                    * zSpreadDf;
        }

        for ( int i = floatIdx; i < args.floatingCoupons.size(); i++ ) {
            final double amount;
            if ( !args.floatingIsRedemptionFlow[i] ) {
                final double fwd = floatingRates.rate(i, args.floatingFixingDates.get(i), expiry, y);
                amount = (args.floatingGearings.get(i) * fwd + args.floatingSpreads.get(i))
                        * args.floatingAccrualTimes.get(i) * args.floatingNominal[i];
            } else {
                amount = args.floatingCoupons.get(i);
            }
            final double zSpreadDf = oas_.empty()
                    ? 1.0
                    : JQuantMath.exp(-oas_.currentLink().value() * model().termStructure().currentLink().dayCounter()
                            .yearFraction(expiry, args.floatingPayDates.get(i)));
            npv += amount * model().zerobond(args.floatingPayDates.get(i), expiry, y, discountCurve_) * zSpreadDf;
        }

        return swapType * npv;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Mirrors C++ {@code underlyingType()}: returns the swap direction.
     */
    protected VanillaSwap.Type underlyingType() {
        return ((NonstandardSwaption.ArgumentsImpl) arguments_).swap.type();
    }

    /**
     * Mirrors C++ {@code underlyingLastDate()}: last fixed-leg pay date.
     */
    protected Date underlyingLastDate() {
        final List< Date > dates = ((NonstandardSwaption.ArgumentsImpl) arguments_).fixedPayDates;
        return dates.get(dates.size() - 1).clone();
    }

    /**
     * Mirrors C++ {@code initialGuess(expiry)}: returns (nominalAvg, maturityTime, weightedRate).
     */
    protected double[] initialGuess(final Date expiry) {
        final NonstandardSwaption.ArgumentsImpl args = (NonstandardSwaption.ArgumentsImpl) arguments_;
        final int fixedIdx = upperBoundIndex(args.fixedResetDates, expiry.add(-1));

        double nominalSum = 0.0;
        double weightedRate = 0.0;
        double ind = 0.0;
        for ( int i = fixedIdx; i < args.fixedResetDates.size(); i++ ) {
            final double nom = args.fixedNominal[i];
            double rate = args.fixedRate[i];
            nominalSum += nom;
            if ( Math.abs(rate) < 1e-15 )
                rate = 0.03; // better than zero
            weightedRate += nom * rate;
            if ( nom > 1e-8 )
                ind += 1.0;
        }
        if ( !(nominalSum > 0.0) ) {
            throw new LibraryException("sum of nominals on fixed leg must be positive (" + number(nominalSum) + ")");
        }
        final double nominalAvg = nominalSum / ind;
        weightedRate /= nominalSum;
        final double matTime =
                model().termStructure().currentLink().timeFromReference(underlyingLastDate()) - model().termStructure()
                        .currentLink().timeFromReference(expiry);
        return new double[] { nominalAvg, matTime, weightedRate };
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
