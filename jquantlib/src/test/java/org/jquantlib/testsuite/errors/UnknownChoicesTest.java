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
package org.jquantlib.testsuite.errors;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.asian.AnalyticContinuousGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.asian.AnalyticDiscreteGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.experimental.credit.BlackCdsOptionEngine;
import org.jquantlib.experimental.credit.CdsOption;
import org.jquantlib.experimental.credit.LatentModel;
import org.jquantlib.experimental.exoticoptions.EverestOption;
import org.jquantlib.experimental.exoticoptions.HimalayaOption;
import org.jquantlib.experimental.exoticoptions.MCEverestEngine;
import org.jquantlib.experimental.exoticoptions.MCHimalayaEngine;
import org.jquantlib.experimental.exoticoptions.MCPagodaEngine;
import org.jquantlib.experimental.exoticoptions.PagodaOption;
import org.jquantlib.experimental.forward.AnalyticHestonForwardEuropeanEngine;
import org.jquantlib.experimental.mcbasket.MCAmericanPathEngine;
import org.jquantlib.experimental.mcbasket.MCPathBasketEngine;
import org.jquantlib.experimental.mcbasket.PathMultiAssetOption;
import org.jquantlib.experimental.mcbasket.PathPayoff;
import org.jquantlib.experimental.processes.ExtendedBlackScholesMertonProcess;
import org.jquantlib.experimental.processes.ExtendedOrnsteinUhlenbeckProcess;
import org.jquantlib.experimental.variancegamma.FFTVarianceGammaEngine;
import org.jquantlib.experimental.variancegamma.VarianceGammaProcess;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.ContinuousAveragingAsianOption;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Protection;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.methods.montecarlo.LsmBasisSystem;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.processes.EulerDiscretization;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.Merton76Process;
import org.jquantlib.model.shortrate.StochasticProcessArray;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.CalibrationEntry;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.CalibrationType;
import org.jquantlib.termstructures.volatilities.equityfx.AndreasenHugeVolatilityInterpl.InterpolationType;
import org.jquantlib.termstructures.yieldcurves.BondHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.PolymorphicVisitor;
import org.junit.Test;

/**
 * What the library says when a choice is missing, where C++ has an enumeration with a value without a name, and when a
 * process is of the wrong class. Reference: {@code migration-harness/cpp/probes/errors/unknown_choices_probe.cpp}.
 */
public class UnknownChoicesTest {

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date NEXT_YEAR = TODAY.add(365);
    private static final DayCounter DC = new Actual365Fixed();
    private static final int NONE = McSimulation.NULL_SAMPLES;

    private static final class NoPayoff extends PathPayoff {
        @Override
        public String name() {
            return "none";
        }

        @Override
        public String description() {
            return "none";
        }

        @Override
        public void value(final Matrix path, final List<Handle<YieldTermStructure>> forwardTermStructures,
                final Array payments, final Array exercises, final List<Array> states) {
            // pays nothing
        }

        @Override
        public int basisSystemDimension() {
            return 1;
        }

        @Override
        public void accept(final PolymorphicVisitor pv) {
            // not visited
        }
    }

    private static final class PathOption extends PathMultiAssetOption {
        @Override
        public PathPayoff pathPayoff() {
            return new NoPayoff();
        }

        @Override
        public List<Date> fixingDates() {
            return List.of(NEXT_YEAR);
        }
    }

    private static Handle<Quote> quote(final double value) {
        return new Handle<>(new SimpleQuote(value));
    }

    private static void price(final Instrument instrument, final PricingEngine engine) {
        instrument.setPricingEngine(engine);
        instrument.NPV();
    }

    @Test
    public void refusedAsInCpp() {
        new Settings().setEvaluationDate(TODAY.clone());
        final Handle<Quote> spot = quote(100.0);
        final Handle<YieldTermStructure> rate = new Handle<>(new FlatForward(TODAY, 0.03, DC));
        final Handle<YieldTermStructure> dividend = new Handle<>(new FlatForward(TODAY, 0.01, DC));
        final Handle<BlackVolTermStructure> vol =
                new Handle<>(new BlackConstantVol(TODAY, new NullCalendar(), 0.2, DC));
        final Exercise exercise = new EuropeanExercise(NEXT_YEAR);
        final Map<String, Runnable> cases = new LinkedHashMap<>();

        cases.put("process/extended Black-Scholes", () -> new ExtendedBlackScholesMertonProcess(spot, dividend, rate,
                vol, new EulerDiscretization(), null).evolve(0.0, 100.0, 0.1, 0.5));
        cases.put("process/extended Ornstein-Uhlenbeck",
                () -> new ExtendedOrnsteinUhlenbeckProcess(1.0, 0.2, 3.0, x -> 3.0, null).expectation(0.0, 3.0, 0.1));

        final HestonProcess heston = new HestonProcess(rate, dividend, spot, 0.04, 1.0, 0.04, 0.3, -0.5);
        final PlainVanillaPayoff noType = new PlainVanillaPayoff(null, 100.0);
        cases.put("option type/continuous asian option",
                () -> price(new ContinuousAveragingAsianOption(AverageType.Geometric, TODAY, noType, exercise),
                        new AnalyticContinuousGeometricAveragePriceAsianHestonEngine(heston)));
        cases.put("option type/discrete asian option",
                () -> price(new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                        List.of(TODAY.add(180), NEXT_YEAR), noType, exercise),
                        new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(heston)));
        cases.put("option type/forward option",
                () -> price(new ForwardVanillaOption(1.0, TODAY.add(180), noType, exercise),
                        new AnalyticHestonForwardEuropeanEngine(heston)));
        cases.put("option type/variance gamma", () -> price(new EuropeanOption(noType, exercise),
                new FFTVarianceGammaEngine(new VarianceGammaProcess(spot, dividend, rate, 0.2, 0.05, -0.1))));

