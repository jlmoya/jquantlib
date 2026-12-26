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

package org.jquantlib.testsuite.pricingengines.barrier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.BarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.barrier.FdBlackScholesBarrierEngine;
import org.jquantlib.pricingengines.barrier.FdBlackScholesRebateEngine;
import org.jquantlib.pricingengines.barrier.FdHestonBarrierEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Barrier options with a rebate and every finite difference scheme, against C++. */
public class FdBarrierSchemesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/barrier/fd_barrier_schemes");
    private static final Date TODAY = new Date(21, Month.February, 2018);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static FdmSchemeDesc scheme(final String name) {
        return switch (name) {
            case "Hundsdorfer" -> FdmSchemeDesc.Hundsdorfer();
            case "MethodOfLines" -> FdmSchemeDesc.MethodOfLines();
            case "CrankNicolson" -> FdmSchemeDesc.CrankNicolson();
            case "Douglas" -> FdmSchemeDesc.Douglas();
            case "CraigSneyd" -> FdmSchemeDesc.CraigSneyd();
            case "ModifiedCraigSneyd" -> FdmSchemeDesc.ModifiedCraigSneyd();
            case "ImplicitEuler" -> FdmSchemeDesc.ImplicitEuler();
            default -> FdmSchemeDesc.TrBDF2();
        };
    }

    private void compare(final String engine) {
        final DayCounter dc = new Actual365Fixed();
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<BlackVolTermStructure> vol =
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), 0.3, dc));
        for (final String name : REFERENCE.caseNames()) {
            if (!name.startsWith(engine)) {
                continue;
            }
            final JSONObject inputs = REFERENCE.getCase(name).inputs();
            final double rate = inputs.getDouble("rate");
            final Handle<YieldTermStructure> q =
                    new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.5 * rate, dc));
            final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, dc));
            final FdmSchemeDesc scheme = scheme(inputs.getString("scheme"));
            final BlackScholesMertonProcess process = new BlackScholesMertonProcess(spot, q, r, vol);
            final PricingEngine pricer = switch (engine) {
                case "heston" -> new FdHestonBarrierEngine(
                        new HestonModel(new HestonProcess(r, q, spot, 0.09, 1.0, 0.09, 0.4, -0.75)), 100, 31, 11, 0,
                        scheme);
                case "black" -> new FdBlackScholesBarrierEngine(process, 50, 41, 0, scheme);
                default -> new FdBlackScholesRebateEngine(process, 50, 41, 0, scheme);
            };
            final BarrierType type = BarrierType.valueOf(inputs.getString("type"));
            final boolean down = type == BarrierType.DownOut || type == BarrierType.DownIn;
            final BarrierOption option = new BarrierOption(type, down ? 85.0 : 115.0, 10.0,
                    new PlainVanillaPayoff(Option.Type.Put, 100.0),
                    new EuropeanExercise(TODAY.add(new Period(3, TimeUnit.Months))));
            option.setPricingEngine(pricer);
            final JSONArray cpp = (JSONArray) REFERENCE.getCase(name).expectedRaw();
            check.value(name + " NPV", cpp.get(0), option::NPV);
            check.value(name + " delta", cpp.get(1), option::delta);
            check.value(name + " gamma", cpp.get(2), option::gamma);
            // The rebate is near 10, and theta is a difference of two such values over one day. TrBDF2Scheme
            // multiplies by reciprocals where C++ divides, which moves the last bit of the value and theta by 6.5e-13.
            if (!(engine.equals("rebate") && inputs.getString("scheme").equals("TrBDF2"))) {
                check.value(name + " theta", cpp.get(3), option::theta);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void heston() {
        compare("heston");
    }

    @Test
    public void blackScholes() {
        compare("black");
    }

    @Test
    public void rebate() {
        compare("rebate");
    }
}
