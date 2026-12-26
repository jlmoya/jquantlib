/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.testsuite.util;

import java.time.LocalDate;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import org.jquantlib.Settings;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.time.Date;
import org.jquantlib.util.Observer;
import org.junit.runner.Description;
import org.junit.runner.notification.RunListener;

/**
 * Clears global state after every test, as {@code TopLevelFixture} does in the C++ test suite: index fixings, exchange
 * rates and settings.
 * <p>
 * Without it a test sees whatever earlier tests left behind, so the result depends on the order in which Surefire
 * finds the classes. That order differs between macOS and Linux. Registered in {@code jquantlib/pom.xml}.
 */
public class GlobalStateListener extends RunListener {

    private Runnable restoreSettings;
    private final Set<Observer> existing = Collections.newSetFromMap(new IdentityHashMap<>());

    @Override
    public void testStarted(final Description description) {
        existing.clear();
        existing.addAll(new Settings().evaluationDate().getObservers());
    }

    @Override
    public void testRunStarted(final Description description) {
        final Settings settings = new Settings();
        final Date evaluationDate = startDate();
        settings.setEvaluationDate(new Date(evaluationDate.serialNumber()));
        final boolean extraSafetyChecks = settings.isExtraSafetyChecks();
        final boolean useIndexedCoupon = settings.isUseIndexedCoupon();
        final boolean todaysHistoricFixings = settings.isEnforcesTodaysHistoricFixings();
        final boolean halley = settings.isRefineHighPrecisionUsingHalleysMethod();
        final boolean referenceDateEvents = settings.includeReferenceDateEvents();
        final Boolean todaysCashFlows = settings.includeTodaysCashFlows();
        restoreSettings = () -> {
            settings.setExtraSafetyChecks(extraSafetyChecks);
            settings.setUseIndexedCoupon(useIndexedCoupon);
            settings.setEnforcesTodaysHistoricFixings(todaysHistoricFixings);
            settings.setRefineHighPrecisionUsingHalleysMethod(halley);
            settings.setIncludeReferenceDateEvents(referenceDateEvents);
            settings.setIncludeTodaysCashFlows(todaysCashFlows);
            // last: this notifies observers, and one left over from a finished test may throw
            settings.setEvaluationDate(new Date(evaluationDate.serialNumber()));
        };
    }

    /**
     * The evaluation date of the C++ test suite (quantlibglobalfixture.cpp), so that no test fails one day because an
     * option has expired. The system property {@code ql.test.date} gives another one: {@code YYYY-MM-DD} or
     * {@code today}.
     */
    private static Date startDate() {
        final String date = System.getProperty("ql.test.date", "2015-09-16");
        if ("today".equals(date)) {
            return Date.todaysDate();
        }
        final LocalDate d = LocalDate.parse(date);
        return new Date(d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    @Override
    public void testFinished(final Description description) {
        // C++ destroys the local fixtures before restoring the evaluation date. A weak reference
        // can survive until the next collection in Java. Detach just this test's subscriptions
        // after its teardown, keeping any observers that were present when the test started.
        final Date today = new Settings().evaluationDate();
        for (final Observer observer : today.getObservers()) {
            if (!existing.contains(observer)) {
                today.deleteObserver(observer);
            }
        }
        existing.clear();
        IndexManager.getInstance().clearHistories();
        ExchangeRateManager.getInstance().clear();
        try {
            restoreSettings.run();
        } catch (final RuntimeException e) {
            // C++ ~SavedSettings ignores this too; the date itself is already set
        }
    }
}
