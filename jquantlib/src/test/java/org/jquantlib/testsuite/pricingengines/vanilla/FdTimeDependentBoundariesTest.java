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
package org.jquantlib.testsuite.pricingengines.vanilla;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.pricingengines.vanilla.FdCEVVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdSabrVanillaEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The CEV and SABR engines, whose boundaries have a value that depends on the time, with every finite difference
 * scheme. Reference: {@code migration-harness/cpp/probes/pricingengines/vanilla/fd_time_dependent_boundaries_probe.cpp}.
 */
public class FdTimeDependentBoundariesTest {

    private static final Date TODAY = new Date(16, 9, 2015);

    /**
     * Relative, for "sabr/MethodOfLines/3/call" only: the value of C++ moves by 1.265e-12 when the last digit of the
     * correlation changes, because the steps of the adaptive Runge-Kutta scheme depend on the rounding.
     */
    private static final double MOVEMENT = 1.265e-12;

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
            case "MethodOfLines" -> FdmSchemeDesc.MethodOfLines();
            case "Hundsdorfer" -> FdmSchemeDesc.Hundsdorfer();
            case "CrankNicolson" -> FdmSchemeDesc.CrankNicolson();
            case "Douglas" -> FdmSchemeDesc.Douglas();
            case "CraigSneyd" -> FdmSchemeDesc.CraigSneyd();
            case "ModifiedCraigSneyd" -> FdmSchemeDesc.ModifiedCraigSneyd();
            case "ImplicitEuler" -> FdmSchemeDesc.ImplicitEuler();
            case "TrBDF2" -> FdmSchemeDesc.TrBDF2();
            default -> throw new IllegalArgumentException(name);
        };
    }

    private static void compare(final String engine) {
        final Handle<YieldTermStructure> rate = new Handle<>(new FlatForward(TODAY, 0.05, new Actual365Fixed()));
        final ReferenceReader reference = ReferenceReader.load("pricingengines/vanilla/fd_time_dependent_boundaries");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            if (!name.startsWith(engine)) {
                continue;
            }
            final JSONObject inputs = reference.getCase(name).inputs();
            final FdmSchemeDesc scheme = scheme(inputs.getString("scheme"));
            final int damping = inputs.getInt("damping");
            final boolean call = inputs.getBoolean("call");
            final VanillaOption option = new VanillaOption(
                    new PlainVanillaPayoff(call ? Option.Type.Call : Option.Type.Put, call ? 1.5 : 3.0),
                    new EuropeanExercise(TODAY.add(365)));
            option.setPricingEngine("cev".equals(engine)
                    ? new FdCEVVanillaEngine(2.0, 0.5, 0.6, rate, 10, 40, damping, 1.0, 1e-2, scheme)
                    : new FdSabrVanillaEngine(2.0, 0.5, 0.6, 0.4, -0.3, rate, 10, 40, 11, damping, 1.0, 1e-2, scheme));
            check.value(name, reference.getCase(name).expectedRaw(),
                    "sabr/MethodOfLines/3/call".equals(name) ? MOVEMENT : Tolerance.TIGHT_REL, option::NPV);
        }
        check.assertNoDifference();
    }

    @Test
    public void cev() {
        compare("cev");
    }

    @Test
    public void sabr() {
        compare("sabr");
    }
}
