/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities.gaussian1d;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.UsdLiborSwapIsdaFixAm;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.gaussian1d.Gaussian1dSmileSection;
import org.jquantlib.termstructures.volatilities.gaussian1d.Gaussian1dSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * {@link Gaussian1dSmileSection} and {@link Gaussian1dSwaptionVolatility} against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/gaussian1d_vol_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class Gaussian1dVolTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("termstructures/volatility/gaussian1d_vol");
    private static final Date TODAY = new Date(15, Month.May, 2026);

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();
    private final String name;
    private Handle<YieldTermStructure> curve;
    private Gsr gsr;
    /** Its forward measure ends after 15 years, not 60, which removes the noise {@link #checkNoisy} allows for. */
    private Gsr shortGsr;

    public Gaussian1dVolTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void buildModel() {
        new Settings().setEvaluationDate(TODAY);
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual360()));
        gsr = new Gsr(curve, Arrays.asList(TODAY.add(years(1)), TODAY.add(years(2))),
                new double[] { 0.01, 0.012, 0.015 }, 0.01);
        shortGsr = new Gsr(curve, Arrays.asList(TODAY.add(years(1)), TODAY.add(years(2))),
                new double[] { 0.01, 0.012, 0.015 }, 0.01, 15.0);
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static SwapIndex index(final String family, final Period tenor, final Handle<YieldTermStructure> h) {
        return family.equals("EuriborSwapIsdaFixA") ? new EuriborSwapIsdaFixA(tenor, h)
                : new UsdLiborSwapIsdaFixAm(tenor, h);
    }

    private Gaussian1dSwaptionEngine engine() {
        return new Gaussian1dSwaptionEngine(gsr, 64, 7.0, true, false);
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final SwapIndex twoYears = new EuriborSwapIsdaFixA(years(2), curve);

        switch (name.substring(0, name.indexOf('_'))) {
            case "atm" -> {
                final Gaussian1dSmileSection smile = new Gaussian1dSmileSection(new Date(in.getLong("expiry_serial")),
                        new EuriborSwapIsdaFixA(years(in.getInt("tenor_years")), curve), gsr, new Actual365Fixed());
                check("atm", smile.atmLevel(), cpp);
                check("annuity", smile.annuity(), cpp);
            }
            case "smile" -> {
                final Date fixing = twoYears.fixingCalendar().adjust(TODAY.add(years(2)));
                final Gaussian1dSmileSection smile = new Gaussian1dSmileSection(fixing, twoYears, gsr,
                        new Actual365Fixed(), engine());
                final double strike = in.getDouble("strike");
                checkNoisy("option_call", smile.optionPrice(strike, Option.Type.Call), cpp);
                checkNoisy("option_put", smile.optionPrice(strike, Option.Type.Put), cpp);
                checkVolatility(smile.volatility(strike), cpp);
            }
            case "default" -> {
                final Handle<YieldTermStructure> indexCurve = switch (in.getString("curve")) {
                    case "none" -> new Handle<YieldTermStructure>();
                    case "model" -> curve;
                    default -> new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.045, new Actual365Fixed()));
                };
                final Gaussian1dSmileSection smile = new Gaussian1dSmileSection(new Date(in.getLong("fixing")),
                        index(in.getString("index"), years(5), indexCurve), shortGsr, new Actual365Fixed());
                final double strike = in.getDouble("strike");
                check("atm", smile.atmLevel(), cpp);
                check("time", smile.exerciseTime(), cpp);
                check("option_call", smile.optionPrice(strike, Option.Type.Call), cpp);
                check("option_put_09", smile.optionPrice(strike, Option.Type.Put, 0.9), cpp);
                checkVolatility(smile.volatility(strike), cpp);
            }
            case "swvol" -> {
                final Gaussian1dSwaptionVolatility surface = new Gaussian1dSwaptionVolatility(
                        twoYears.fixingCalendar(), BusinessDayConvention.Following, twoYears, gsr,
                        new Actual365Fixed(), engine());
                final Date expiry = twoYears.fixingCalendar()
                        .adjust(TODAY.add(years(in.getInt("expiry_period_years"))));
                checkVolatility(
                        surface.volatility(expiry, years(in.getInt("tenor_years")), in.getDouble("strike"), true), cpp);
            }
            case "surface" -> {
                final SwapIndex base = index(in.getString("index"), years(2), curve);
                final Gaussian1dSwaptionVolatility surface = new Gaussian1dSwaptionVolatility(base.fixingCalendar(),
                        BusinessDayConvention.Following, base, shortGsr, new Actual365Fixed());
                final double time = in.getDouble("time");
                final double length = in.getDouble("length");
                final double strike = in.getDouble("strike");
                final double vol = surface.volatility(time, length, strike, true);
                checkVolatility(vol, cpp);
                assertEquals(vol, surface.volatility(new Date(cpp.getLong("fixing")),
                        new Period(cpp.getInt("months"), TimeUnit.Months), strike, true), 0.0);
                assertEquals(vol * vol * time, surface.blackVariance(time, length, strike, true), 0.0);
            }
            default -> {
                final Euribor6M ibor = new Euribor6M(curve);
                final Date fixing = ibor.fixingCalendar().adjust(TODAY.add(years(1)));
                final LibraryException e = assertThrows(LibraryException.class,
                        () -> new Gaussian1dSmileSection(fixing, ibor, gsr, new Actual365Fixed()));
                assertEquals(cpp.getString("error"), e.getMessage());
            }
        }
    }

    private static void check(final String what, final double java, final JSONObject cpp) {
        final double expected = cpp.getDouble(what);
        assertTrue(what + " " + java + ", C++ " + expected, Tolerance.tight(java, expected));
    }

    /**
     * 1e-8 relative: at the end of the grid the payoff over the 60 year numeraire is so large that one ulp of erf moves
     * the C++ price itself by up to 3e-12.
     */
    private static void checkNoisy(final String what, final double java, final JSONObject cpp) {
        checkLoose(what, java, cpp.getDouble(what));
    }

    /** 1e-8 relative: inverting the price of an out-of-the-money option amplifies its rounding error. */
    private static void checkVolatility(final double java, final JSONObject cpp) {
        checkLoose("vol", java, cpp.getDouble("vol"));
    }

    private static void checkLoose(final String what, final double java, final double cpp) {
        assertEquals(what, cpp, java, 1.0e-14 + 1.0e-8 * Math.abs(cpp));
    }
}
