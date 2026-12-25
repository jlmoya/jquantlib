/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.util;

import org.jquantlib.Settings;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.rules.ExternalResource;

/**
 * Runs each test on 16 September 2015, the evaluation date of the C++ test suite, and restores the previous date.
 * <p>
 * Many C++ tests take today's date from the settings. Their expected values and tolerances hold for that date.
 */
public class CppEvaluationDate extends ExternalResource {

    private Date previous;

    @Override
    protected void before() {
        previous = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
    }

    @Override
    protected void after() {
        new Settings().setEvaluationDate(previous);
    }
}
