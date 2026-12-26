/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import java.util.function.IntFunction;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolCurve;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper1;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper2;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionlet;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionletAdapter;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/** Optionlets stripped from caps, and given ones, against C++. */
public class CapStrippingReferenceTest {

    private static final ReferenceReader STRIPPED = ReferenceReader.load("python/ts_capstripping");
    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final DayCounter dc = new Actual365Fixed();
    private final Calendar calendar = new Target();
    private final ReferenceCheck check = new ReferenceCheck();

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedDate);
    }

    /** The curve is steep and starts below the lowest strike, so that a first caplet that is left out would show. */
    private final class CapMarket {
        private final double[] strikes = { 0.02, 0.035, 0.05 };
        private final Matrix vols = matrix(4, (i, j) -> 0.24 - 0.012 * j);
        private final Matrix normalVols = matrix(4, (i, j) -> 0.0085 + 0.0002 * i - 0.0003 * j);
        private final List<Period> tenors = tenors(1, 2, 3, 5);
        private final List<Period> atmTenors = tenors(1, 2, 3);
        private final double[] atmVols = { 0.235, 0.225, 0.215 };
        private final IborIndex index;
        private final OvernightIndex overnight;

        private CapMarket() {
            final Date today = new Date(15, Month.January, 2024);
            new Settings().setEvaluationDate(today);
            final Date[] dates = { today, today.add(months(3)), today.add(months(6)), today.add(years(1)),
                today.add(years(2)), today.add(years(3)), today.add(years(10)) };
            final double[] zeros = { 0.01, 0.01, 0.015, 0.022, 0.03, 0.035, 0.04 };
            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                    new InterpolatedZeroCurve<Linear>(Linear.class, dates, zeros, dc));
            index = new Euribor(months(3), curve);
            overnight = new Sofr(curve);
            // the first day is a holiday in New York
            overnight.addFixing(new Date(12, Month.January, 2024), 0.0102, true);
        }

        private Matrix matrix(final int rows, final DoubleBinaryOperator value) {
            final Matrix result = new Matrix(rows, 3);
            for (int i = 0; i < rows; i++) {
                for (int j = 0; j < 3; j++) {
                    result.set(i, j, value.applyAsDouble(i, j));
                }
            }
            return result;
        }

        private CapFloorTermVolSurface surface(final int days, final List<Period> t, final Matrix m) {
            return new CapFloorTermVolSurface(days, calendar, MODIFIED, t, strikes, m, dc);
        }

        private Handle<CapFloorTermVolCurve> curve(final int days, final List<Period> t, final double... v) {
            return new Handle<>(new CapFloorTermVolCurve(days, calendar, MODIFIED, t, v, dc));
        }

        private OptionletStripper1 stripper(final CapFloorTermVolSurface surface, final IborIndex i,
                final VolatilityType type, final double shift, final Period frequency, final int lag,
                final boolean dontThrow) {
            return new OptionletStripper1(surface, i, Constants.NULL_REAL, 1.0e-6, 100,
                    new Handle<YieldTermStructure>(), type, shift, dontThrow, frequency, lag);
        }

        /** The caps of the Ibor index, paid without lag. */
        private OptionletStripper1 lognormal(final int days, final Matrix m) {
            return new OptionletStripper1(surface(days, tenors, m), index);
        }

        private OptionletStripper1 overnightLognormal(final int days) {
            return stripper(surface(days, tenors, vols), overnight, VolatilityType.ShiftedLognormal, 0.0, months(3),
                    0, false);
        }
    }

    private void stripped(final String what, final OptionletStripper1 first,
            final Handle<CapFloorTermVolCurve> atmCurve) {
        stripped(what, first, atmCurve, Tolerance.TIGHT_REL);
    }

    private void stripped(final String what, final OptionletStripper1 first,
            final Handle<CapFloorTermVolCurve> atmCurve, final double volTolerance) {
        final JSONObject cpp = (JSONObject) STRIPPED.getCase(what).expectedRaw();
        check.same(what + " tenors", cpp.get("tenors").toString(),
                () -> new JSONArray(first.optionletFixingTenors().stream().map(Period::toString).toList()).toString());
        check.dates(what + " fixing dates", serials(cpp, "fixing_dates"), first::optionletFixingDates);
        check.values(what + " fixing times", cpp.get("fixing_times"), () -> array(first.optionletFixingTimes()));
        check.dates(what + " payment dates", serials(cpp, "payment_dates"), first::optionletPaymentDates);
        check.values(what + " accrual periods", cpp.get("accrual_periods"),
                () -> array(first.optionletAccrualPeriods()));
        check.value(what + " switch strike", cpp.get("switch_strike"), first::switchStrike);
        check.values(what + " atm rates", cpp.get("atm_optionlet_rates"), () -> array(first.atmOptionletRates()));
        rows(what + " cap prices", cpp, "cap_floor_prices", i -> row(first.capFloorPrices(), i));
        rows(what + " optionlet prices", cpp, "optionlet_prices", i -> row(first.optionletPrices(), i));
        rows(what + " volatilities", cpp, "optionlet_volatilities", volTolerance,
                i -> array(first.optionletVolatilities(i)));

        final OptionletStripper2 second = new OptionletStripper2(first, atmCurve);
        check.same(what + " payment lag 2", cpp.get("stripper2_payment_lag"), second::paymentLag);
        check.values(what + " atm strikes", cpp.get("atm_cap_floor_strikes"),
                () -> array(second.atmCapFloorStrikes()));
        check.values(what + " atm prices", cpp.get("atm_cap_floor_prices"), () -> array(second.atmCapFloorPrices()));
        check.values(what + " spreads", cpp.get("spreads_vol"), volTolerance, () -> array(second.spreadsVol()));
        rows(what + " strikes 2", cpp, "stripper2_strikes", i -> array(second.optionletStrikes(i)));
        rows(what + " volatilities 2", cpp, "stripper2_volatilities", volTolerance,
                i -> array(second.optionletVolatilities(i)));
    }

    @Test
    public void stripsTheCapsOfCpp() {
        final CapMarket m = new CapMarket();
        final VolatilityType black = VolatilityType.ShiftedLognormal;
        final VolatilityType normal = VolatilityType.Normal;
        for (final int days : new int[] { 0, 2 }) {
            final CapFloorTermVolSurface vols = m.surface(days, m.tenors, m.vols);
            final CapFloorTermVolSurface normalVols = m.surface(days, m.tenors, m.normalVols);
            final Handle<CapFloorTermVolCurve> atm = m.curve(days, m.atmTenors, m.atmVols);
            final Handle<CapFloorTermVolCurve> normalAtm = m.curve(days, m.atmTenors, 0.0080, 0.0083, 0.0091);
            // The first overnight optionlet has no value at the two higher strikes, so that its volatility is zero
            // there and the spread of 3Y has to be positive.
            final Handle<CapFloorTermVolCurve> overnightAtm = m.curve(days, m.atmTenors, 0.235, 0.232, 0.229);
            stripped("lognormal_" + days, m.lognormal(days, m.vols), atm);
            stripped("shifted_" + days, m.stripper(vols, m.index, black, 0.01, null, 0, false), atm);
            stripped("normal_" + days, m.stripper(normalVols, m.index, normal, 0.0, null, 0, false), normalAtm);
            stripped("lognormal, paid 3 days later_" + days,
                    m.stripper(vols, m.index, black, 0.0, null, 3, false), atm);
            stripped("overnight lognormal_" + days, m.overnightLognormal(days), overnightAtm);
            stripped("overnight shifted, paid 2 days later_" + days,
                    m.stripper(vols, m.overnight, black, 0.01, months(6), 2, false), overnightAtm);
            stripped("overnight normal, paid 2 days later_" + days,
                    m.stripper(normalVols, m.overnight, normal, 0.0, months(3), 2, false), normalAtm);
            // four months hold one Ibor coupon besides the first one, which fixes before the first optionlet
            stripped("front stub_" + days, m.lognormal(days, m.vols),
                    m.curve(days, List.of(months(4), years(1), months(18)), 0.22, 0.23, 0.225));
        }
        check.assertNoDifference();
    }

    @Test
    public void capsThatCannotBeStripped() {
        final CapMarket m = new CapMarket();
        final VolatilityType black = VolatilityType.ShiftedLognormal;
        final Matrix two = m.matrix(2, (i, j) -> 0.2);
        refused("no optionlet", m.lognormal(0, m.vols), m.curve(0, List.of(months(3), years(1)), 0.2, 0.2));
        refused("one optionlet",
                m.stripper(m.surface(0, List.of(months(6), months(8)), two), m.index, black, 0.0, null, 0, false),
                m.curve(0, List.of(months(4), months(6)), 0.2, 0.2));
        refused("overnight cap longer than the surface", m.overnightLognormal(0),
                m.curve(0, tenors(1, 7), 0.2, 0.2));
        refused("Ibor cap longer than the surface", m.lognormal(0, m.vols), m.curve(0, tenors(1, 7), 0.2, 0.2));
        refused("too high", m.lognormal(0, m.vols), m.curve(0, tenors(1, 2), 0.24, 0.45));
        refused("too low", m.lognormal(0, m.matrix(4, (i, j) -> 0.10 + 0.08 * i)),
                m.curve(0, tenors(1, 3), 0.1, 0.01));
        refused("zero volatility at the strike", m.overnightLognormal(0), m.curve(0, m.atmTenors, m.atmVols));
        refused("negative",
                m.stripper(m.surface(0, m.tenors, m.matrix(4, (i, j) -> 0.10 + 0.22 * j)), m.index, black, 0.0, null,
                        0, true),
                m.curve(0, List.of(months(4), years(1)), 0.1, 0.1));
        refused("overnight, surface too short", () -> m.stripper(
                m.surface(0, List.of(months(3), months(5)), two), m.overnight, black, 0.0, months(6), 0, false));
        refused("overnight, one period", () -> m.stripper(m.surface(0, List.of(months(3), months(6)), two),
                m.overnight, black, 0.0, months(6), 0, false).optionletFixingDates());
        check.assertNoDifference();
    }

    private void refused(final String what, final OptionletStripper1 first,
            final Handle<CapFloorTermVolCurve> atmCurve) {
        refused(what, () -> new OptionletStripper2(first, atmCurve).spreadsVol());
    }

    /** The message is null where C++ has no error. */
    private void refused(final String what, final Runnable f) {
        final Object cpp = ((JSONObject) STRIPPED.getCase("messages").expectedRaw()).get(what);
        if (cpp == JSONObject.NULL) {
            check.same(what, "no error", () -> {
                f.run();
                return "no error";
            });
        } else {
            check.error(what, cpp, f);
        }
    }

    /** C++ writes the serial numbers as real numbers. */
    private static JSONArray serials(final JSONObject cpp, final String key) {
        final JSONArray result = new JSONArray();
        cpp.getJSONArray(key).forEach(serial -> result.put(((Number) serial).longValue()));
        return result;
    }

    @Test
    public void needsTheSettlementDaysOfTheSurface() {
        final ReferenceReader reference = ReferenceReader.load("python/ts_strippersettlement");
        final Date today = new Date(15, Month.January, 2024);
        new Settings().setEvaluationDate(today);
        final IborIndex index = new Euribor(months(3),
                new Handle<YieldTermStructure>(new FlatForward(today, 0.03, dc)));
        final double[] strikes = { 0.02, 0.04, 0.06 };
        final Matrix vols = new Matrix(4, 3).fill(0.18);
        final double[] atmVols = { 0.18, 0.18, 0.18 };

        for (final String name : reference.caseNames()) {
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final boolean fixedDate = name.equals("reference_date");
            final int days = name.endsWith("2") ? 2 : 0;
            final OptionletStripper1 first = new OptionletStripper1(fixedDate
                    ? new CapFloorTermVolSurface(today, calendar, MODIFIED, tenors(1, 2, 3, 5), strikes, vols, dc)
                    : surface(days, strikes, vols), index);
            final Handle<CapFloorTermVolCurve> atm = fixedDate ? new Handle<>(new CapFloorTermVolCurve(today, calendar,
                    MODIFIED, tenors(1, 2, 3), atmVols, dc)) : atmCurve(days, atmVols);
            final OptionletStripper2 second = new OptionletStripper2(first, atm);
            outcome(name + " days of 1", cpp.get("stripper1_settlement_days"), first::settlementDays);
            outcome(name + " adapter", cpp.get("adapter"), () -> ok(new StrippedOptionletAdapter(first)));
            check.same(name + " construction of 2", cpp.get("stripper2_construction"), () -> ok(second));
            outcome(name + " days of 2", cpp.get("stripper2_settlement_days"), second::settlementDays);
            outcome(name + " calculation of 2", cpp.get("stripper2_calculation"),
                    () -> ok(second.atmCapFloorStrikes()));
        }
        check.assertNoDifference();
    }

    /** The evaluation date is a Friday: two settlement days cross the weekend. */
    @Test
    public void givenOptionletsMeasureTimeFromTheSettlementDate() {
        final ReferenceReader reference = ReferenceReader.load("python/ts_strippedoptionlet");
        final Date today = new Date(12, Month.January, 2024);
        new Settings().setEvaluationDate(today);
        final List<Date> dates = List.of(new Date(13, Month.January, 2025), new Date(12, Month.January, 2026),
                new Date(12, Month.January, 2027));
        for (final int days : new int[] { 0, 2 }) {
            final String what = "settlement_days_" + days;
            final JSONObject cpp = (JSONObject) reference.getCase(what).expectedRaw();
            final StrippedOptionlet stripped = stripped(days, dates);
            final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(stripped);
            check.values(what + " fixing times", cpp.get("fixing_times"),
                    () -> array(stripped.optionletFixingTimes()));
            check.date(what + " reference date", cpp.get("reference_date"), adapter::referenceDate);
            for (final Object item : cpp.getJSONArray("volatility")) {
                final JSONArray query = (JSONArray) item;
                check.value(what + " volatility " + query, query.get(2),
                        () -> adapter.volatility(new Date(query.getLong(0)), query.getDouble(1)));
            }
        }
        check.error("first date today", reference.getCase("first_date_today").expectedRaw(),
                () -> stripped(0, List.of(today, dates.get(1))));
        check.assertNoDifference();
    }

    private StrippedOptionlet stripped(final int days, final List<Date> dates) {
        final List<List<Handle<? extends Quote>>> vols = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            final List<Handle<? extends Quote>> row = new ArrayList<>();
            for (int j = 0; j < 3; j++) {
                row.add(new Handle<Quote>(new SimpleQuote(0.22 - 0.02 * i - 0.02 * j)));
            }
            vols.add(row);
        }
        return StrippedOptionlet.ofUniformStrikes(days, calendar, MODIFIED, new Euribor3M(), dates,
                List.of(0.02, 0.04, 0.06), vols, dc);
    }

    private CapFloorTermVolSurface surface(final int days, final double[] strikes, final Matrix vols) {
        return new CapFloorTermVolSurface(days, calendar, MODIFIED, tenors(1, 2, 3, 5), strikes, vols, dc);
    }

    private Handle<CapFloorTermVolCurve> atmCurve(final int days, final double[] vols) {
        return new Handle<>(new CapFloorTermVolCurve(days, calendar, MODIFIED, tenors(1, 2, 3), vols, dc));
    }

    /** A number, "ok" or the text of an error. */
    private void outcome(final String what, final Object cpp, final java.util.function.Supplier<?> calculated) {
        if (cpp instanceof String && !cpp.equals("ok")) {
            check.error(what, cpp, calculated::get);
        } else {
            check.same(what, cpp, calculated);
        }
    }

    private void rows(final String what, final JSONObject cpp, final String key, final IntFunction<double[]> row) {
        rows(what, cpp, key, Tolerance.TIGHT_REL, row);
    }

    private void rows(final String what, final JSONObject cpp, final String key, final double tolerance,
            final IntFunction<double[]> row) {
        final JSONArray expected = cpp.getJSONArray(key);
        for (int i = 0; i < expected.length(); i++) {
            final int n = i;
            check.values(what + " " + i, expected.get(i), tolerance, () -> row.apply(n));
        }
    }

    private static String ok(final Object made) {
        return made == null ? "nothing" : "ok";
    }

    private static double[] row(final Matrix m, final int i) {
        final double[] row = new double[m.cols()];
        Arrays.setAll(row, j -> m.get(i, j));
        return row;
    }

    private static double[] array(final List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static List<Period> tenors(final int... years) {
        return Arrays.stream(years).mapToObj(CapStrippingReferenceTest::years).toList();
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }
}
