/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.statistics;

import static org.junit.Assert.assertThrows;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.statistics.IncrementalStatistics;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Incremental statistics of few, constant and unweighted samples, and of samples far from zero. Reference:
 * {@code migration-harness/cpp/probes/math/statistics/incremental_statistics_probe.cpp}.
 */
public class IncrementalStatisticsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("math/statistics/incremental_statistics");
    private static final Map<String, ToDoubleFunction<IncrementalStatistics>> RESULTS = new LinkedHashMap<>();

    static {
        RESULTS.put("samples", IncrementalStatistics::samples);
        RESULTS.put("weightSum", IncrementalStatistics::weightSum);
        RESULTS.put("downsideSamples", IncrementalStatistics::downsideSamples);
        RESULTS.put("downsideWeightSum", IncrementalStatistics::downsideWeightSum);
        RESULTS.put("mean", IncrementalStatistics::mean);
        RESULTS.put("variance", IncrementalStatistics::variance);
        RESULTS.put("standardDeviation", IncrementalStatistics::standardDeviation);
        RESULTS.put("errorEstimate", IncrementalStatistics::errorEstimate);
        RESULTS.put("skewness", IncrementalStatistics::skewness);
        RESULTS.put("kurtosis", IncrementalStatistics::kurtosis);
        RESULTS.put("min", IncrementalStatistics::min);
        RESULTS.put("max", IncrementalStatistics::max);
        RESULTS.put("downsideVariance", IncrementalStatistics::downsideVariance);
        RESULTS.put("downsideDeviation", IncrementalStatistics::downsideDeviation);
    }

    private final CppComparison comparison = new CppComparison();

    @Test
    public void matchesCpp() {
        for (final String name : REFERENCE.caseNames()) {
            if (name.equals("negative weight")) {
                continue;
            }
            final JSONObject inputs = REFERENCE.getCase(name).inputs();
            final IncrementalStatistics java = new IncrementalStatistics();
            if (name.equals("reset")) {
                java.add(-3.0);
                java.reset();
            }
            java.addSequence(CppComparison.numbers(inputs.getJSONArray("x")),
                    CppComparison.numbers(inputs.getJSONArray("w")));
            final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
            comparison.same("results", RESULTS.keySet(), cpp.keySet());
            for (final String result : cpp.keySet()) {
                compare(name + ", " + result, java, RESULTS.get(result), cpp.get(result));
            }
        }
        comparison.verify();
    }

    @Test
    public void negativeWeight() {
        comparison.same("message", assertThrows(LibraryException.class,
                () -> new IncrementalStatistics().add(1.0, -0.5)).getMessage(),
                REFERENCE.getCase("negative weight").expectedString());
        comparison.verify();
    }

    private void compare(final String what, final IncrementalStatistics java,
            final ToDoubleFunction<IncrementalStatistics> result, final Object cpp) {
        if (cpp instanceof JSONObject) {
            Object message;
            try {
                message = result.applyAsDouble(java);
            } catch (final LibraryException e) {
                message = e.getMessage();
            }
            comparison.same(what, message, ((JSONObject) cpp).getString("error"));
        } else {
            comparison.relative(what, result.applyAsDouble(java), CppComparison.number(cpp), 1.0e-12);
        }
    }
}
