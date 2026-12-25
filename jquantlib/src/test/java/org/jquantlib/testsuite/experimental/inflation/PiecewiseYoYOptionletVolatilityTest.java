/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.inflation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.inflation.PiecewiseYoYOptionletVolatility;
import org.jquantlib.experimental.inflation.YoYOptionletHelper;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.inflation.YYUKRPI;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.pricingengines.inflation.YoYInflationBlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.volatility.inflation.ConstantYoYOptionletVolatility;
import org.jquantlib.termstructures.volatility.inflation.YoYOptionletVolatilitySurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * A curve of year-on-year caplet volatilities found from the prices of caps, against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/inflation/piecewise_yoy_optionlet_volatility_probe.cpp}.
 */
public class PiecewiseYoYOptionletVolatilityTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/inflation/piecewise_yoy_optionlet_volatility");
    private static final Date TODAY = new Date(13, 8, 2007);
    private static final Period LAG = new Period(3, TimeUnit.Months);
    private static final BusinessDayConvention BDC = BusinessDayConvention.ModifiedFollowing;

    private final Calendar calendar = new UnitedKingdom();
    private final DayCounter dayCounter = new ActualActual(ActualActual.Convention.ISDA);
    private final JSONArray prices = REFERENCE.getCase("changes").inputs().getJSONArray("prices");
    private final List<SimpleQuote> quotes = new ArrayList<>();
    private final List<YoYOptionletHelper> helpers = new ArrayList<>();
    private final ReferenceCheck check = new ReferenceCheck();
    private final YYUKRPI index;
    private final YoYInflationBlackCapFloorEngine engine;

    public PiecewiseYoYOptionletVolatilityTest() {
        new Settings().setEvaluationDate(TODAY.clone());
        final Date[] dates = {new Date(1, 5, 2007), new Date(13, 8, 2008), new Date(13, 8, 2009),
                new Date(13, 8, 2010), new Date(13, 8, 2012), new Date(13, 8, 2017)};
        final double[] rates = {0.025, 0.027, 0.029, 0.031, 0.034, 0.036};
        final YoYInflationTermStructure inflation = new InterpolatedYoYInflationCurve<>(Linear.class, TODAY, dates,
                rates, Frequency.Monthly, dayCounter);
        inflation.enableExtrapolation();
        index = new YYUKRPI(Frequency.Monthly, false, false, new Handle<>(inflation));
        for (Date d = new Date(1, 1, 2005); d.le(new Date(1, 7, 2007)); d = d.add(new Period(1, TimeUnit.Months))) {
            index.addFixing(d, 0.025, true);
        }
        engine = new YoYInflationBlackCapFloorEngine(index,
                new Handle<YoYOptionletVolatilitySurface>(new ConstantYoYOptionletVolatility(0.2, 0, calendar, BDC,
                        dayCounter, LAG, Frequency.Monthly, false)),
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.05, dayCounter, Compounding.Compounded,
                        Frequency.Annual)));
        for (int years = 1; years <= 5; ++years) {
            helpers.add(helper(years, prices.getDouble(years - 1)));
        }
    }

    private YoYOptionletHelper helper(final int years, final double price) {
        quotes.add(new SimpleQuote(price));
        return new YoYOptionletHelper(new Handle<Quote>(quotes.get(quotes.size() - 1)), 10000.0,
                InflationCapFloor.Type.Cap, LAG, dayCounter, calendar, 0, index, CPI.InterpolationType.Flat, 0.03,
                years, engine);
    }

    private PiecewiseYoYOptionletVolatility<Linear> curve(final List<YoYOptionletHelper> helpers) {
        return new PiecewiseYoYOptionletVolatility<>(Linear.class, 0, calendar, BDC, dayCounter, LAG,
                Frequency.Monthly, false, 0.0, 0.1, 0.19, helpers);
    }

    private void compare(final String what, final Object expected, final PiecewiseYoYOptionletVolatility<?> curve) {
        final JSONObject cpp = (JSONObject) expected;
        check.dates(what + ", dates", cpp.get("dates"), () -> Arrays.asList(curve.dates()));
        check.values(what + ", data", cpp.get("data"), curve::data);
        for (int i = 0; i < 7; ++i) {
            final Period tenor = new Period(6 + 9 * i, TimeUnit.Months);
            check.value(what + ", volatility over " + tenor, cpp.getJSONArray("volatilities").get(i),
                    () -> curve.volatility(tenor, 0.03, LAG, true));
        }
    }

    private void refused(final String name, final Runnable refused) {
        final JSONObject cpp = REFERENCE.getCase(name).expectedArray().getJSONObject(0);
        check.error(name, cpp.getString("throws"), refused);
        check.assertNoDifference();
    }

    @Test
    public void followsItsQuotesAndTheEvaluationDate() {
        final JSONArray steps = REFERENCE.getCase("changes").expectedArray();
        final PiecewiseYoYOptionletVolatility<Linear> curve = curve(helpers);
        compare("at first", steps.get(0), curve);
        quotes.get(2).setValue(prices.getDouble(2) * 1.004);
        compare("another quote", steps.get(1), curve);
        new Settings().setEvaluationDate(TODAY.add(1));
        compare("the next day", steps.get(2), curve);
        new Settings().setEvaluationDate(TODAY.clone());
        quotes.get(2).setValue(prices.getDouble(2));
        compare("back again", steps.get(3), curve);
        check.assertNoDifference();
    }

    @Test
    public void refusesAPriceItCannotReach() {
        quotes.get(2).setValue(prices.getDouble(2) * 1.5);
        refused("price too high", () -> curve(helpers).data());
    }

    @Test
    public void refusesTwoHelpersWithTheSameMaturity() {
        helpers.add(helper(2, 1.0));
        refused("same maturity", () -> curve(helpers).data());
    }

    @Test
    public void needsHelpers() {
        refused("no helpers", () -> curve(List.of()));
    }
}
