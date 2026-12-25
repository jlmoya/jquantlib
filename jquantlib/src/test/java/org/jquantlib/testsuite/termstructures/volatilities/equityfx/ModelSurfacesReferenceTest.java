/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities.equityfx;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.ComplexLogFormula;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.Integration;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.LocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.NoExceptLocalVolSurface;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The Black volatilities of a Heston model that is replaced or changed, and local volatilities where the formula of
 * Dupire fails.
 * Reference: {@code migration-harness/cpp/probes/termstructures/volatility/equityfx/model_surfaces_probe.cpp}.
 */
public class ModelSurfacesReferenceTest {

    private static final Date TODAY = new Date(15, Month.January, 2026);
    private static final DayCounter DC = new Actual365Fixed();
    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/equityfx/model_surfaces");

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private int compared;
    private Date savedDate;
    private Handle<YieldTermStructure> r;
    private Handle<YieldTermStructure> q;
    private Handle<Quote> spot;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        settings.setEvaluationDate(TODAY);
        r = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.05, DC));
        q = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.02, DC));
        spot = new Handle<Quote>(new SimpleQuote(100.0));
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    private void check(final String name, final Object expected, final Object actual) {
        compared++;
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    private void noFailures() {
        assertEquals(failures.size() + " of " + compared + " differ: " + failures, 0, failures.size());
    }

    private HestonModel model(final double v0, final double kappa, final double theta, final double sigma,
            final double rho) {
        return new HestonModel(new HestonProcess(r, q, spot, v0, kappa, theta, sigma, rho));
    }

    private void checkGrid(final JSONObject expected, final String name, final HestonBlackVolSurface surface) {
        final JSONArray values = expected.getJSONArray(name);
        int i = 0;
        for (final double t : new double[] {0.5, 1.0, 3.0}) {
            for (final double k : new double[] {60.0, 95.0, 105.0, 125.0}) {
                check(name + "/" + t + "/" + k, values.get(i++), surface.blackVol(t, k, true));
            }
        }
        check(name + "/atmLevel", values.get(i++), surface.atmLevel(2.0));
        assertEquals(values.length(), i);
    }

    @Test
    public void hestonModelThatChanges() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("heston").expectedRaw();
        final HestonModel first = model(0.04, 2.0, 0.04, 0.3, -0.5);
        final HestonModel second = model(0.09, 1.2, 0.06, 0.5, 0.2);
        final RelinkableHandle<HestonModel> handle = new RelinkableHandle<HestonModel>(first);
        final HestonBlackVolSurface surface = new HestonBlackVolSurface(handle);
        final HestonBlackVolSurface other =
                new HestonBlackVolSurface(handle, ComplexLogFormula.OptimalCV, Integration.gaussLaguerre(96));
        final int[] count = {0};
        final Observer counter = () -> count[0]++;
        surface.addObserver(counter);
        checkGrid(expected, "first", surface);
        checkGrid(expected, "first, other formula", other);
        handle.linkTo(second);
        check("notifications of the link", expected.get("notifications of the link"), count[0]);
        checkGrid(expected, "second", surface);
        checkGrid(expected, "second, other formula", other);
        final Array params = second.params();
        params.set(0, 0.08);
        second.setParams(params);
        check("notifications of the parameters", expected.get("notifications of the parameters"), count[0]);
        checkGrid(expected, "changed", surface);
        first.setParams(first.params());
        check("notifications of the old model", expected.get("notifications of the old model"), count[0]);
        noFailures();
    }

    private static Object localVol(final LocalVolSurface surface, final double t, final double s) {
        try {
            return surface.localVol(t, s, true);
        } catch (final LibraryException e) {
            return "error";
        } catch (final RuntimeException e) {
            return "other error";
        }
    }

    @Test
    public void localVolatilitiesWithoutErrors() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("noExcept").expectedRaw();
        final double overwrite = REFERENCE.getCase("noExcept").inputs().getDouble("overwrite");
        final Date[] dates = {TODAY.add(182), TODAY.add(365), TODAY.add(730)};
        final double[][] v = {{0.70, 0.50, 0.30}, {0.30, 0.30, 0.25}, {0.20, 0.25, 0.22}, {0.45, 0.24, 0.10},
                {0.10, 0.23, 0.21}};
        final Handle<BlackVolTermStructure> black = new Handle<BlackVolTermStructure>(new BlackVarianceSurface(TODAY,
                dates, new Array(new double[] {60.0, 80.0, 100.0, 120.0, 160.0}), new Matrix(v), DC));
        final LocalVolSurface plain = new LocalVolSurface(black, r, q, spot);
        final LocalVolSurface noExcept = new NoExceptLocalVolSurface(black, r, q, spot, overwrite);
        final LocalVolSurface fixedSpot = new NoExceptLocalVolSurface(black, r, q, 100.0, overwrite);
        int names = 0;
        for (final double t : new double[] {0.0, 0.2, 0.7, 1.3, 1.9}) {
            for (final double s : new double[] {55.0, 70.0, 90.0, 100.0, 115.0, 121.0, 140.0, 158.0}) {
                final String name = Math.round(10 * t) + "/" + Math.round(s);
                final JSONArray values = expected.getJSONArray(name);
                names++;
                check(name + "/plain", values.get(0), localVol(plain, t, s));
                check(name + "/noExcept", values.get(1), localVol(noExcept, t, s));
                check(name + "/fixedSpot", values.get(2), localVol(fixedSpot, t, s));
            }
        }
        final Handle<Quote> unset = new Handle<Quote>(new SimpleQuote());
        final Handle<Quote> broken = new Handle<Quote>(new Quote() {
            @Override
            public double value() {
                throw new IllegalStateException("not an error of the library");
            }

            @Override
            public boolean isValid() {
                return true;
            }
        });
        for (final String name : new String[] {"unset spot", "broken spot"}) {
            final Handle<Quote> s = "unset spot".equals(name) ? unset : broken;
            final JSONArray values = expected.getJSONArray(name);
            names++;
            check(name + "/plain", values.get(0), localVol(new LocalVolSurface(black, r, q, s), 1.0, 100.0));
            check(name + "/noExcept", values.get(1),
                    localVol(new NoExceptLocalVolSurface(black, r, q, s, overwrite), 1.0, 100.0));
        }
        assertEquals(expected.length(), names);
        noFailures();
    }
}
