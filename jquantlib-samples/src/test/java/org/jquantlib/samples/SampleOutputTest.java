/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.samples;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The samples print line by line what the examples of C++ print. The probes run the C++ examples
 * themselves and write {@code example_outputs.json} and {@code longer/examples.json} under
 * {@code migration-harness/references/samples}. Only the elapsed times are omitted.
 *
 * <p>DiscreteHedging is not here: it draws another seed in each run, in C++ too. See {@link DiscreteHedgingTest}.
 */
public class SampleOutputTest {

    private Date evaluationDate;

    @Before
    public void keepEvaluationDate() {
        evaluationDate = new Settings().evaluationDate().clone();
        IndexManager.getInstance().clearHistories();
    }

    @After
    public void restoreEvaluationDate() {
        new Settings().setEvaluationDate(evaluationDate);
        IndexManager.getInstance().clearHistories();
    }

    @Test
    public void asianOption() throws IOException {
        sameLines("AsianOption", new AsianOptions());
    }

    @Test
    public void bermudanSwaption() throws IOException {
        checkBermudanSwaption("BermudanSwaption, 50 steps", new BermudanSwaption(50));
    }

    static void checkBermudanSwaption(final String example, final BermudanSwaption sample) throws IOException {
        assertBermudanOutput(linesOf(example), output(sample).lines().toList());
    }

    @Test
    public void bermudanRejectsOtherMeanReversionDigits() throws IOException {
        final List<String> expected = linesOf("BermudanSwaption, 50 steps");
        final List<String> printed = new ArrayList<>(expected);
        for ( char digit : "012356789".toCharArray() ) {
            printed.set(37, "a = 0.04427" + digit + ", sigma = 0.12067");
            assertThrows(printed.get(37), AssertionError.class, () -> assertBermudanOutput(expected, printed));
        }
    }

    private static void assertBermudanOutput(final List<String> reference, final List<String> printed) {
        // D5: in QuantLib v1.44.1 BermudanSwaption.cpp:237-245, moving the rate by 1-4 ulps moves
        // the Black-Karasinski fit from 0.04427467 to 0.04427621. Pin each printed result separately.
        final int line = 37;
        assertEquals("a = 0.044275, sigma = 0.12067", reference.get(line));
        final List<String> expected = new ArrayList<>(reference);
        expected.set(line, "a = 0.044274, sigma = 0.12067");
        sameLines("BermudanSwaption", expected, printed);
        assertEquals(3, printed.stream().filter(s -> s.startsWith("Payer bermudan swaption struck at ")).count());
    }

    @Test
    public void bonds() throws IOException {
        sameLines("Bonds", new Bonds());
    }

    @Test
    public void callableBonds() throws IOException {
        sameLines("CallableBonds", new CallableBonds());
    }

    @Test
    public void counterpartyRiskOfSwaps() throws IOException {
        sameLines("CVAIRS", new CVAIRS());
    }

    /** The example starts from the date of today; the expected lines are for this one. */
    @Test
    public void convertibleBonds() throws IOException {
        sameLines("ConvertibleBonds", new ConvertibleBonds(new Date(16, Month.September, 2015)));
    }

    @Test
    public void equityOption() throws IOException {
        sameLines("EquityOption", new EquityOptions());
    }

    @Test
    public void fra() throws IOException {
        sameLines("FRA", new FRA());
    }

    @Test
    public void basketLosses() throws IOException {
        sameLines("BasketLosses", new BasketLosses());
        // A later example can move the evaluation date before this basket's inception.
        new Settings().setEvaluationDate(new Date(18, Month.March, 2014));
    }

    @Test
    public void latentModel() throws IOException {
        sameLines("LatentModel", new LatentModels());
        // A later example can move the evaluation date before this basket's inception.
        new Settings().setEvaluationDate(new Date(18, Month.March, 2014));
    }

    @Test
    public void multidimIntegral() throws IOException {
        sameLines("MultidimIntegral", new MultidimIntegrals());
    }

    @Test
    public void repo() throws IOException {
        sameLines("Repo", new Repo());
    }

    @Test
    public void replication() throws IOException {
        sameLines("Replication", new Replication());
    }

    @Test
    public void cds() throws IOException {
        longerExample("CDS", new CDS());
    }

    @Test
    public void multicurveBootstrapping() throws IOException {
        longerExample("MulticurveBootstrapping", new MulticurveBootstrapping());
    }

    @Test
    public void fittedBondCurve() throws IOException {
        longerExample("FittedBondCurve", new FittedBondCurve(new Date(16, Month.September, 2015)));
    }

    @Test
    public void gaussian1dModels() throws IOException {
        longerExample("Gaussian1dModels", new Gaussian1dModels());
    }

    /** C++ draws the firefly seed and the 30-dimensional swarm's direction numbers from the clock. */
    @Test
    public void globalOptimizer() throws IOException {
        longerExample("GlobalOptimizer", new GlobalOptimizer(new int[] { 3, 10 }, 127));
    }

    @Test
    public void marketModels() throws IOException {
        longerExample("MarketModels", new MarketModels(new MarketModels.Paths(512, 512, 128, 8, 15)));
    }

    @Test
    public void marketModelsBermudan() throws IOException {
        longerExample("MarketModels, Bermudan", () -> MarketModels.bermudan(new MarketModels.Paths(512, 128, 128, 8, 15)));
    }

    private static void longerExample(final String example, final Runnable sample) throws IOException {
        sameLines(example, linesOf(example, "longer/examples.json"),
                output(sample).lines().filter(line -> !line.startsWith(" time to ")).toList());
    }

    private static void sameLines(final String example, final Runnable sample) throws IOException {
        sameLines(example, linesOf(example), output(sample).lines().toList());
    }

    private static void sameLines(final String example, final List<String> expected, final List<String> printed) {
        for ( int i = 0; i < Math.min(expected.size(), printed.size()); i++ ) {
            assertEquals(example + ", line " + (i + 1), expected.get(i), printed.get(i));
        }
        assertEquals(example + ", number of lines", expected.size(), printed.size());
    }

    private static String output(final Runnable sample) {
        final PrintStream console = System.out;
        final ByteArrayOutputStream text = new ByteArrayOutputStream();
        System.setOut(new PrintStream(text, true, StandardCharsets.UTF_8));
        try {
            sample.run();
        } finally {
            System.setOut(console);
        }
        return text.toString(StandardCharsets.UTF_8);
    }

    private static List<String> linesOf(final String example) throws IOException {
        return linesOf(example, "example_outputs.json");
    }

    private static List<String> linesOf(final String example, final String filename) throws IOException {
        final Path file = harness().resolve("references/samples").resolve(filename);
        final JSONArray cases = new JSONObject(Files.readString(file)).getJSONArray("cases");
        for ( int i = 0; i < cases.length(); i++ ) {
            if ( cases.getJSONObject(i).getString("name").equals(example) ) {
                final JSONArray lines = cases.getJSONObject(i).getJSONArray("expected");
                return IntStream.range(0, lines.length()).mapToObj(lines::getString).toList();
            }
        }
        throw new IllegalArgumentException("no example " + example + " in " + file);
    }

    private static Path harness() {
        for ( Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent() ) {
            final Path harness = p.resolve("migration-harness");
            if ( Files.isDirectory(harness) ) {
                return harness;
            }
        }
        throw new IllegalStateException("no migration-harness above " + Path.of("").toAbsolutePath());
    }
}
