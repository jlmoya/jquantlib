/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.samples;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.statistics.Statistics;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.samples.util.ReplicationError;
import org.jquantlib.samples.util.ReplicationPathPricer;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class DiscreteHedgingProbeTest {

    private static final double MATURITY = 1.0 / 12.0;

    private static JSONArray cases() throws IOException {
        for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
            final Path file = p.resolve("migration-harness/references/samples/discrete_hedging.json");
            if (Files.isRegularFile(file)) {
                final JSONObject probe = new JSONObject(Files.readString(file));
                assertEquals("samples/discrete_hedging", probe.getString("test_group"));
                return probe.getJSONArray("cases");
            }
        }
        throw new IOException("missing discrete hedging reference");
    }

    private static void compare(final JSONObject cpp, final String key, final double actual) {
        final double expected = cpp.getDouble(key);
        assertEquals(key, expected, actual, Math.max(1e-14, 1e-12 * Math.abs(expected)));
    }

    private static void refused(final JSONObject cpp, final String key, final double strike, final double r,
            final double maturity, final double vol) {
        assertEquals(cpp.getString(key), assertThrows(LibraryException.class,
                () -> new ReplicationPathPricer(Option.Type.Call, strike, r, maturity, vol)).getMessage());
    }

    @Test
    public void replication() throws IOException {
        try (final SavedSettings saved = new SavedSettings()) {
            new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
            final ReplicationError error = new ReplicationError(Option.Type.Call, MATURITY, 100, 100, 0.20, 0.05);
            final JSONArray rows = cases();
            assertEquals(4, rows.length());
            for (final Object item : rows) {
                final JSONObject row = (JSONObject) item;
                final JSONObject cpp = row.getJSONObject("expected");
                switch (row.getString("name")) {
                    case "option" -> {
                        compare(cpp, "value", error.optionValue());
                        final double discount = JQuantMath.exp(-0.05 * MATURITY);
                        final BlackCalculator black = new BlackCalculator(new PlainVanillaPayoff(Option.Type.Call, 100),
                                100 / discount, Math.sqrt(0.20 * 0.20 * MATURITY), discount);
                        compare(cpp, "vega", black.vega(MATURITY));
                    }
                    case "21 trades", "84 trades" -> {
                        final JSONObject in = row.getJSONObject("inputs");
                        final int trades = in.getInt("trades");
                        final Statistics stats = error.simulate(trades, in.getInt("samples"), in.getLong("seed"));
                        compare(cpp, "mean", stats.mean());
                        compare(cpp, "standard deviation", stats.standardDeviation());
                        compare(cpp, "skewness", stats.skewness());
                        compare(cpp, "kurtosis", stats.kurtosis());
                        compare(cpp, "formula", error.theoreticalStandardDeviation(trades));
                    }
                    case "refused" -> {
                        refused(cpp, "strike", 0, 0.05, MATURITY, 0.2);
                        refused(cpp, "rate", 100, -0.01, MATURITY, 0.2);
                        refused(cpp, "maturity", 100, 0.05, 0, 0.2);
                        refused(cpp, "volatility", 100, 0.05, MATURITY, -0.1);
                    }
                    default -> throw new AssertionError(row);
                }
            }
        }
    }
}
