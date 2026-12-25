/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.processes;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Joint density of the logarithm of the spot and the variance. Reference:
 * {@code migration-harness/cpp/probes/processes/heston_pdf_probe.cpp}.
 */
public class HestonProcessPdfReferenceTest {

    private static final Date TODAY = new Date(15, Month.May, 2026);

    private static Handle<YieldTermStructure> curve(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    @Test
    public void density() {
        final JSONArray rows = (JSONArray) ReferenceReader.load("processes/heston_pdf").getCase("pdf").expectedRaw();
        final List<String> failures = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            final JSONObject row = rows.getJSONObject(i);
            final double v0 = row.getDouble("v0");
            final HestonProcess process = new HestonProcess(curve(0.03), curve(0.01),
                    new Handle<Quote>(new SimpleQuote(100.0)), v0, row.getDouble("kappa"), v0, row.getDouble("sigma"),
                    -0.5);
            final double x = row.getDouble("x");
            final double v = row.getDouble("v");
            final double t = row.getDouble("t");
            // C++ moves by up to 5e-12 when v0 changes by its last bit
            final double pdf = process.pdf(x, v, t);
            final double pdfWithEps = process.pdf(x, v, t, 1.0e-5);
            if (!Tolerance.loose(pdf, row.getDouble("pdf"))) {
                failures.add(row + ": " + pdf);
            }
            if (!Tolerance.loose(pdfWithEps, row.getDouble("pdfWithEps"))) {
                failures.add(row + ", with eps: " + pdfWithEps);
            }
        }
        assertEquals(failures.size() + " differ: " + failures, 0, failures.size());
        assertEquals(20, rows.length());
    }
}
