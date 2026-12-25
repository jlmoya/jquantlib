/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.
 */

package org.jquantlib.testsuite.util;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.jquantlib.JQuantLib;
import org.jquantlib.QL;
import org.junit.After;
import org.junit.Test;
import org.slf4j.helpers.NOPLogger;

/**
 * Counterpart of {@code test-suite/tracing.cpp}. C++ writes traces with macros that are switched on and off; here
 * {@link QL#trace(String)} writes to the logger given to {@link JQuantLib}, or to the error stream without one.
 */
public class TracingTest {

    private final PrintStream err = System.err;

    @After
    public void restore() {
        System.setErr(err);
        JQuantLib.setLogger(null);
    }

    private static String trace(final boolean enable) {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        JQuantLib.setLogger(enable ? null : NOPLogger.NOP_LOGGER);
        System.setErr(new PrintStream(output, true, StandardCharsets.UTF_8));
        QL.trace("i = 42");
        return output.toString(StandardCharsets.UTF_8);
    }

    /** Port of {@code tracing.cpp::testOutput}. */
    @Test
    public void testOutput() {
        assertEquals("", trace(false));
        assertEquals("TRACE: i = 42\n", trace(true));
    }
}
