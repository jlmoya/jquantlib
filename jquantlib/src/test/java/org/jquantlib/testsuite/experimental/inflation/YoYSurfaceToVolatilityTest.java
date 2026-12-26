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
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.inflation.InterpolatedYoYCapFloorTermPriceSurface;
import org.jquantlib.experimental.inflation.InterpolatedYoYOptionletStripper;
import org.jquantlib.experimental.inflation.KInterpolatedYoYOptionletVolatilitySurface;
import org.jquantlib.experimental.inflation.YoYCapFloorTermPriceSurface;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.math.interpolations.factories.BicubicSpline;
import org.jquantlib.math.interpolations.factories.Bilinear;
import org.jquantlib.math.interpolations.factories.Cubic;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.pricingengines.inflation.YoYInflationUnitDisplacedBlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.termstructures.inflation.YoYHelperFixture;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * From year-on-year cap and floor prices to swap rates, inflation curve and optionlet volatilities, against the
 * values and the refusals of C++.
 */
public class YoYSurfaceToVolatilityTest {

    private final YoYHelperFixture yoyHelpers = new YoYHelperFixture();

    @After
    public void releaseYoYHelpers() {
        yoyHelpers.close();
    }

        // The second probe, k_interpolated_yoy_optionlet_vol_surface_probe.cpp, uses the same market.
    private final ReferenceReader reference =
            ReferenceReader.load("experimental/inflation/yoy_surface_to_volatility");
    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(23, Month.November, 2007));
    }

    @Test
    public void ratesOfTheSurfaceAreThoseOfCpp() {
        checkRates("rates, cubic", new Data().surface());
        checkRates("rates, linear", new Data().linearSurface());
        check.assertNoDifference();
    }

    @Test
    public void strippedVolatilitiesAreThoseOfCpp() {
        checkVolatilities("volatilities, cubic", new Data().surface(), -0.5);
        checkVolatilities("volatilities, linear", new Data().linearSurface(), -0.4);
        check.assertNoDifference();
    }

    @Test
    public void refusesWhatCppRefuses() {
        final JSONObject cpp = (JSONObject) reference.getCase("refusals").expectedRaw();
        check.same("first caps times 2", cpp.getString("first caps times 2"), () -> {
            final Data data = new Data();
            data.multiplyCaps(0, 2.0);
            data.linearSurface();
            return "";
        });
        check.error("first caps times 3", cpp.getString("first caps times 3"), () -> {
            final Data data = new Data();
            data.multiplyCaps(0, 3.0);
            data.linearSurface();
        });
        check.error("caps too high", cpp.getString("caps too high"), () -> {
            final Data data = new Data();
            data.multiplyCaps(3, 100.0);
            data.linearSurface();
        });
        check.error("short first maturity", cpp.getString("short first maturity"), () -> {
            final Data data = new Data();
            data.maturities[0] = new Period(3, TimeUnit.Months);
            volatilities(data, data.linearSurface(), -0.5);
        });
        check.assertNoDifference();
    }

    private void checkRates(final String name, final YoYCapFloorTermPriceSurface surface) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final Date[] dates = surface.atmYoYSwapDateRates().first();
        check.values(name + ", swap times", cpp.getJSONArray("swap times"), () -> surface.atmYoYSwapTimeRates().first());
        check.values(name + ", swap rates", cpp.getJSONArray("swap rates"), () -> surface.atmYoYSwapTimeRates().second());
        check.dates(name + ", swap dates", cpp.getJSONArray("swap dates"), () -> Arrays.asList(dates));
        check.values(name + ", rates at the swap dates", cpp.getJSONArray("rates at the swap dates"),
                () -> Arrays.stream(dates).mapToDouble(surface::atmYoYRate).toArray());
        final Period lag = new Period(-1, TimeUnit.Days);
        check.values(name + ", rates with the lag of the surface", cpp.getJSONArray("rates at the swap dates"),
                () -> Arrays.stream(dates).mapToDouble(d -> surface.atmYoYRate(d, lag)).toArray());
        check.values(name + ", swap rates at the swap dates", cpp.getJSONArray("swap rates at the swap dates"),
                () -> Arrays.stream(dates).mapToDouble(surface::atmYoYSwapRate).toArray());
        check.date(name + ", base date", cpp.get("base date"), surface::baseDate);
        check.date(name + ", max date", cpp.get("max date"), surface::maxDate);
        check.values(name + ", prices", cpp.getJSONArray("prices"),
                () -> Arrays.stream(new double[] {-0.005, 0.022, 0.028, 0.06})
                        .map(k -> surface.price(new Period(6, TimeUnit.Years), k)).toArray());
    }

    private void checkVolatilities(final String name, final YoYCapFloorTermPriceSurface prices, final double slope) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        final KInterpolatedYoYOptionletVolatilitySurface<Linear> surface = volatilities(new Data(), prices, slope);
        check.date(name + ", base date", cpp.get("base date"), surface::baseDate);
        check.date(name + ", max date", cpp.get("max date"), surface::maxDate);
        check.value(name + ", min strike", cpp.get("min strike"), surface::minStrike);
        check.value(name + ", max strike", cpp.get("max strike"), surface::maxStrike);
        check.same(name + ", interpolated", cpp.get("interpolated"), surface::indexIsInterpolated);
        final int[] years = {1, 3, 8, 20};
        for (int i = 0; i < years.length; i++) {
            final Date d = surface.baseDate().add(new Period(years[i], TimeUnit.Years));
            check.values(name + ", strikes", cpp.getJSONArray("strikes"), () -> toArray(surface.Dslice(d).first()));
            check.values(name + ", " + years[i] + " years", cpp.getJSONArray("slices").getJSONArray(i),
                    () -> toArray(surface.Dslice(d).second()));
        }
        check.values(name + ", volatilities", cpp.getJSONArray("volatilities"),
                () -> Arrays.stream(new double[] {0.002, 0.0225, 0.045})
                        .map(k -> surface.volatility(new Date(23, Month.November, 2013), k)).toArray());
    }

    private static KInterpolatedYoYOptionletVolatilitySurface<Linear> volatilities(final Data data,
            final YoYCapFloorTermPriceSurface prices, final double slope) {
        return new KInterpolatedYoYOptionletVolatilitySurface<>(Linear.class, 0, new Target(),
                BusinessDayConvention.ModifiedFollowing, new Actual365Fixed(), prices.observationLag(), prices,
                new YoYInflationUnitDisplacedBlackCapFloorEngine(data.index, new Handle<>(), data.nominal),
                new InterpolatedYoYOptionletStripper<>(Linear.class), slope, null);
    }

    private static double[] toArray(final List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /** The data of test-suite/inflationvolatility.cpp. */
    private final class Data {

        private static final double[] NOMINAL_TIMES = {0.0109589, 0.0684932, 0.263014, 0.317808, 0.567123, 0.816438,
                1.06575, 1.31507, 1.56438, 2.0137, 3.01918, 4.01644, 5.01644, 6.01644, 7.01644, 8.01644, 9.02192,
                10.0192, 12.0192, 15.0247, 20.0301, 25.0356, 30.0329, 40.0384, 50.0466};
        private static final double[] NOMINAL_RATES = {0.0415600, 0.0426840, 0.0470980, 0.0458506, 0.0449550,
                0.0439784, 0.0431887, 0.0426604, 0.0422925, 0.0424591, 0.0421477, 0.0421853, 0.0424016, 0.0426969,
                0.0430804, 0.0435011, 0.0439368, 0.0443825, 0.0452589, 0.0463389, 0.0472636, 0.0473401, 0.0470629,
                0.0461092, 0.0450794};
        private static final double[] YOY_RATES = {0.0237951, 0.0238749, 0.0240334, 0.0241934, 0.0243567, 0.0245323,
                0.0247213, 0.0249348, 0.0251768, 0.0254337, 0.0257258, 0.0260217, 0.0263006, 0.0265538, 0.0267803,
                0.0269378, 0.0270608, 0.0271363, 0.0272, 0.0272512, 0.0272927, 0.027317, 0.0273615, 0.0273811,
                0.0274063, 0.0274307, 0.0274625, 0.027527, 0.0275952, 0.0276734, 0.027794};
        private static final double[][] CAP_PRICES = {{116.225, 204.945, 296.285, 434.29, 654.47, 844.775, 1132.33},
                {34.305, 71.575, 114.1, 184.33, 307.595, 421.395, 602.35},
                {6.37, 19.085, 35.635, 66.42, 127.69, 189.685, 296.195},
                {1.325, 5.745, 12.585, 26.945, 58.95, 94.08, 158.985},
                {0.501, 2.37, 5.38, 13.065, 31.91, 53.95, 96.97}, {0.501, 0.695, 1.47, 4.415, 12.86, 23.75, 46.7}};
        private static final double[][] FLOOR_PRICES = {{0.501, 0.851, 2.44, 6.645, 16.23, 26.85, 46.365},
                {0.501, 2.236, 5.555, 13.075, 28.46, 44.525, 73.08},
                {1.025, 3.935, 9.095, 19.64, 39.93, 60.375, 96.02},
                {2.465, 7.885, 16.155, 31.6, 59.34, 86.21, 132.045},
                {6.9, 17.92, 32.085, 56.08, 95.95, 132.85, 194.18},
                {23.52, 47.625, 74.085, 114.355, 175.72, 229.565, 316.285}};

        private final double[] caps = {0.02, 0.025, 0.03, 0.035, 0.04, 0.05};
        private final double[] floors = {-0.01, 0.00, 0.005, 0.01, 0.015, 0.02};
        private final Period[] maturities = Arrays.stream(new int[] {3, 5, 7, 10, 15, 20, 30})
                .mapToObj(n -> new Period(n, TimeUnit.Years)).toArray(Period[]::new);
        private final Matrix capPrice = new Matrix(CAP_PRICES);
        private final Matrix floorPrice = new Matrix(FLOOR_PRICES);
        private final YoYInflationIndex index;
        private final Handle<YieldTermStructure> nominal;

        Data() {
            final Date today = new Settings().evaluationDate().clone();
            final List<Date> nominalDates = new ArrayList<>();
            for (final double t : NOMINAL_TIMES) {
                final int years = (int) Math.floor(t);
                final int days = (int) ((t - years) * 365);
                nominalDates.add(today.add(new Period(years, TimeUnit.Years)).add(new Period(days, TimeUnit.Days)));
            }
            nominal = new Handle<>(new InterpolatedZeroCurve<>(Cubic.class, nominalDates.toArray(new Date[0]),
                    NOMINAL_RATES, new Actual365Fixed()));
            yoyHelpers.trackSurfaceCurve(nominal);
            final Target calendar = new Target();
            final Date start = calendar.advance(today, new Period(-2, TimeUnit.Months),
                    BusinessDayConvention.ModifiedFollowing);
            final Date[] dates = new Date[YOY_RATES.length];
            dates[0] = InflationTermStructure
                    .inflationPeriod(today.sub(new Period(1, TimeUnit.Months)), Frequency.Monthly).first();
            for (int i = 1; i < dates.length; i++) {
                dates[i] = calendar.advance(start, new Period(i, TimeUnit.Years),
                        BusinessDayConvention.ModifiedFollowing);
            }
            index = new YoYInflationIndex(new EUHICP(),
                    new Handle<YoYInflationTermStructure>(new InterpolatedYoYInflationCurve<>(Linear.class, today,
                            dates, YOY_RATES, Frequency.Monthly, new Actual365Fixed())));
        }

        void multiplyCaps(final int maturity, final double factor) {
            for (int i = 0; i < capPrice.rows(); i++) {
                capPrice.set(i, maturity, capPrice.get(i, maturity) * factor);
            }
        }

        YoYCapFloorTermPriceSurface surface() {
            return new InterpolatedYoYCapFloorTermPriceSurface<>(BicubicSpline.class, Cubic.class, 0,
                    new Period(3, TimeUnit.Months), index, CPI.InterpolationType.Linear, nominal,
                    new Actual365Fixed(), new Target(), BusinessDayConvention.ModifiedFollowing, caps, floors,
                    maturities, capPrice, floorPrice);
        }

        YoYCapFloorTermPriceSurface linearSurface() {
            return new InterpolatedYoYCapFloorTermPriceSurface<>(Bilinear.class, Linear.class, 0,
                    new Period(3, TimeUnit.Months), index, CPI.InterpolationType.Flat, nominal,
                    new Actual365Fixed(), new Target(), BusinessDayConvention.ModifiedFollowing, caps, floors,
                    maturities, capPrice, floorPrice);
        }
    }
}
