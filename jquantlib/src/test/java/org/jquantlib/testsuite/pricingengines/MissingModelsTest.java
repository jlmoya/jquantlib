/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Cap;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.model.shortrate.ShortRateModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.McSimulation;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.AnalyticCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.MCHullWhiteCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.MakeMCHullWhiteCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.TreeCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.gaussian1d.Gaussian1dCapFloorEngine;
import org.jquantlib.pricingengines.swaption.FdG2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.FdHullWhiteSwaptionEngine;
import org.jquantlib.pricingengines.swaption.G2SwaptionEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dJamshidianSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

/**
 * Engines without a model, or with a model without a curve: they can be made, and refuse when they have to price.
 * Reference: {@code migration-harness/cpp/probes/pricingengines/missing_models_probe.cpp}.
 */
public class MissingModelsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/missing_models");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private Handle<YieldTermStructure> curve;
    private IborIndex index;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        index = new Euribor(new Period(6, TimeUnit.Months), curve);
    }

    @Test
    public void swaptions() {
        final HullWhite noHullWhite = null;
        final G2 noG2 = null;
        final Gaussian1dModel noGaussian = null;
        swaptions("Jamshidian", () -> new JamshidianSwaptionEngine(noHullWhite));
        swaptions("Jamshidian with curve", () -> new JamshidianSwaptionEngine(noHullWhite, curve));
        swaptions("Gaussian1d Jamshidian", () -> new Gaussian1dJamshidianSwaptionEngine(noGaussian));
        swaptions("finite differences, Hull-White", () -> new FdHullWhiteSwaptionEngine(noHullWhite));
        swaptions("finite differences, G2", () -> new FdG2SwaptionEngine(noG2));
        swaptions("G2", () -> new G2SwaptionEngine(noG2, 6.0, 16));
        swaptions("tree", () -> new TreeSwaptionEngine((ShortRateModel) null, 10, curve));
        check.assertNoDifference();
    }

    @Test
    public void swaptionsWithoutCurve() {
        final RelinkableHandle<YieldTermStructure> lost = new RelinkableHandle<>(curve.currentLink());
        final HullWhite hullWhite = new HullWhite(lost);
        final G2 g2 = new G2(lost);
        final String loses = "a Hull-White model loses its curve";
        check.error(loses, REFERENCE.getCase(loses).expectedRaw(), () -> lost.linkTo(null));
        swaptions("Jamshidian, model without curve", () -> new JamshidianSwaptionEngine(hullWhite, curve));
        swaptions("finite differences, Hull-White without curve", () -> new FdHullWhiteSwaptionEngine(hullWhite));
        swaptions("finite differences, G2 without curve", () -> new FdG2SwaptionEngine(g2));
        caps("Monte Carlo cap, model without curve", () -> new MCHullWhiteCapFloorEngine(hullWhite, false, false, 128,
                McSimulation.NULL_TOLERANCE, 1000, 42));
        check.assertNoDifference();
    }

    @Test
    public void caps() {
        caps("analytic cap", () -> new AnalyticCapFloorEngine(null));
        caps("Gaussian1d cap", () -> new Gaussian1dCapFloorEngine(null));
        caps("tree cap", () -> new TreeCapFloorEngine((ShortRateModel) null, 10, curve));
        caps("Monte Carlo cap", () -> new MCHullWhiteCapFloorEngine(null, false, false, 128,
                McSimulation.NULL_TOLERANCE, 1000, 42));
        caps("Monte Carlo cap, no samples", () -> new MCHullWhiteCapFloorEngine(null, false, false,
                McSimulation.NULL_SAMPLES, McSimulation.NULL_TOLERANCE, 1000, 42));
        caps("Monte Carlo cap by its maker",
                () -> new MakeMCHullWhiteCapFloorEngine(null).withSamples(128).withSeed(42).value());
        check.assertNoDifference();
    }

    private void swaptions(final String name, final Supplier<PricingEngine> engine) {
        final Exercise european = new EuropeanExercise(new Date(16, 9, 2016));
        final Exercise bermudan =
                new BermudanExercise(new Date[] {new Date(16, 9, 2016), new Date(18, 9, 2017)});
        refused(name + ", European", new Swaption(swap(0.0), european), engine);
        refused(name + ", Bermudan", new Swaption(swap(0.0), bermudan), engine);
        refused(name + ", spread", new Swaption(swap(0.001), european), engine);
        refused(name + ", par yield curve", new Swaption(swap(0.0), european, Settlement.Type.Cash,
                Settlement.Method.ParYieldCurve), engine);
    }

    private void caps(final String name, final Supplier<PricingEngine> engine) {
        refused(name, new MakeCapFloor(CapFloor.Type.Cap, new Period(3, TimeUnit.Years), index, 0.03,
                new Period(0, TimeUnit.Days)).value(), engine);
        final Leg leg = new IborLeg(schedule(6), index).withNotionals(100.0).withSpreads(0.001).Leg();
        refused(name + ", spread", new Cap(leg, List.of(0.03)), engine);
    }

    private void refused(final String name, final Instrument instrument, final Supplier<PricingEngine> engine) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), () -> {
            instrument.setPricingEngine(engine.get());
            instrument.NPV();
        });
    }

    private VanillaSwap swap(final double spread) {
        return new VanillaSwap(VanillaSwap.Type.Payer, 100.0, schedule(12), 0.03,
                new Thirty360(Thirty360.Convention.BondBasis), schedule(6), index, spread, new Actual360());
    }

    private static Schedule schedule(final int months) {
        return new Schedule(new Date(18, 9, 2016), new Date(18, 9, 2019), new Period(months, TimeUnit.Months),
                new Target(), BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
    }
}
