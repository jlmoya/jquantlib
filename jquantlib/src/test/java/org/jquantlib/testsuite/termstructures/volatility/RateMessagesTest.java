/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatility;

import java.util.Collections;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.Sabr;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionlet;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

/**
 * The errors of volatility classes that print a rate as a percentage, against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/rate_messages_probe.cpp}.
 */
public class RateMessagesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/rate_messages");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final VolatilityType LOGNORMAL = VolatilityType.ShiftedLognormal;

    private final ReferenceCheck check = new ReferenceCheck();

    private void refused(final String name, final Runnable refused) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), refused);
    }

    @Test
    public void sabr() {
        final Sabr sabr = new Sabr();
        final double[] parameters = {0.1, 0.5, 0.4, -0.2};
        refused("sabr strike", () -> sabr.sabrVolatility(-0.0123456789, 0.03, 1.0, 0.1, 0.5, 0.4, -0.2, LOGNORMAL));
        refused("sabr forward", () -> sabr.sabrVolatility(0.03, 0.0, 1.0, 0.1, 0.5, 0.4, -0.2, LOGNORMAL));
        refused("sabr expiry", () -> sabr.sabrVolatility(0.03, 0.03, -0.123456789, 0.1, 0.5, 0.4, -0.2, LOGNORMAL));
        refused("shifted sabr strike",
                () -> sabr.shiftedSabrVolatility(-0.02, 0.03, 1.0, 0.1, 0.5, 0.4, -0.2, 0.01, LOGNORMAL));
        refused("shifted sabr forward",
                () -> sabr.shiftedSabrVolatility(0.03, -0.02, 1.0, 0.1, 0.5, 0.4, -0.2, 0.01, LOGNORMAL));
        refused("sabr section by time", () -> new SabrSmileSection(1.0, -0.02, parameters, 0.01, LOGNORMAL));
        refused("sabr section by date", () -> new SabrSmileSection(TODAY.add(365), -0.02, parameters, TODAY,
                new Actual365Fixed(), 0.01, LOGNORMAL));
        check.assertNoDifference();
    }

    @Test
    public void strikesInTheWrongOrder() {
        new Settings().setEvaluationDate(TODAY.clone());
        final Matrix volatilities = new Matrix(2, 3);
        volatilities.fill(0.2);
        refused("cap surface strikes", () -> new CapFloorTermVolSurface(0, new Target(),
                BusinessDayConvention.Following, List.of(new Period(1, TimeUnit.Years), new Period(2, TimeUnit.Years)),
                new double[] {0.02, 0.035, 0.03}, volatilities, new Actual365Fixed()));
        final List<Handle<? extends Quote>> quotes = Collections.nCopies(3, new Handle<Quote>(new SimpleQuote(0.2)));
        refused("optionlet strikes", () -> new StrippedOptionlet(0, new Target(), BusinessDayConvention.Following,
                new Euribor6M(), List.of(TODAY.add(180), TODAY.add(360)),
                List.of(List.of(0.02, 0.035, 0.04), List.of(0.02, 0.05, 0.03)), List.of(quotes, quotes),
                new Actual365Fixed(), LOGNORMAL, 0.0));
        check.assertNoDifference();
    }
}
