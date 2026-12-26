/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import static org.junit.Assert.assertEquals;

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
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Corra;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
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
import org.jquantlib.termstructures.yieldcurves.OvernightIndexFutureRateHelper;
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
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The dates of the rate helpers for all evaluation dates of five months and of another year, holidays included, and what
 * the helpers refuse. References: {@code rate_helper_dates_probe.cpp} and {@code rate_helper_year_dates_probe.cpp} in
 * {@code migration-harness/cpp/probes/termstructures/yield}.
 */
public class RateHelperDatesTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/yield/rate_helper_dates");
    private static final ReferenceReader YEAR = ReferenceReader.load("termstructures/yield/rate_helper_year_dates");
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
    public void depositAndFraHelpers() {
        helper("deposit, euribor", () -> new DepositRateHelper(quote, euribor6));
        helper("deposit, libor", () -> new DepositRateHelper(quote, libor));
        helper("fra, euribor", () -> new FraRateHelper(quote, months(3), euribor6));
        helper("fra, libor, two dates", () -> new FraRateHelper(quote, months(1), libor, Pillar.Choice.MaturityDate,
                new Date(), false));
        helper("fra, imm", () -> new FraRateHelper(quote, 1, 2, euribor3, Pillar.Choice.LastRelevantDate, new Date(),
                true));
        check.assertNoDifference();
    }

    @Test
    public void overnightIndexedSwapHelpers() {
        helper("ois, estr", () -> new OISRateHelper(2, years(1), quote, new Estr(curve)));
        helper("ois, sofr, payment lag", () -> new OISRateHelper(2, years(1), quote, new Sofr(curve),
                new Handle<YieldTermStructure>(), false, 2, BusinessDayConvention.Following, Frequency.Annual,
                new Calendar(), new Period(0, TimeUnit.Days), new Handle<Quote>(), Pillar.Choice.LastRelevantDate,
                new Date(), RateAveraging.Type.Compound));
        check.assertNoDifference();
    }

    @Test
    public void multipleResetsSwapHelper() {
        helper("multiple resets", () -> new MultipleResetsSwapRateHelper(2, years(2), quote, euribor3, 2));
        check.assertNoDifference();
    }

    @Test
    public void bmaAndFxSwapHelpers() {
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

    private void year(final String name, final Supplier<RateHelper> helper) {
        final JSONArray rows = ((JSONObject) YEAR.getCase("dates/" + name).expectedRaw()).getJSONArray("rows");
        assertEquals(365, rows.length());
        for (int i = 0; i < rows.length(); ++i) {
            final String row = rows.getString(i);
            final long today = Long.parseLong(row.substring(0, row.indexOf(' ')));
            new Settings().setEvaluationDate(new Date(today));
            check.same(name, row, () -> {
                final RateHelper h = helper.get();
                return today + " " + h.earliestDate().serialNumber() + " " + h.maturityDate().serialNumber() + " "
                        + h.latestRelevantDate().serialNumber() + " " + h.pillarDate().serialNumber() + " "
                        + h.latestDate().serialNumber();
            });
        }
    }

    private RateHelper bma(final Calendar calendar, final IborIndex libor) {
        return new BMASwapRateHelper(quote, years(5), 3, calendar, months(3), BusinessDayConvention.Following,
                new Actual360(), new BMAIndex(), libor);
    }

    private static Calendar bmaAndLibor() {
        return new JointCalendar(new BMAIndex().fixingCalendar(), new USDLibor(months(3)).fixingCalendar());
    }

    private RateHelper ois(final int settlementDays, final Period tenor, final OvernightIndex index, final int lag) {
        return new OISRateHelper(settlementDays, tenor, quote, index, new Handle<YieldTermStructure>(), true, lag,
                BusinessDayConvention.Following, Frequency.Annual, new Calendar(), new Period(0, TimeUnit.Days),
                new Handle<Quote>(), Pillar.Choice.LastRelevantDate, new Date(), RateAveraging.Type.Compound);
    }

    private RateHelper resets(final IborIndex index, final Period tenor, final int n) {
        return new MultipleResetsSwapRateHelper(2, tenor, quote, index, n);
    }

    @Test
    public void depositAndFraHelpersInAYear() {
        final IborIndex dollar = new USDLibor(months(3));
        year("deposit/Euribor3M", () -> new DepositRateHelper(quote, new Euribor3M()));
        year("deposit/USDLibor3M", () -> new DepositRateHelper(quote, dollar));
        year("deposit/Sofr", () -> new DepositRateHelper(quote, new Sofr()));
        year("fra/USDLibor3M", () -> new FraRateHelper(quote, 3, dollar));
        year("fra/USDLibor3M/par", () -> new FraRateHelper(quote, months(3), dollar, Pillar.Choice.LastRelevantDate,
                new Date(), false));
        year("fra/imm", () -> new FraRateHelper(quote, 1, 2, new Euribor3M(), Pillar.Choice.LastRelevantDate,
                new Date(), true));
        check.assertNoDifference();
    }

    @Test
    public void bmaHelpersInAYear() {
        year("bma/joint", () -> bma(bmaAndLibor(), new USDLibor(months(3))));
        year("bma/US", () -> bma(settlement, new USDLibor(months(3))));
        check.assertNoDifference();
    }

    @Test
    public void vanillaSwapHelpersInAYear() {
        final Handle<Quote> rate = new Handle<>(new SimpleQuote(0.03));
        year("swap/Euribor6M", () -> new SwapRateHelper(rate, years(5), target, Frequency.Annual,
                BusinessDayConvention.Unadjusted, new Actual360(), new Euribor6M()));
        year("swap/Euribor6M/2d", () -> new SwapRateHelper(rate, years(5), target, Frequency.Annual,
                BusinessDayConvention.Unadjusted, new Actual360(), new Euribor6M(), new Handle<Quote>(),
                new Period(0, TimeUnit.Days), new Handle<YieldTermStructure>(), 2, Pillar.Choice.LastRelevantDate,
                new Date(), false, null, null, null));
        check.assertNoDifference();
    }

    @Test
    public void overnightIndexedSwapHelpersInAYear() {
        year("ois/Estr", () -> ois(2, years(1), new Estr(), 0));
        year("ois/Sofr", () -> ois(2, years(2), new Sofr(), 2));
        year("ois/Sonia", () -> ois(Constants.NULL_NATURAL, months(6), new Sonia(), 0));
        year("ois/Corra", () -> ois(Constants.NULL_NATURAL, months(3), new Corra(), 1));
        check.assertNoDifference();
    }

    @Test
    public void multipleResetsSwapHelpersInAYear() {
        year("multiple_resets/Euribor3M/2Y", () -> resets(new Euribor3M(), years(2), 2));
        year("multiple_resets/Euribor3M/5Y", () -> resets(new Euribor3M(), years(5), 4));
        year("multiple_resets/USDLibor1M/1Y", () -> resets(new USDLibor(months(1)), years(1), 3));
        check.assertNoDifference();
    }

    @Test
    public void withAndWithoutACurve() {
        new Settings().setEvaluationDate(new Date(16, 9, 2015));
        final YieldTermStructure flat = new FlatForward(new Date(16, 9, 2015), 0.03, new Actual365Fixed());
        curveOrNot("deposit", new DepositRateHelper(quote, new Euribor3M()), flat);
        curveOrNot("fra", new FraRateHelper(quote, 3, new Euribor3M()), flat);
        curveOrNot("bma", bma(bmaAndLibor(), new USDLibor(months(3))), flat);
        curveOrNot("bma with a Libor curve", bma(bmaAndLibor(), new USDLibor(months(3), new Handle<>(flat))), flat);
        curveOrNot("ois", ois(2, years(1), new Estr(), 0), flat);
        curveOrNot("multiple resets", resets(new Euribor3M(), years(2), 2), flat);
        check.assertNoDifference();
    }

    private void curveOrNot(final String name, final RateHelper helper, final YieldTermStructure curve) {
        check.same(name + " without a curve", error(name + " without a curve"), () -> message(helper));
        helper.setTermStructure(curve);
        check.same(name + " on a curve", error(name + " on a curve"), () -> message(helper));
    }

    private static Object error(final String name) {
        return YEAR.getCase("error/" + name).expectedRaw();
    }

    private static String message(final RateHelper helper) {
        try {
            helper.impliedQuote();
        } catch (final LibraryException e) {
            return e.getMessage();
        }
        return "no error";
    }

    @Test
    public void refused() {
        final Date today = new Date(16, 9, 2015);
        final Date start = new Date(16, 12, 2015);
        final Date end = new Date(16, 3, 2016);
        new Settings().setEvaluationDate(today.clone());
        refusedFuture("overnight future: pillar too early", start, end, start.sub(1));
        refusedFuture("overnight future: pillar too late", start, end, end.add(1));
        refusedOis("ois: pillar too early", today);
        refusedOis("ois: pillar too late", today.add(years(2)));
        check.error("multiple resets: odd number", error("multiple resets: odd number"),
                () -> resets(new Euribor3M(), months(9), 2));
        check.assertNoDifference();
    }

    private void refusedFuture(final String name, final Date start, final Date end, final Date pillar) {
        check.error(name, error(name), () -> new OvernightIndexFutureRateHelper(quote, start, end, new Estr(),
                new Handle<Quote>(), RateAveraging.Type.Compound, Pillar.Choice.CustomDate, pillar));
    }

    private void refusedOis(final String name, final Date pillar) {
        check.error(name, error(name), () -> new OISRateHelper(2, years(1), quote, new Estr(),
                new Handle<YieldTermStructure>(), false, 0, BusinessDayConvention.Following, Frequency.Annual,
                new Calendar(), new Period(0, TimeUnit.Days), new Handle<Quote>(), Pillar.Choice.CustomDate, pillar,
                RateAveraging.Type.Compound));
    }
}
