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
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticCEVEngine;
import org.jquantlib.pricingengines.vanilla.FdCEVVanillaEngine;
import org.jquantlib.pricingengines.vanilla.FdSabrVanillaEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** An option with a CEV or SABR engine calculates again when the discount curve changes, with the values of C++. */
public class DiscountCurveChangeTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("pricingengines/vanilla/discount_curve_change");
    private static final Date TODAY = new Date(16, Month.September, 2015);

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

    @Test
    public void optionsFollowTheCurve() {
        final SimpleQuote rate = new SimpleQuote(0.03);
        final Handle<YieldTermStructure> curve = new Handle<>(
                new FlatForward(TODAY, new Handle<Quote>(rate), new Actual365Fixed()));
        compare("analytic cev", rate, new AnalyticCEVEngine(1.0, 0.3, 0.7, curve));
        compare("fd cev", rate, new FdCEVVanillaEngine(1.0, 0.3, 0.7, curve, 20, 50));
        compare("fd sabr", rate, new FdSabrVanillaEngine(1.0, 0.3, 0.7, 0.4, -0.3, curve, 10, 30, 10));
        check.assertNoDifference();
    }

    private void compare(final String name, final SimpleQuote rate, final PricingEngine engine) {
        final JSONArray cpp = REFERENCE.getCase(name).expectedArray();
        rate.setValue(0.03);
        final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 1.05),
                new EuropeanExercise(TODAY.add(365)));
        option.setPricingEngine(engine);
        check.value(name + " before", cpp.get(0), option::NPV);
        rate.setValue(0.10);
        check.value(name + " after", cpp.get(1), option::NPV);
    }
}
