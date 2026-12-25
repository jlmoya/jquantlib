/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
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
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper1;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper2;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Every optionlet stripped by {@link OptionletStripper1} and {@link OptionletStripper2} against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/optionlet_stripper_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class OptionletStripperReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/optionlet_stripper");

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final String name;
    private final List<String> failures = new ArrayList<>();

    public OptionletStripperReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        new Settings().setEvaluationDate(new Date(in.getLong("evaluation_date")));

        final CapFloorTermVolSurface surface = surface(in);
        final Handle<YieldTermStructure> none = new Handle<YieldTermStructure>();
        if (name.startsWith("lognormal")) {
            final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                    new FlatForward(0, new Target(), in.getDouble("flat_rate"), new Actual365Fixed()));
            final OptionletStripper1 first = new OptionletStripper1(surface, new Euribor6M(curve),
                    Constants.NULL_REAL, 1.0e-6, 100, none, VolatilityType.ShiftedLognormal, 0.0, false, null);
            if (in.has("atm_volatilities")) {
                checkSecond(new OptionletStripper2(first, new Handle<CapFloorTermVolCurve>(atmCurve(in))), cpp);
            } else {
                checkFirst(first, cpp);
            }
        } else {
            final Euribor6M index = new Euribor6M(zeroCurve(in, "forward"));
            final boolean normal = name.startsWith("normal");
            final double switchStrike = name.endsWith("switch_at_1_percent") ? 0.01 : Constants.NULL_REAL;
            checkFirst(new OptionletStripper1(surface, index, switchStrike, 1.0e-6, 100, zeroCurve(in, "discount"),
                    normal ? VolatilityType.Normal : VolatilityType.ShiftedLognormal, normal ? 0.0 : 0.03, !normal,
                    null), cpp);
        }
        assertTrue(failures.size() + " differences: " + failures, failures.isEmpty());
    }

    private void checkFirst(final OptionletStripper1 stripper, final JSONObject cpp) {
        check("switch_strike", cpp.getDouble("switch_strike"), stripper.switchStrike());
        checkRows("cap_floor_volatilities", stripper.capFloorVolatilities(), cpp);
        checkRows("cap_floor_prices", stripper.capFloorPrices(), cpp);
        checkRows("optionlet_prices", stripper.optionletPrices(), cpp);
        checkOptionlets(stripper, cpp);
    }

    private void checkSecond(final OptionletStripper2 stripper, final JSONObject cpp) {
        checkList("atm_strikes", stripper.atmCapFloorStrikes(), cpp.getJSONArray("atm_strikes"));
        checkList("atm_prices", stripper.atmCapFloorPrices(), cpp.getJSONArray("atm_prices"));
        checkList("spreads", stripper.spreadsVol(), cpp.getJSONArray("spreads"));
        checkOptionlets(stripper, cpp);
    }

    private void checkOptionlets(final OptionletStripper stripper, final JSONObject cpp) {
        final int n = cpp.getJSONArray("tenors_in_months").length();
        assertEquals("number of optionlets", n, stripper.optionletMaturities());
        for (int i = 0; i < n; i++) {
            final Period tenor = stripper.optionletFixingTenors().get(i);
            assertEquals(TimeUnit.Months, tenor.units());
            assertEquals(cpp.getJSONArray("tenors_in_months").getInt(i), tenor.length());
            assertEquals("fixing date " + i, cpp.getJSONArray("fixing_dates").getLong(i),
                    stripper.optionletFixingDates().get(i).serialNumber());
            assertEquals("payment date " + i, cpp.getJSONArray("payment_dates").getLong(i),
                    stripper.optionletPaymentDates().get(i).serialNumber());
            checkList("strikes " + i, stripper.optionletStrikes(i), cpp.getJSONArray("strikes").getJSONArray(i));
            final JSONArray volatilities = cpp.getJSONArray("volatilities").getJSONArray(i);
            assertEquals(volatilities.length(), stripper.optionletVolatilities(i).size());
            for (int j = 0; j < volatilities.length(); j++) {
                // The cumulative normal is (1 + erf) / 2, so one ulp of erf is 1e-9 of N for prices of 1e-11. C++ moves
                // by up to 4e-8 there when the forward rates change by one ulp.
                final boolean tiny = name.equals("shifted_lognormal")
                        && cpp.getJSONArray("optionlet_prices").getJSONArray(i).getDouble(j) < 1.0e-9;
                check("volatility " + i + " " + j, volatilities.getDouble(j), stripper.optionletVolatilities(i).get(j),
                        1.0e-14, tiny ? 1.0e-8 : 1.0e-12);
            }
        }
        checkList("fixing_times", stripper.optionletFixingTimes(), cpp.getJSONArray("fixing_times"));
        checkList("accrual_periods", stripper.optionletAccrualPeriods(), cpp.getJSONArray("accrual_periods"));
        checkList("atm_rates", stripper.atmOptionletRates(), cpp.getJSONArray("atm_rates"));
    }

    private void checkRows(final String what, final Matrix java, final JSONObject cpp) {
        final JSONArray rows = cpp.getJSONArray(what);
        assertEquals(what, rows.length(), java.rows());
        for (int i = 0; i < rows.length(); i++) {
            for (int j = 0; j < java.cols(); j++) {
                // many optionlets cost less than 1e-10, so the usual absolute tolerance would accept any price
                check(what + " " + i + " " + j, rows.getJSONArray(i).getDouble(j), java.get(i, j), 1.0e-16, 1.0e-12);
            }
        }
    }

    private void checkList(final String what, final List<Double> java, final JSONArray cpp) {
        assertEquals(what, cpp.length(), java.size());
        for (int i = 0; i < cpp.length(); i++) {
            check(what + " " + i, cpp.getDouble(i), java.get(i));
        }
    }

    private void check(final String what, final double cpp, final double java) {
        check(what, cpp, java, 1.0e-14, 1.0e-12);
    }

    private void check(final String what, final double cpp, final double java, final double absolute,
            final double relative) {
        if (!(Math.abs(java - cpp) <= absolute + relative * Math.abs(cpp))) {
            failures.add(what + ": " + java + ", C++ " + cpp + "\n");
        }
    }

    private static List<Period> tenors(final JSONObject in) {
        final List<Period> result = new ArrayList<>();
        final JSONArray months = in.getJSONArray("tenors_in_months");
        for (int i = 0; i < months.length(); i++) {
            final int m = months.getInt(i);
            result.add(m % 12 == 0 ? new Period(m / 12, TimeUnit.Years) : new Period(m, TimeUnit.Months));
        }
        return result;
    }

    private static CapFloorTermVolSurface surface(final JSONObject in) {
        final double[] strikes = toDoubles(in.getJSONArray("strikes"));
        final double[] vols = toDoubles(in.getJSONArray("volatilities"));
        final Matrix m = new Matrix(vols.length / strikes.length, strikes.length);
        for (int i = 0; i < vols.length; i++) {
            m.set(i / strikes.length, i % strikes.length, vols[i] / in.getDouble("scale"));
        }
        return new CapFloorTermVolSurface(0, new Target(), BusinessDayConvention.Following, tenors(in), strikes, m,
                new Actual365Fixed());
    }

    private static CapFloorTermVolCurve atmCurve(final JSONObject in) {
        final List<Handle<? extends Quote>> quotes = new ArrayList<>();
        for (final double v : toDoubles(in.getJSONArray("atm_volatilities"))) {
            quotes.add(new Handle<Quote>(new SimpleQuote(v)));
        }
        return new CapFloorTermVolCurve(0, new Target(), BusinessDayConvention.Following, tenors(in), quotes,
                new Actual365Fixed());
    }

    private static Handle<YieldTermStructure> zeroCurve(final JSONObject in, final String curve) {
        final JSONArray serials = in.getJSONArray(curve + "_dates");
        final Date[] dates = new Date[serials.length()];
        for (int i = 0; i < dates.length; i++) {
            dates[i] = new Date(serials.getLong(i));
        }
        return new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class, dates,
                toDoubles(in.getJSONArray(curve + "_rates")), new Actual365Fixed(), new Target()));
    }

    private static double[] toDoubles(final JSONArray a) {
        final double[] result = new double[a.length()];
        for (int i = 0; i < result.length; i++) {
            result[i] = a.getDouble(i);
        }
        return result;
    }
}