        // a one-dimensional process with dates that is no Black-Scholes process
        final StochasticProcessArray processes = new StochasticProcessArray(
                Collections.nCopies(2, new Merton76Process(spot, dividend, rate, vol, quote(1.0), quote(-0.05),
                        quote(0.1))), new Matrix(new double[][] {{1.0, 0.5}, {0.5, 1.0}}));
        final List<Date> fixings = List.of(TODAY.add(180), NEXT_YEAR);
        cases.put("Black-Scholes process/everest", () -> price(new EverestOption(100.0, 0.1, exercise),
                new MCEverestEngine(processes, 2, NONE, false, false, 10, Constants.NULL_REAL, NONE, 42)));
        cases.put("Black-Scholes process/himalaya", () -> price(new HimalayaOption(fixings, 100.0),
                new MCHimalayaEngine(processes, false, false, 10, Constants.NULL_REAL, NONE, 42)));
        cases.put("Black-Scholes process/pagoda", () -> price(new PagodaOption(fixings, 0.2, 0.6),
                new MCPagodaEngine(processes, false, false, 10, Constants.NULL_REAL, NONE, 42)));
        cases.put("Black-Scholes process/path basket", () -> price(new PathOption(), new MCPathBasketEngine(processes,
                2, NONE, false, false, false, 10, Constants.NULL_REAL, NONE, 42)));
        cases.put("Black-Scholes process/american path", () -> price(new PathOption(), new MCAmericanPathEngine(
                processes, 2, NONE, false, false, false, 10, Constants.NULL_REAL, NONE, 42, 10)));

        cases.put("credit/option after the first coupon", () -> price(
                new CdsOption(new CreditDefaultSwap(Protection.Side.Buyer, 100.0, 0.01,
                        new Schedule(TODAY, TODAY.add(new Period(5, TimeUnit.Years)), new Period(3, TimeUnit.Months),
                                new NullCalendar(), BusinessDayConvention.Unadjusted,
                                BusinessDayConvention.Unadjusted, DateGeneration.Rule.Forward, false),
                        BusinessDayConvention.Unadjusted, DC), exercise),
                new BlackCdsOptionEngine(new Handle<>(new FlatHazardRate(TODAY, 0.02, DC)), 0.4, rate, quote(0.3))));
        cases.put("credit/integration of a latent model", () -> LatentModel.createLMIntegration(1, null));

        cases.put("local volatility/interpolation",
                () -> localVolatility(spot, rate, dividend, exercise, null, CalibrationType.Call));
        cases.put("local volatility/calibration",
                () -> localVolatility(spot, rate, dividend, exercise, InterpolationType.CubicSpline, null));
        cases.put("yield/price of a bond helper", () -> {
            final BondHelper helper = new BondHelper(quote(98.0),
                    new ZeroCouponBond(0, new NullCalendar(), 100.0, NEXT_YEAR), null);
            helper.setTermStructure(rate.currentLink());
            helper.impliedQuote();
        });
        cases.put("regression/polynomials", () -> LsmBasisSystem.pathBasisSystem(2, null));

        final ReferenceReader reference = ReferenceReader.load("errors/unknown_choices");
        final ReferenceCheck check = new ReferenceCheck();
        check.same("cases", reference.caseNames(), () -> List.copyOf(cases.keySet()));
        cases.forEach((name, refused) -> check.error(name, reference.getCase(name).expectedRaw(), refused));
        check.assertNoDifference();
    }

    private static void localVolatility(final Handle<Quote> spot, final Handle<YieldTermStructure> rate,
            final Handle<YieldTermStructure> dividend, final Exercise exercise, final InterpolationType interpolation,
            final CalibrationType calibration) {
        final List<CalibrationEntry> calls = List.of(90.0, 100.0, 110.0).stream()
                .map(k -> new CalibrationEntry(
                        new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, k), exercise),
                        new SimpleQuote(0.2)))
                .toList();
        new AndreasenHugeVolatilityInterpl(calls, spot, rate, dividend, interpolation, calibration, 50)
                .optionPrice(0.5, 100.0, Option.Type.Call);
    }
}
