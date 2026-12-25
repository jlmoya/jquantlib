/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.TermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.optionlet.SpreadedOptionletVolatility;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.volatilities.swaption.SpreadedSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardSpreadedTermStructure;
import org.jquantlib.termstructures.yieldcurves.ImpliedTermStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * A term structure built on a date has no settlement days; one that builds on another has those of the other. Reference:
 * {@code migration-harness/cpp/probes/termstructures/settlement_days_probe.cpp}.
 */
public class SettlementDaysTest {

    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Date later = new Date(15, Month.July, 2025);
    private final ReferenceCheck check = new ReferenceCheck();

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchCpp() {
        final ReferenceReader reference = ReferenceReader.load("termstructures/settlement_days");
        final Date today = new Date(12, Month.January, 2024);
        new Settings().setEvaluationDate(today);
        final Calendar cal = new Target();
        final DayCounter dc = new Actual365Fixed();
        final Handle<Quote> spread = new Handle<Quote>(new SimpleQuote(0.01));

        for (final String name : reference.caseNames()) {
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final boolean onDate = name.equals("reference_date");
            final int days = name.endsWith("2") ? 2 : 0;

            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                    onDate ? new FlatForward(today, 0.03, dc) : new FlatForward(days, cal, 0.03, dc));
            curve(name, "flat_forward", cpp, curve::currentLink);
            curve(name, "zero_spreaded", cpp, () -> new ZeroSpreadedTermStructure(curve, spread));
            curve(name, "forward_spreaded", cpp, () -> new ForwardSpreadedTermStructure(curve, spread));
            curve(name, "implied", cpp, () -> new ImpliedTermStructure<>(curve, new Date(15, Month.March, 2024)));

            final Handle<OptionletVolatilityStructure> caplets = new Handle<OptionletVolatilityStructure>(
                    onDate ? new ConstantOptionletVolatility(today, cal, FOLLOWING, 0.2, dc)
                            : new ConstantOptionletVolatility(days, cal, FOLLOWING, 0.2, dc));
            optionlet(name, "constant_optionlet", cpp, caplets::currentLink);
            optionlet(name, "spreaded_optionlet", cpp, () -> new SpreadedOptionletVolatility(caplets, spread));

            final Handle<SwaptionVolatilityStructure> swaptions = new Handle<SwaptionVolatilityStructure>(
                    onDate ? new ConstantSwaptionVolatility(today, cal, FOLLOWING, 0.2, dc)
                            : new ConstantSwaptionVolatility(days, cal, FOLLOWING, 0.2, dc));
            swaption(name, "constant_swaption", cpp, swaptions::currentLink);
            swaption(name, "spreaded_swaption", cpp, () -> new SpreadedSwaptionVolatility(swaptions, spread));
        }
        check.assertNoDifference();
    }

    private void curve(final String name, final String kind, final JSONObject cpp,
            final Supplier<YieldTermStructure> curve) {
        days(name + " " + kind, cpp.getJSONObject(kind), curve::get);
        check.value(name + " " + kind + " discount", cpp.getJSONObject(kind).get("value"),
                () -> curve.get().discount(later));
    }

    private void optionlet(final String name, final String kind, final JSONObject cpp,
            final Supplier<OptionletVolatilityStructure> volatility) {
        days(name + " " + kind, cpp.getJSONObject(kind), volatility::get);
        check.value(name + " " + kind + " volatility", cpp.getJSONObject(kind).get("value"),
                () -> volatility.get().volatility(later, 0.03));
    }

    private void swaption(final String name, final String kind, final JSONObject cpp,
            final Supplier<SwaptionVolatilityStructure> volatility) {
        days(name + " " + kind, cpp.getJSONObject(kind), volatility::get);
        check.value(name + " " + kind + " volatility", cpp.getJSONObject(kind).get("value"),
                () -> volatility.get().volatility(later, new Period(5, TimeUnit.Years), 0.03));
    }

    private void days(final String what, final JSONObject cpp, final Supplier<TermStructure> structure) {
        final Object days = cpp.get("settlement_days");
        if (days instanceof String) {
            check.error(what + " settlement days", days, () -> structure.get().settlementDays());
        } else {
            check.same(what + " settlement days", days, () -> structure.get().settlementDays());
        }
        check.date(what + " reference date", cpp.get("reference_date"), () -> structure.get().referenceDate());
    }
}
