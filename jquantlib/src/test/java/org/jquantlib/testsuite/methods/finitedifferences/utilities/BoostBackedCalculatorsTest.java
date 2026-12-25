package org.jquantlib.testsuite.methods.finitedifferences.utilities;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.math.GaussNonCentralChiSquaredPolynomial;
import org.jquantlib.experimental.math.TCopulaPolicy;
import org.jquantlib.experimental.models.SquareRootCLVModel;
import org.jquantlib.experimental.volatility.D0Interpolator;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.integrals.GaussianQuadrature;
import org.jquantlib.methods.finitedifferences.utilities.CEVRNDCalculator;
import org.jquantlib.methods.finitedifferences.utilities.SquareRootProcessRNDCalculator;
import org.jquantlib.pricingengines.vanilla.AnalyticCEVEngine.CEVCalculator;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.SquareRootProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

/** The classes whose C++ versions take their functions from Boost, see boost_backed_calculators_probe. */
@RunWith(Parameterized.class)
public class BoostBackedCalculatorsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("methods/finitedifferences/utilities/boost_backed_calculators");
    private static final Date TODAY = new Date(15, Month.June, 2026);

    @Parameters(name = "{0}")
    public static Iterable<String> cases() {
        return REFERENCE.caseNames();
    }

    @Parameter
    public String name;

    private final List<String> different = new ArrayList<>();
    private JSONObject in;
    private JSONObject expected;
    private boolean loose;
    /** Of the distribution whose quantiles are compared. */
    private Ops.DoubleOp density;

    @Test
    public void matchesCpp() {
        in = REFERENCE.getCase(name).inputs();
        expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final double[] p = in.has("p") ? doubles(in.getJSONArray("p")) : null;
        switch (in.getString("kind")) {
        case "square_root" -> {
            final SquareRootProcessRNDCalculator c = new SquareRootProcessRNDCalculator(p[0], p[1], p[2], p[3]);
            final double t = in.getDouble("t");
            compare("pdf", "x", x -> c.pdf(x, t));
            compare("cdf", "x", x -> c.cdf(x, t));
            density = x -> c.pdf(x, t);
            compare("invcdf", "u", u -> c.invcdf(u, t));
        }
        case "stationary" -> {
            final SquareRootProcessRNDCalculator c = new SquareRootProcessRNDCalculator(p[0], p[1], p[2], p[3]);
            compare("pdf", "x", c::stationary_pdf);
            compare("cdf", "x", c::stationary_cdf);
            compare("invcdf", "u", c::stationary_invcdf);
        }
        case "cev" -> {
            final CEVRNDCalculator c = new CEVRNDCalculator(p[0], p[1], p[2]);
            final CEVCalculator v = new CEVCalculator(p[0], p[1], p[2]);
            final double t = in.getDouble("t");
            compare("mass", expected.getDouble("mass"), c.massAtZero(t));
            compare("pdf", "x", f -> c.pdf(f, t));
            compare("cdf", "x", f -> c.cdf(f, t));
            compare("call", "x", f -> v.value(Option.Type.Call, f, t));
            compare("put", "x", f -> v.value(Option.Type.Put, f, t));
            density = f -> c.pdf(f, t);
            compare("invcdf", "u", u -> {
                try {
                    return c.invcdf(u, t);
                } catch (final LibraryException | ArithmeticException e) {
                    return Double.NaN;
                }
            });
        }
        case "absorption" ->
            compare("value", expected.getDouble("value"), new D0Interpolator(p[0], p[1], p[2], p[3], p[4], p[5]).value());
        case "polynomial" -> {
            final GaussNonCentralChiSquaredPolynomial c = new GaussNonCentralChiSquaredPolynomial(p[0], p[1]);
            compare("w", "x", c::w);
            final JSONArray moments = expected.getJSONArray("moments");
            for (int i = 0; i < moments.length(); i++) {
                compare("moment " + i, moments.getDouble(i), c.moment(i));
            }
            // from here on moments of very different size cancel; C++'s own nodes move by 1e-12 with the last bit of its input
            loose = true;
            final GaussianQuadrature q = new GaussianQuadrature(6, c);
            final double[] nodes = new double[6];
            final double[] weights = new double[6];
            for (int i = 0; i < 6; i++) {
                nodes[i] = q.x(i);
                weights[i] = q.weight(i);
            }
            compare("nodes", nodes);
            compare("weights", weights);
        }
        case "copula" -> copula();
        case "heston" -> heston(p);
        default -> clv(p);
        }
        assertEquals(String.join("\n", different), 0, different.size());
    }

    private void copula() {
        final List<List<Double>> weights = new ArrayList<>();
        for (final Object row : in.getJSONArray("weights")) {
            weights.add(boxed(doubles((JSONArray) row)));
        }
        final int[] orders = {3, 5, 7};
        final TCopulaPolicy c = new TCopulaPolicy(weights, new TCopulaPolicy.InitTraits(orders));
        compare("z", "x", c::cumulativeZ);
        compare("density", "x", x -> c.density(List.of(x, 0.7 - x)));
        compare("y0", "x", x -> c.cumulativeY(x, 0));
        compare("y1", "x", x -> c.cumulativeY(x, 1));
        compare("inverse_z", "u", c::inverseCumulativeZ);
        compare("inverse_0", "u", u -> c.inverseCumulativeDensity(u, 0));
        compare("inverse_1", "u", u -> c.inverseCumulativeDensity(u, 1));
        final double[] u = {0.05, 0.3, 0.8, 0.99};
        final double[] y = new double[u.length];
        for (int i = 0; i < u.length; i++) {
            y[i] = c.inverseCumulativeY(u[i], 0);
        }
        compare("inverse_y0", y);
    }

    private void heston(final double[] p) {
        final HestonProcess process = new HestonProcess(flat(0.05), flat(0.02), spot(), p[0], p[1], p[2], p[3], p[4]);
        final double[] x = doubles(in.getJSONArray("x"));
        final double[] v = doubles(in.getJSONArray("v"));
        final double[] pdf = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            pdf[i] = process.pdf(x[i], v[i], in.getDouble("t"), 1.0e-4);
        }
        // the integration bound comes from finite differences; C++'s own density moves by up to 3e-10 with the last bit of v0
        loose = true;
        compare("pdf", pdf);
    }

    private void clv(final double[] p) {
        final DayCounter dc = new Actual365Fixed();
        final GeneralizedBlackScholesProcess bs = new GeneralizedBlackScholesProcess(spot(), flat(0.02), flat(0.05),
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, new NullCalendar(), 0.2, dc)));
        final SquareRootProcess process = new SquareRootProcess(p[0], p[1], p[2], p[3]);
        final Date maturity = TODAY.add(180);
        final SquareRootCLVModel open = new SquareRootCLVModel(bs, process, new Date[] {maturity}, 5);
        final SquareRootCLVModel clipped = new SquareRootCLVModel(bs, process, new Date[] {maturity}, 5, 1.0 - 1.0e-5, 1.0e-3);
        compare("x", open.collocationPointsX(maturity));
        compare("y", open.collocationPointsY(maturity));
        compare("clipped_x", clipped.collocationPointsX(maturity));
        compare("clipped_y", clipped.collocationPointsY(maturity));
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Handle<Quote> spot() {
        return new Handle<Quote>(new SimpleQuote(100.0));
    }

    private static double[] doubles(final JSONArray a) {
        final double[] v = new double[a.length()];
        for (int i = 0; i < v.length; i++) {
            v[i] = a.isNull(i) || "failure".equals(a.get(i)) ? Double.NaN : a.getDouble(i);
        }
        return v;
    }

    private static List<Double> boxed(final double[] a) {
        final List<Double> v = new ArrayList<>();
        for (final double x : a) {
            v.add(x);
        }
        return v;
    }

    private void compare(final String what, final String argument, final Ops.DoubleOp f) {
        final double[] x = doubles(in.getJSONArray(argument));
        final double[] actual = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            actual[i] = f.op(x[i]);
        }
        compare(what, actual);
    }

    private void compare(final String what, final double[] actual) {
        final double[] e = doubles(expected.getJSONArray(what));
        assertEquals(what, e.length, actual.length);
        for (int i = 0; i < e.length; i++) {
            compare(what + "[" + i + "]", e[i], actual[i]);
        }
    }

    private void compare(final String what, final double e, final double actual) {
        if (Double.isNaN(e) ? Double.isNaN(actual) : loose ? Tolerance.loose(actual, e) : Tolerance.tight(actual, e)) {
            return;
        }
        // a quantile is known only as well as its probability, to which Boost adds some hundred terms one by one
        if (density != null && Math.abs(actual - e) <= 64.0 * Math.ulp(0.5) / density.op(e)) {
            return;
        }
        different.add(what + ": java " + actual + ", C++ " + e);
    }
}
