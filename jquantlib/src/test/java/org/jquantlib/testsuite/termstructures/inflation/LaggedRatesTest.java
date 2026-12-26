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
package org.jquantlib.testsuite.termstructures.inflation;

import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.inflation.MultiplicativePriceSeasonality;
import org.jquantlib.termstructures.inflation.Seasonality;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The deprecated rates of the inflation curves that take an observation lag.
 * Reference: {@code migration-harness/cpp/probes/termstructures/inflation/lagged_rates_probe.cpp}.
 */
@SuppressWarnings("deprecation")
public class LaggedRatesTest {

    private static final Date TODAY = new Date(16, 9, 2015);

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

    private static void compare(final ReferenceCheck check, final String name, final Object cpp,
            final DoubleSupplier rate) {
        if (cpp instanceof String) {
            check.error(name, cpp, rate::getAsDouble);
        } else {
            check.value(name, cpp, rate);
        }
    }

    @Test
    public void ratesWithALag() {
        final Date[] dates = {new Date(1, 6, 2015), new Date(1, 6, 2016), new Date(1, 6, 2018), new Date(1, 6, 2020)};
        final double[] rates = {0.01, 0.015, 0.022, 0.025};
        final double[] factors = {1.003, 1.001, 0.999, 1.002, 0.998, 1.004, 0.997, 1.0, 1.001, 0.996, 1.002, 0.997};
        final ReferenceReader reference = ReferenceReader.load("termstructures/inflation/lagged_rates");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            final JSONObject inputs = reference.getCase(name).inputs();
            final Frequency frequency = inputs.getBoolean("quarterly") ? Frequency.Quarterly : Frequency.Monthly;
            final Seasonality seasonality = inputs.getBoolean("seasonal")
                    ? new MultiplicativePriceSeasonality(new Date(1, 1, 2015), Frequency.Monthly, factors) : null;
            final ZeroInflationTermStructure zero = new InterpolatedZeroInflationCurve<>(Linear.class, TODAY, dates,
                    rates, frequency, new Actual365Fixed(), seasonality);
            final YoYInflationTermStructure yoy = new InterpolatedYoYInflationCurve<>(Linear.class, TODAY, dates,
                    rates, frequency, new Actual365Fixed(), seasonality);
            final Date date = new Date(inputs.getLong("date"));
            final Period lag =
                    new Period(inputs.getInt("lag"), inputs.getBoolean("months") ? TimeUnit.Months : TimeUnit.Days);
            final boolean linear = inputs.getBoolean("linear");
            final boolean extrapolate = inputs.getBoolean("extrapolate");
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            compare(check, name + " zero", cpp.get("zero"), () -> zero.zeroRate(date, lag, linear, extrapolate));
            compare(check, name + " yoy", cpp.get("yoy"), () -> yoy.yoyRate(date, lag, linear, extrapolate));
            if (!extrapolate) {
                compare(check, name + " zero, shorter", cpp.get("zero"), () -> zero.zeroRate(date, lag, linear));
                compare(check, name + " yoy, shorter", cpp.get("yoy"), () -> yoy.yoyRate(date, lag, linear));
                if (!linear) {
                    compare(check, name + " zero, shortest", cpp.get("zero"), () -> zero.zeroRate(date, lag));
                    compare(check, name + " yoy, shortest", cpp.get("yoy"), () -> yoy.yoyRate(date, lag));
                }
            }
        }
        check.assertNoDifference();
    }
}
