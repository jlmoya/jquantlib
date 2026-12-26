/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
*/

package org.jquantlib.testsuite.termstructures.yieldcurves;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.instruments.Futures;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FuturesRateHelper;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * {@link FuturesRateHelper} for every type of futures, with an end date, with none, and with one before the start, what
 * it refuses, and what it hears of its quotes. Expected values:
 * {@code migration-harness/cpp/probes/termstructures/yield/futures_rate_helper_probe.cpp}.
 */
public class FuturesRateHelperReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.ModifiedFollowing;

    private final ReferenceReader reference = ReferenceReader.load("termstructures/yield/futures_rate_helper");
    private final ReferenceCheck check = new ReferenceCheck();
    private final SimpleQuote price = new SimpleQuote(97.5);
    private final SimpleQuote convexity = new SimpleQuote(0.0004);
    private final Handle<Quote> p = new Handle<>(price);
    private final Handle<Quote> c = new Handle<>(convexity);
    private final DayCounter dc = new Actual360();
    private final Calendar calendar = new Target();
    private final IborIndex index = new Euribor(new Period(3, TimeUnit.Months));

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    private JSONObject expected(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private void describe(final String name, final Object cpp, final Supplier<FuturesRateHelper> make) {
        if (cpp instanceof String) {
            check.error(name, cpp, make::get);
            return;
        }
        final JSONObject numbers = (JSONObject) cpp;
        final FuturesRateHelper helper;
        try {
            helper = make.get();
        } catch (final LibraryException e) {
            check.same(name, "a helper", e::getMessage);
            return;
        }
        check.date(name + "/earliest", numbers.get("earliest"), helper::earliestDate);
        check.date(name + "/maturity", numbers.get("maturity"), helper::maturityDate);
        check.date(name + "/pillar", numbers.get("pillar"), helper::pillarDate);
        check.date(name + "/latest", numbers.get("latest"), helper::latestDate);
        check.date(name + "/latest relevant", numbers.get("latest relevant"), helper::latestRelevantDate);
        check.value(name + "/convexity", numbers.get("convexity"), helper::convexityAdjustment);
        check.value(name + "/quote", numbers.get("quote"), () -> helper.quote().currentLink().value());
        final FlatForward curve = new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed());
        curve.enableExtrapolation();
        helper.setTermStructure(curve);
        check.value(name + "/implied", numbers.get("implied"), helper::impliedQuote);
    }

    @Test
    public void everyTypeOfFutures() {
        final Map<String, Date> starts = new LinkedHashMap<>();
        starts.put("wednesday", new Date(16, Month.December, 2015));
        starts.put("friday", new Date(11, Month.December, 2015));
        starts.put("monday", new Date(7, Month.December, 2015));
        for (final Futures.Type type : Futures.Type.values()) {
            starts.forEach((startName, start) -> {
                final String name = type.name().toLowerCase() + ", " + startName + ", ";
                final Map<String, Date> ends = new LinkedHashMap<>();
                ends.put("three months", start.add(new Period(3, TimeUnit.Months)));
                if (type != Futures.Type.Custom) {
                    ends.put("no end", new Date());
                }
                ends.put("start", start.clone());
                ends.put("past", start.sub(7));
                ends.forEach((endName, end) -> {
                    final JSONObject cpp = expected(name + "to " + endName);
                    describe(name + endName + "/numbers", cpp.get("numbers"),
                            () -> new FuturesRateHelper(97.5, start, end, dc, 0.0004, type));
                    describe(name + endName + "/quotes", cpp.get("quotes"),
                            () -> new FuturesRateHelper(p, start, end, dc, c, type));
                });
                final JSONObject months = expected(name + "months");
                describe(name + "months/numbers", months.get("numbers"),
                        () -> new FuturesRateHelper(97.5, start, 3, calendar, FOLLOWING, true, dc, 0.0004, type));
                describe(name + "months/quotes", months.get("quotes"),
                        () -> new FuturesRateHelper(p, start, 3, calendar, FOLLOWING, true, dc, c, type));
                final JSONObject tenor = expected(name + "index");
                describe(name + "index/numbers", tenor.get("numbers"),
                        () -> new FuturesRateHelper(97.5, start, index, 0.0004, type));
                describe(name + "index/quotes", tenor.get("quotes"),
                        () -> new FuturesRateHelper(p, start, index, c, type));
            });
        }
        check.assertNoDifference();
    }

    @Test
    public void defaultArguments() {
        final Date start = new Date(16, Month.December, 2015);
        final Date end = new Date(18, Month.March, 2016);
        final Date monday = new Date(7, Month.December, 2015);
        final JSONObject cpp = expected("defaults");
        describe("months", cpp.get("months"), () -> new FuturesRateHelper(p, start, 3, calendar, FOLLOWING, true, dc));
        describe("months, number", cpp.get("months"),
                () -> new FuturesRateHelper(97.5, start, 3, calendar, FOLLOWING, true, dc));
        describe("end", cpp.get("end"), () -> new FuturesRateHelper(p, start, end, dc));
        describe("end, number", cpp.get("end"), () -> new FuturesRateHelper(97.5, start, end, dc));
        describe("end, convexity", cpp.get("end, convexity"), () -> new FuturesRateHelper(p, start, end, dc, c));
        describe("end, convexity, number", cpp.get("end, convexity"),
                () -> new FuturesRateHelper(97.5, start, end, dc, 0.0004));
        describe("index", cpp.get("index"), () -> new FuturesRateHelper(p, start, index));
        describe("index, number", cpp.get("index"), () -> new FuturesRateHelper(97.5, start, index));
        describe("months, monday", cpp.get("months, monday"),
                () -> new FuturesRateHelper(p, monday, 3, calendar, FOLLOWING, true, dc));
        describe("end, monday", cpp.get("end, monday"), () -> new FuturesRateHelper(p, monday, end, dc));
        describe("index, monday", cpp.get("index, monday"), () -> new FuturesRateHelper(p, monday, index));
        describe("no date", cpp.get("no date"), () -> new FuturesRateHelper(p, new Date(), index));
        check.assertNoDifference();
    }

    @Test
    public void quotesAreObserved() {
        final FuturesRateHelper helper = new FuturesRateHelper(p, new Date(16, Month.December, 2015),
                new Date(18, Month.March, 2016), dc, c, Futures.Type.Custom);
        final AtomicBoolean up = new AtomicBoolean();
        final Observer flag = () -> up.set(true);
        helper.addObserver(flag);
        final JSONObject cpp = expected("notifications");
        check.error("no curve", cpp.get("no curve"), helper::impliedQuote);
        convexity.setValue(0.0005);
        check.same("convexity", cpp.get("convexity"), () -> up.getAndSet(false));
        check.value("new convexity", cpp.get("new convexity"), helper::convexityAdjustment);
        price.setValue(97.6);
        check.same("price", cpp.get("price"), up::get);
        check.assertNoDifference();
    }
}
