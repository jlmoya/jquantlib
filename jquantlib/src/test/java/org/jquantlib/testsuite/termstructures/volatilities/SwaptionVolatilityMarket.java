/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityMatrix;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;

/**
 * At-the-money volatilities, volatility spreads and swap indexes of the tests of the volatility cubes: C++
 * {@code test-suite/swaptionvolstructuresutilities.hpp} and {@code CommonVars} of {@code swaptionvolatilitycube.cpp}.
 */
final class SwaptionVolatilityMarket {

    static final Calendar CALENDAR = new Target();
    static final BusinessDayConvention OPTION_BDC = BusinessDayConvention.ModifiedFollowing;
    static final DayCounter DAY_COUNTER = new Actual365Fixed();

    static final List<Period> ATM_OPTION_TENORS =
            Arrays.asList(months(1), months(6), years(1), years(5), years(10), years(30));
    static final List<Period> ATM_SWAP_TENORS = Arrays.asList(years(1), years(5), years(10), years(30));
    static final double[][] ATM_VOLS = {
            {0.1300, 0.1560, 0.1390, 0.1220},
            {0.1440, 0.1580, 0.1460, 0.1260},
            {0.1600, 0.1590, 0.1470, 0.1290},
            {0.1640, 0.1470, 0.1370, 0.1220},
            {0.1400, 0.1300, 0.1250, 0.1100},
            {0.1130, 0.1090, 0.1070, 0.0930}};

    static final List<Period> OPTION_TENORS = Arrays.asList(years(1), years(10), years(30));
    static final List<Period> SWAP_TENORS = Arrays.asList(years(2), years(10), years(30));
    static final List<Double> STRIKE_SPREADS = Arrays.asList(-0.020, -0.005, 0.000, 0.005, 0.020);
    static final double[][] VOL_SPREADS = {
            {0.0599, 0.0049, 0.0000, -0.0001, 0.0127},
            {0.0729, 0.0086, 0.0000, -0.0024, 0.0098},
            {0.0738, 0.0102, 0.0000, -0.0039, 0.0065},
            {0.0465, 0.0063, 0.0000, -0.0032, -0.0010},
            {0.0558, 0.0084, 0.0000, -0.0050, -0.0057},
            {0.0576, 0.0083, 0.0000, -0.0043, -0.0014},
            {0.0437, 0.0059, 0.0000, -0.0030, -0.0006},
            {0.0533, 0.0078, 0.0000, -0.0045, -0.0046},
            {0.0545, 0.0079, 0.0000, -0.0042, -0.0020}};

    final List<List<Handle<Quote>>> volSpreads = quotes(VOL_SPREADS);
    final SwapIndex swapIndexBase;
    final SwapIndex shortSwapIndexBase;

    SwaptionVolatilityMarket() {
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(0, new NullCalendar(), 0.05, new Actual365Fixed()));
        swapIndexBase = new EuriborSwapIsdaFixA(years(2), curve);
        shortSwapIndexBase = new EuriborSwapIsdaFixA(years(1), curve);
    }

    static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    static List<List<Handle<Quote>>> quotes(final double[][] values) {
        final List<List<Handle<Quote>>> quotes = new ArrayList<>();
        for (final double[] row : values) {
            final List<Handle<Quote>> handles = new ArrayList<>();
            for (final double value : row) {
                handles.add(new Handle<Quote>(new SimpleQuote(value)));
            }
            quotes.add(handles);
        }
        return quotes;
    }

    /** The same guess of the parameters for each smile of the cube. */
    static List<List<Handle<Quote>>> parametersGuess(final double... parameters) {
        final double[][] guess = new double[OPTION_TENORS.size() * SWAP_TENORS.size()][];
        Arrays.fill(guess, parameters);
        return quotes(guess);
    }

    static SwaptionVolatilityMatrix atmVolatilities(final VolatilityType type, final double shift) {
        return atmVolatilities(type, 1.0, shift == 0.0 ? null : Collections.nCopies(ATM_OPTION_TENORS.size(),
                Collections.nCopies(ATM_SWAP_TENORS.size(), shift)));
    }

    /** @param scale of the volatilities */
    static SwaptionVolatilityMatrix atmVolatilities(final VolatilityType type, final double scale,
            final List<List<Double>> shifts) {
        final List<List<Handle<? extends Quote>>> vols = new ArrayList<>();
        for (final double[] row : ATM_VOLS) {
            final List<Handle<? extends Quote>> handles = new ArrayList<>();
            for (final double vol : row) {
                handles.add(new Handle<Quote>(new SimpleQuote(scale * vol)));
            }
            vols.add(handles);
        }
        return new SwaptionVolatilityMatrix(CALENDAR, OPTION_BDC, ATM_OPTION_TENORS, ATM_SWAP_TENORS, vols,
                DAY_COUNTER, false, type, shifts);
    }

    static Handle<SwaptionVolatilityStructure> handle(final SwaptionVolatilityStructure volatilities) {
        return new Handle<>(volatilities);
    }
}
