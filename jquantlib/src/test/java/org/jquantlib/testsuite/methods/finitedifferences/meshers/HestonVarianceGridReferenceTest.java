/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.methods.finitedifferences.meshers;

import java.util.stream.IntStream;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.math.distributions.InverseNonCentralCumulativeChiSquareDistribution;
import org.jquantlib.math.distributions.NonCentralCumulativeChiSquareDistribution;
import org.jquantlib.methods.finitedifferences.meshers.FdmHestonVarianceMesher;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.Test;

public class HestonVarianceGridReferenceTest {

    @Test
    public void lowSigma() {
        final ReferenceReader ref = ReferenceReader.load("methods/finitedifferences/meshers/fdm_heston_variance_mesher_low_sigma");
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            if (in.has("df")) {
                checkDistribution(in, cpp, check);
                continue;
            }
            final Date date = new Date(28, Month.March, 2004);
            final double v0 = in.getDouble("v0");
            final HestonProcess process = new HestonProcess(
                    new Handle<YieldTermStructure>(new FlatForward(date, 0.05, new Actual365Fixed())),
                    new Handle<YieldTermStructure>(new FlatForward(date, 0.02, new Actual365Fixed())),
                    new Handle<Quote>(new SimpleQuote(100.0)), v0, 1.0, v0, in.getDouble("sigma"), 0.0);
            final FdmHestonVarianceMesher mesh = new FdmHestonVarianceMesher(in.getInt("size"), process,
                    in.getDouble("maturity"), in.getInt("tAvgSteps"), in.getDouble("epsilon"),
                    in.getDouble("mixingFactor"));
            check.value(name, cpp.get("volaEstimate"), mesh::volaEstimate);
            check.values(name + " locations", cpp.get("locations"), mesh::locations);
            check.values(name + " dplus", cpp.get("dplus"),
                    () -> IntStream.range(0, mesh.size()).mapToDouble(mesh::dplus).toArray());
            check.values(name + " dminus", cpp.get("dminus"),
                    () -> IntStream.range(0, mesh.size()).mapToDouble(mesh::dminus).toArray());
        }
        check.assertNoDifference();
    }

    private static void checkDistribution(final JSONObject in, final JSONObject cpp, final ReferenceCheck check) {
        final double df = in.getDouble("df");
        final double ncp = in.getDouble("ncp");
        final var cdf = new NonCentralCumulativeChiSquareDistribution(df, ncp);
        final var inverse = new InverseNonCentralCumulativeChiSquareDistribution(df, ncp, 100, 1e-8);
        final JSONObject samples = cpp.getJSONObject("cdf_samples");
        for (final String x : samples.keySet()) {
            check.value(x, samples.get(x), () -> cdf.op(Double.parseDouble(x)));
        }
        final JSONObject quantiles = cpp.getJSONObject("inv_samples");
        for (final String p : quantiles.keySet()) {
            final String error = quantiles.getString(p);
            check.error(p, error.substring("EXCEPTION: ".length()), () -> inverse.op(Double.parseDouble(p)));
        }
    }
}
