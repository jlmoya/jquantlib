/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Pillar;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.yieldcurves.BMASwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.FxSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.MultipleResetsSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The dates of the rate helpers for all evaluation dates of five months, holidays included. Reference:
 * {@code migration-harness/cpp/probes/termstructures/yield/rate_helper_dates_probe.cpp}.
 */
public class RateHelperDatesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/yield/rate_helper_dates");
    private static final Date FIRST = new Date(1, 12, 2026);
    private static final Date LAST = new Date(30, 4, 2027);

    private final ReferenceCheck check = new ReferenceCheck();
    private final Handle<Quote> quote = new Handle<>(new SimpleQuote(0.02));
    private final Handle<YieldTermStructure> curve = new Handle<>(new FlatForward(FIRST, 0.02, new Actual365Fixed()));
    private final IborIndex euribor6 = new Euribor6M(curve);
    private final IborIndex euribor3 = new Euribor3M(curve);
    private final IborIndex libor = new USDLibor(months(3), curve);
    private final Calendar target = new Target();
    private final Calendar settlement = new UnitedStates(UnitedStates.Market.SETTLEMENT);

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private void rows(final String name, final Supplier<String> dates) {
        final JSONArray cpp = (JSONArray) REFERENCE.getCase(name).expectedRaw();
        final List<String> rows = new ArrayList<>();
        for (Date d = FIRST.clone(); d.le(LAST); d = d.add(1)) {
            new Settings().setEvaluationDate(d.clone());
            String row;
            try {
                row = d.serialNumber() + " " + dates.get();
            } catch (final LibraryException e) {
                row = e.getMessage();
            }
            rows.add(row);
        }
        for (int i = 0; i < cpp.length(); ++i) {
            final String row = rows.get(i);
            check.same(name, cpp.get(i), () -> row);
        }
    }

    private void helper(final String name, final Supplier<RateHelper> helper) {
        rows(name, () -> {
            final RateHelper h = helper.get();
            return h.earliestDate().serialNumber() + " " + h.maturityDate().serialNumber() + " "
                    + h.latestRelevantDate().serialNumber() + " " + h.pillarDate().serialNumber() + " "
                    + h.latestDate().serialNumber();
        });
    }

    @Test
    public void rateHelpers() {
        helper("deposit, euribor", () -> new DepositRateHelper(quote, euribor6));
        helper("deposit, libor", () -> new DepositRateHelper(quote, libor));
        helper("fra, euribor", () -> new FraRateHelper(quote, months(3), euribor6));
        helper("fra, libor, two dates", () -> new FraRateHelper(quote, months(1), libor, Pillar.Choice.MaturityDate,
                new Date(), false));
        helper("fra, imm", () -> new FraRateHelper(quote, 1, 2, euribor3, Pillar.Choice.LastRelevantDate, new Date(),
                true));
        helper("ois, estr", () -> new OISRateHelper(2, years(1), quote, new Estr(curve)));
        helper("ois, sofr, payment lag", () -> new OISRateHelper(2, years(1), quote, new Sofr(curve),
                new Handle<YieldTermStructure>(), false, 2, BusinessDayConvention.Following, Frequency.Annual,
                new Calendar(), new Period(0, TimeUnit.Days), new Handle<Quote>(), Pillar.Choice.LastRelevantDate,
                new Date(), RateAveraging.Type.Compound));
        helper("multiple resets", () -> new MultipleResetsSwapRateHelper(2, years(2), quote, euribor3, 2));
        helper("bma", () -> new BMASwapRateHelper(quote, years(2), 1, settlement, months(3),
                BusinessDayConvention.Following, new Actual365Fixed(), new BMAIndex(curve), libor));
        helper("fx swap", () -> new FxSwapRateHelper(quote, quote, months(1), 2, target,
                BusinessDayConvention.ModifiedFollowing, true, true, curve));
        helper("fx swap, trading calendar", () -> new FxSwapRateHelper(quote, quote, months(1), 2, target,
                BusinessDayConvention.ModifiedFollowing, true, true, curve, settlement));
        check.assertNoDifference();
    }

    @Test
    public void cdsHelpers() {
        cds(DateGeneration.Rule.CDS2015);
        cds(DateGeneration.Rule.CDS);
        cds(DateGeneration.Rule.TwentiethIMM);
        cds(DateGeneration.Rule.Backward);
        check.assertNoDifference();
    }

    private void cds(final DateGeneration.Rule rule) {
        final int number = List.of(DateGeneration.Rule.Backward, DateGeneration.Rule.Forward, DateGeneration.Rule.Zero,
                DateGeneration.Rule.ThirdWednesday, DateGeneration.Rule.ThirdWednesdayInclusive,
                DateGeneration.Rule.Twentieth, DateGeneration.Rule.TwentiethIMM, DateGeneration.Rule.OldCDS,
                DateGeneration.Rule.CDS, DateGeneration.Rule.CDS2015).indexOf(rule);
        rows("cds, rule " + number, () -> {
            final SpreadCdsHelper h = new SpreadCdsHelper(0.02, years(1), 1, target, Frequency.Quarterly,
                    BusinessDayConvention.Following, rule, new Actual360(), 0.4, curve);
            return h.earliestDate().serialNumber() + " " + h.latestDate().serialNumber();
        });
    }

    @Test
    public void refusedPillars() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("refused").expectedRaw();
        new Settings().setEvaluationDate(new Date(16, 9, 2015));
        refused(cpp, "early", new Date(17, 9, 2015));
        refused(cpp, "late", new Date(21, 9, 2030));
        check.assertNoDifference();
    }

    private void refused(final JSONObject cpp, final String when, final Date date) {
        final Period now = new Period(0, TimeUnit.Days);
        check.error("fra, " + when, cpp.get("fra, " + when), () -> new FraRateHelper(quote, months(3), euribor6,
                Pillar.Choice.CustomDate, date, true));
        check.error("swap, " + when, cpp.get("swap, " + when), () -> new SwapRateHelper(quote, years(5), target,
                Frequency.Annual, BusinessDayConvention.Unadjusted, new Actual360(), euribor6, new Handle<Quote>(),
                now, new Handle<YieldTermStructure>(), null, Pillar.Choice.CustomDate, date, false, null, null,
                null));
        check.error("ois, " + when, cpp.get("ois, " + when), () -> new OISRateHelper(2, years(5), quote, new Estr(),
                new Handle<YieldTermStructure>(), false, 0, BusinessDayConvention.Following, Frequency.Annual,
                new Calendar(), now, new Handle<Quote>(), Pillar.Choice.CustomDate, date,
                RateAveraging.Type.Compound));
    }
}
