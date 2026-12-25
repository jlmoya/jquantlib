/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.IborIndex;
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

    private static final BusinessDayConvention MODIFIED = BusinessDayConvention.ModifiedFollowing;

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final DayCounter dc = new Actual365Fixed();
    private final Calendar calendar = new Target();
    private final ReferenceCheck check = new ReferenceCheck();

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedDate);
    }

    /** The curve is steep and starts below the lowest strike, so that the excluded first caplet would show. */
    @Test
    public void stripsTheCapsOfCpp() {
        final ReferenceReader reference = ReferenceReader.load("python/ts_capstripping");
        final Date today = new Date(15, Month.January, 2024);
        new Settings().setEvaluationDate(today);
        final Date[] dates = { today, today.add(months(3)), today.add(months(6)), today.add(years(1)),
            today.add(years(2)), today.add(years(3)), today.add(years(10)) };
        final double[] zeros = { 0.01, 0.01, 0.015, 0.022, 0.03, 0.035, 0.04 };
        final IborIndex index = new Euribor(months(3), new Handle<YieldTermStructure>(
                new InterpolatedZeroCurve<Linear>(Linear.class, dates, zeros, dc)));
        final double[] strikes = { 0.02, 0.035, 0.05 };
        final Matrix vols = new Matrix(4, 3);
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 3; j++) {
                vols.set(i, j, 0.24 - 0.012 * j);
            }
        }
        final double[] atmVols = { 0.235, 0.225, 0.215 };

        for (final int days : new int[] { 0, 2 }) {
            for (final String kind : new String[] { "lognormal", "shifted" }) {
                final String what = kind + "_" + days + " ";
                final JSONObject cpp = (JSONObject) reference.getCase(what.trim()).expectedRaw();
                final OptionletStripper1 first = new OptionletStripper1(surface(days, strikes, vols), index,
                        Constants.NULL_REAL, 1.0e-6, 100, new Handle<YieldTermStructure>(),
                        VolatilityType.ShiftedLognormal, kind.equals("shifted") ? 0.01 : 0.0, false, null);
                check.value(what + "switch strike", cpp.get("switch_strike"), first::switchStrike);
                check.values(what + "atm rates", cpp.get("atm_optionlet_rates"),
                        () -> array(first.atmOptionletRates()));
                rows(what + "cap prices", cpp, "cap_floor_prices", i -> row(first.capFloorPrices(), i));
                rows(what + "optionlet prices", cpp, "optionlet_prices", i -> row(first.optionletPrices(), i));
                rows(what + "volatilities", cpp, "optionlet_volatilities",
                        i -> array(first.optionletVolatilities(i)));

                final OptionletStripper2 second = new OptionletStripper2(first, atmCurve(days, atmVols));
                check.values(what + "atm strikes", cpp.get("atm_cap_floor_strikes"),
                        () -> array(second.atmCapFloorStrikes()));
                check.values(what + "atm prices", cpp.get("atm_cap_floor_prices"),
                        () -> array(second.atmCapFloorPrices()));
                check.values(what + "spreads", cpp.get("spreads_vol"), () -> array(second.spreadsVol()));
                rows(what + "strikes 2", cpp, "stripper2_strikes", i -> array(second.optionletStrikes(i)));
                rows(what + "volatilities 2", cpp, "stripper2_volatilities",
                        i -> array(second.optionletVolatilities(i)));
            }
        }

        final OptionletStripper1 normal = new OptionletStripper1(surface(0, strikes, new Matrix(4, 3).fill(0.008)),
                index, Constants.NULL_REAL, 1.0e-6, 100, new Handle<YieldTermStructure>(), VolatilityType.Normal,
                0.0, false, null);
        check.error("second stripper on normal volatilities",
                reference.getCase("stripper2_on_normal_volatilities").expectedRaw(),
                () -> new OptionletStripper2(normal, atmCurve(0, atmVols)).atmCapFloorStrikes());
        check.assertNoDifference();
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
        final JSONArray expected = cpp.getJSONArray(key);
        for (int i = 0; i < expected.length(); i++) {
            final int n = i;
            check.values(what + " " + i, expected.get(i), () -> row.apply(n));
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
