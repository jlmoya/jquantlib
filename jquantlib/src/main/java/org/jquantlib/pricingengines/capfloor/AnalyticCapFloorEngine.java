/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is released under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.
*/

/*
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.pricingengines.capfloor;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.CppMath;
import org.jquantlib.model.AffineModel;
import org.jquantlib.model.shortrate.onefactormodels.TermStructureConsistentModel;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

/**
 * Analytic engine for cap/floor.
 *
 * <p>Mirrors C++ QuantLib v1.42.1
 * {@code ql/pricingengines/capfloor/analyticcapfloorengine.{hpp,cpp}} (the C++ class is
 * {@code GenericModelEngine<AffineModel, CapFloor::arguments, CapFloor::results>}). Java's {@link CapFloor.Engine}
 * already extends {@code GenericEngine<CapFloor.Arguments, CapFloor.Results>}; this class adds the {@link AffineModel}
 * hook explicitly because Java does not have {@code GenericModelEngine}.
 *
 * <p>Phase 2f WI-1.
 */
public class AnalyticCapFloorEngine extends CapFloor.Engine {

    private final AffineModel model_;
    private final Handle< YieldTermStructure > termStructure_;

    /**
     * @param model         affine short-rate model providing {@link AffineModel#discount(double)} and
     *                      {@link AffineModel#discountBondOption}
     * @param termStructure fallback yield curve, only consulted when {@code model} is not a
     *                      {@link TermStructureConsistentModel} (e.g. CIR, BlackKarasinski). Hull-White / G2 carry
     *                      their own.
     */
    public AnalyticCapFloorEngine(final AffineModel model, final Handle< YieldTermStructure > termStructure) {
        super();
        this.model_ = model;
        this.termStructure_ = termStructure;
        if ( this.model_ != null ) {
            this.model_.addObserver(this);
        }
        if ( this.termStructure_ != null ) {
            this.termStructure_.addObserver(this);
        }
    }

    /** Convenience overload used when the model carries its own term structure. */
    public AnalyticCapFloorEngine(final AffineModel model) {
        this(model, new Handle< YieldTermStructure >());
    }

    @Override
    public void calculate() {
        QL.require(model_ != null, "null model");

        // Select a YieldTermStructure handle based on the concrete model type. Pattern-matching
        // switch (JEP 441) replaces the original instanceof-chain; the default arm falls back to
        // the engine-level termStructure_ when the model does not expose one.
        final Handle< YieldTermStructure > yts = switch (model_) {
            case final TermStructureConsistentModel tscm -> tscm.termStructure();
            case final org.jquantlib.model.TermStructureConsistentModel tscm -> tscm.termStructure();
            default -> termStructure_;
        };
        final Date referenceDate = yts.currentLink().referenceDate();
        final DayCounter dayCounter = yts.currentLink().dayCounter();

        final CapFloor.ArgumentsImpl arguments = (CapFloor.ArgumentsImpl) arguments_;
        final CapFloor.ResultsImpl results = (CapFloor.ResultsImpl) results_;

        double value = 0.0;
        final CapFloor.Type type = arguments.type;
        final int nPeriods = arguments.endDates.length;

        final Settings settings = new Settings();
        boolean includeRefDatePayments = settings.includeReferenceDateEvents();
        if ( referenceDate.eq(settings.evaluationDate()) && settings.includeTodaysCashFlows() != null ) {
            includeRefDatePayments = settings.includeTodaysCashFlows();
        }

        for ( int i = 0; i < nPeriods; i++ ) {
            final double fixingTime = dayCounter.yearFraction(referenceDate, arguments.fixingDates[i]);
            final double paymentTime = dayCounter.yearFraction(referenceDate, arguments.endDates[i]);

            final boolean notExpired = includeRefDatePayments ? paymentTime >= 0.0 : paymentTime > 0.0;
            if ( !notExpired ) {
                continue;
            }

            final double tenor = arguments.accrualTimes[i];
            final double fixing = arguments.forwards[i];

            if ( fixingTime <= 0.0 ) {
                // Past fixing — collapse to a discounted intrinsic payoff.
                if ( type == CapFloor.Type.Cap || type == CapFloor.Type.Collar ) {
                    final double discount = model_.discount(paymentTime);
                    final double strike = arguments.capRates[i];
                    value += discount * arguments.nominals[i] * tenor * arguments.gearings[i] * CppMath.max(0.0,
                            fixing - strike);
                }
                if ( type == CapFloor.Type.Floor || type == CapFloor.Type.Collar ) {
                    final double discount = model_.discount(paymentTime);
                    final double strike = arguments.floorRates[i];
                    final double mult = (type == CapFloor.Type.Floor) ? 1.0 : -1.0;
                    value += discount * arguments.nominals[i] * tenor * mult * arguments.gearings[i] * CppMath.max(0.0,
                            strike - fixing);
                }
            } else {
                final double maturity = dayCounter.yearFraction(referenceDate, arguments.startDates[i]);
                if ( type == CapFloor.Type.Cap || type == CapFloor.Type.Collar ) {
                    final double temp = 1.0 + arguments.capRates[i] * tenor;
                    value += arguments.nominals[i] * arguments.gearings[i] * temp * model_.discountBondOption(
                            Option.Type.Put, 1.0 / temp, maturity, paymentTime);
                }
                if ( type == CapFloor.Type.Floor || type == CapFloor.Type.Collar ) {
                    final double temp = 1.0 + arguments.floorRates[i] * tenor;
                    final double mult = (type == CapFloor.Type.Floor) ? 1.0 : -1.0;
                    value += arguments.nominals[i] * arguments.gearings[i] * temp * mult * model_.discountBondOption(
                            Option.Type.Call, 1.0 / temp, maturity, paymentTime);
                }
            }
        }

        results.value = value;
    }
}
