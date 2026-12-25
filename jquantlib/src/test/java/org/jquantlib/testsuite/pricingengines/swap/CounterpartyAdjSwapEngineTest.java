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

package org.jquantlib.testsuite.pricingengines.swap;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swap.CounterpartyAdjSwapEngine;
import org.jquantlib.pricingengines.swaption.JamshidianSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.function.Supplier;

/**
 * Swaps priced with the default risk of the counterparty and of the investor, against C++. The reference comes from
 * {@code migration-harness/cpp/probes/pricingengines/swap/counterparty_adj_swaps_probe.cpp}.
 */
public class CounterpartyAdjSwapEngineTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Calendar CALENDAR = new Target();
    private static final Handle<DefaultProbabilityTermStructure> NONE =
            new Handle<DefaultProbabilityTermStructure>();

    private final ReferenceReader reference = ReferenceReader.load("pricingengines/swap/counterparty_adj_swaps");
    private final ReferenceCheck check = new ReferenceCheck();
    private final SimpleQuote vol = new SimpleQuote(0.25);

    private Date savedDate;
    private Handle<YieldTermStructure> discount;
    private Handle<DefaultProbabilityTermStructure> counterparty;
    private Handle<DefaultProbabilityTermStructure> investor;
    private Handle<PricingEngine> jamshidian;
    private Euribor euribor;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        discount = flat(0.02);
        counterparty = hazard(0.04);
        investor = hazard(0.02);
        euribor = new Euribor(new Period(6, TimeUnit.Months), flat(0.03));
        jamshidian = new Handle<PricingEngine>(new JamshidianSwaptionEngine(new HullWhite(discount, 0.05, 0.01)));
    }

    @After
    public void tearDown() {
        euribor.clearFixings();
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Handle<DefaultProbabilityTermStructure> hazard(final double rate) {
        return new Handle<DefaultProbabilityTermStructure>(
                new FlatHazardRate(0, CALENDAR, rate, new Actual360()));
    }

    private static Schedule schedule(final Date start, final int months) {
        return new Schedule(start, CALENDAR.advance(start, 5, TimeUnit.Years), new Period(months, TimeUnit.Months),
                CALENDAR, BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
    }

    private VanillaSwap swap(final VanillaSwap.Type type, final boolean running) {
        final Date start = running ? CALENDAR.advance(TODAY, -18, TimeUnit.Months) : TODAY.add(2);
        final Schedule floating = schedule(start, 6);
        for (final Date d : floating.dates()) {
            final Date fixing = euribor.fixingDate(d);
            if (fixing.lt(TODAY)) {
                euribor.addFixing(fixing, 0.025, true);
            }
        }
        return new VanillaSwap(type, 1.0e6, schedule(start, 12), 0.028,
                new Thirty360(Thirty360.Convention.BondBasis), floating, euribor, 0.001, euribor.dayCounter());
    }

    private PricingEngine engine(final String name) {
        return switch (name) {
            case "volatility" -> new CounterpartyAdjSwapEngine(discount, 0.2, counterparty, 0.4);
            case "volatility and investor" ->
                    new CounterpartyAdjSwapEngine(discount, 0.2, counterparty, 0.4, investor, 0.3);
            case "quote and investor" -> CounterpartyAdjSwapEngine.fromBlackVolQuote(discount,
                    new Handle<Quote>(vol), counterparty, 0.4, investor, 0.3);
            case "swaption engine" -> new CounterpartyAdjSwapEngine(discount, jamshidian, counterparty, 0.4);
            case "swaption engine and investor" ->
                    new CounterpartyAdjSwapEngine(discount, jamshidian, counterparty, 0.4, investor, 0.3);
            default -> throw new AssertionError(name);
        };
    }

    @Test
    public void valuesAndFairRates() {
        for (final String name : reference.caseNames()) {
            if (name.startsWith("error/")) {
                continue;
            }
            final JSONObject inputs = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final VanillaSwap swap = swap(
                    inputs.getBoolean("payer") ? VanillaSwap.Type.Payer : VanillaSwap.Type.Receiver,
                    inputs.getBoolean("running"));
            vol.setValue(0.25);
            swap.setPricingEngine(engine(inputs.getString("engine")));
            check.value(name, cpp.get("NPV"), swap::NPV);
            check.value(name + " fair rate", cpp.get("fairRate"), swap::fairRate);
            vol.setValue(0.4);
            check.value(name + " with more volatility", cpp.get("NPV with more volatility"), swap::NPV);
            check.error(name + " fair spread", cpp.get("fairSpread"), swap::fairSpread);
        }
        check.assertNoDifference();
    }

    private void refused(final String name, final Supplier<PricingEngine> engine) {
        check.error(name, reference.getCase("error/" + name).expectedRaw(), () -> {
            final VanillaSwap swap = swap(VanillaSwap.Type.Payer, false);
            swap.setPricingEngine(engine.get());
            swap.NPV();
        });
    }

    @Test
    public void refusesTheSameAsCpp() {
        refused("no discount curve", () -> new CounterpartyAdjSwapEngine(new Handle<YieldTermStructure>(), jamshidian,
                counterparty, 0.4));
        refused("no counterparty curve",
                () -> new CounterpartyAdjSwapEngine(discount, jamshidian, NONE, 0.4, investor, 0.999));
        refused("no curve of defaults", () -> new CounterpartyAdjSwapEngine(discount, jamshidian, NONE, 0.4));
        refused("no swaption engine", () -> new CounterpartyAdjSwapEngine(discount, new Handle<PricingEngine>(),
                counterparty, 0.4));
        check.assertNoDifference();
    }
}
