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

package org.jquantlib.testsuite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.concurrent.atomic.AtomicInteger;

import org.jquantlib.QL;
import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.Test;

/** Java port of QuantLib v1.44.1 test-suite/settings.cpp. */
public class SettingsTest {

    public SettingsTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    @Test
    public void testEvaluationDateHandling() {
        QL.info("Testing evaluation-date handling...");

        try (SavedSettings backup = new SavedSettings()) {
            new Settings().resetEvaluationDate();

            final Date today = Date.todaysDate();
            final Date evaluationDate = new Settings().evaluationDate();
            assertTrue(evaluationDate.equals(today) || evaluationDate.equals(Date.todaysDate()));

            final Date explicitDate = new Date(18, Month.July, 2026);
            new Settings().setEvaluationDate(explicitDate);
            assertEquals(explicitDate, new Settings().evaluationDate());
        }
    }

    @Test
    public void testNotificationsOnDateChange() {
        QL.info("Testing notifications on evaluation-date change...");

        // the dates of C++ built with QL_HIGH_RESOLUTION_DATE
        final Date d1 = new Date(11, Month.February, 2021, 9, 17, 0);
        final Date d2 = new Date(11, Month.February, 2021, 10, 21, 0);

        // Save and restore evaluation date to avoid side-effects
        final Date saved = new Settings().evaluationDate().clone();
        try {
            new Settings().setEvaluationDate(d1);

            final Flag flag = new Flag();
            new Settings().evaluationDate().addObserver(flag);

            // Set to same date — no notification expected.
            new Settings().setEvaluationDate(d1);
            if (flag.isUp()) {
                fail("unexpected notification");
            }

            // Set to different date — notification expected.
            new Settings().setEvaluationDate(d2);
            if (!flag.isUp()) {
                fail("missing notification");
            }

            // and between days
            flag.lower();
            new Settings().setEvaluationDate(new Date(12, Month.February, 2021));
            if (!flag.isUp()) {
                fail("missing notification");
            }
        } finally {
            new Settings().setEvaluationDate(saved);
        }
    }

    @Test
    public void keptDateDoesNotFollowTheSettings() {
        final Date first = new Date(11, Month.February, 2021);
        final Date second = new Date(12, Month.February, 2021);
        final Date returned = new Settings().setEvaluationDate(first);
        final Date kept = new Settings().evaluationDate();
        new Settings().setEvaluationDate(second);
        assertEquals(first, kept);
        assertEquals(first, returned);
        assertEquals(second, new Settings().evaluationDate());
    }

    @Test
    public void changingADateCopyDoesNotNotifyEvaluationDateObservers() {
        final Settings settings = new Settings();
        try (SavedSettings saved = new SavedSettings()) {
            final Date original = new Date(4, Month.January, 2025, 23, 30, 0, 123, 456);
            final Date returned = settings.setEvaluationDate(original);
            final Date copy = settings.evaluationDate();
            final AtomicInteger updates = new AtomicInteger();
            final Observer counter = updates::incrementAndGet;
            returned.addObserver(counter);
            try {
                assertSame(copy, copy.addAssign(1));
                assertTrue(copy.equalsExact(original.add(1)));
                assertTrue(settings.evaluationDate().equalsExact(original));
                assertEquals(0, updates.get());

                copy.subAssign(1);
                final Period hour = new Period(1, TimeUnit.Hours);
                returned.addAssign(hour);
                assertTrue(returned.equalsExact(original.add(hour)));
                returned.subAssign(hour);
                assertTrue(returned.equalsExact(original));
                assertTrue(copy.equalsExact(original));
                final Date clone = copy.clone();
                assertTrue(clone.equalsExact(original));
                clone.addAssign(1);
                assertTrue(settings.evaluationDate().equalsExact(original));
                assertEquals(0, updates.get());

                settings.setEvaluationDate(clone);
                assertEquals(1, updates.get());
                copy.deleteObserver(counter);
                settings.setEvaluationDate(original);
                assertEquals(1, updates.get());
            } finally {
                returned.deleteObserver(counter);
            }
        }
    }

    @Test
    public void failedDateNotificationStopsRestorationBeforeTheFlags() {
        checkFailedRestoration(() -> { throw new IllegalStateException("refused"); });
    }

    @Test
    public void nonStandardObserverFailureAlsoStopsRestoration() {
        checkFailedRestoration(() -> { throw new AssertionError("observer failure"); });
    }

    private static void checkFailedRestoration(final Observer failure) {
        final Settings settings = new Settings();
        final Date before = new Date(4, Month.January, 2025);
        final AtomicInteger calls = new AtomicInteger();
        final Observer observer = () -> {
            calls.incrementAndGet();
            failure.update();
        };
        try (SavedSettings original = new SavedSettings()) {
            settings.setEvaluationDate(before);
            settings.setIncludeReferenceDateEvents(false);
            settings.setIncludeTodaysCashFlows(null);
            settings.setEnforcesTodaysHistoricFixings(false);
            try (SavedSettings saved = new SavedSettings()) {
                settings.setEvaluationDate(before.sub(1));
                settings.setIncludeReferenceDateEvents(true);
                settings.setIncludeTodaysCashFlows(true);
                settings.setEnforcesTodaysHistoricFixings(true);
                settings.evaluationDate().addObserver(observer);
            } finally {
                settings.evaluationDate().deleteObserver(observer);
            }
            assertEquals(1, calls.get());
            assertEquals(before, settings.evaluationDate());
            assertTrue(settings.includeReferenceDateEvents());
            assertEquals(Boolean.TRUE, settings.includeTodaysCashFlows());
            assertTrue(settings.isEnforcesTodaysHistoricFixings());
        }
    }

    @Test
    public void failedRestorationLeavesTheScopeFailureIntact() {
        final Settings settings = new Settings();
        final AssertionError failure = new AssertionError("scope failure");
        final Observer observer = () -> { throw new IllegalStateException("refused"); };
        try {
            final AssertionError thrown = assertThrows(AssertionError.class, () -> {
                try (SavedSettings saved = new SavedSettings()) {
                    settings.setEvaluationDate(settings.evaluationDate().sub(1));
                    settings.evaluationDate().addObserver(observer);
                    throw failure;
                }
            });
            assertSame(failure, thrown);
            assertEquals(0, thrown.getSuppressed().length);
        } finally {
            settings.evaluationDate().deleteObserver(observer);
        }
    }

    @Test
    public void fatalErrorDuringRestorationPropagates() {
        final Settings settings = new Settings();
        final StackOverflowError fatal = new StackOverflowError();
        final Observer observer = () -> { throw fatal; };
        try {
            final SavedSettings saved = new SavedSettings();
            settings.setEvaluationDate(settings.evaluationDate().sub(1));
            settings.evaluationDate().addObserver(observer);
            assertSame(fatal, assertThrows(StackOverflowError.class, saved::close));
        } finally {
            settings.evaluationDate().deleteObserver(observer);
        }
    }

    @Test
    public void savedSettings() {
        final Settings settings = new Settings();
        final Date before = new Date(11, Month.February, 2021);
        settings.setEvaluationDate(before);
        settings.setIncludeTodaysCashFlows(null);
        try (SavedSettings saved = new SavedSettings()) {
            settings.setEvaluationDate(before.add(1));
            settings.setIncludeReferenceDateEvents(true);
            settings.setIncludeTodaysCashFlows(true);
            settings.setEnforcesTodaysHistoricFixings(true);
        }
        assertEquals(before, settings.evaluationDate());
        assertFalse(settings.includeReferenceDateEvents());
        assertNull(settings.includeTodaysCashFlows());
        assertFalse(settings.isEnforcesTodaysHistoricFixings());
    }

    /**
     * The date that is left behind, and who hears of it. A date that was not set is not set afterwards: anchoring it is
     * a change. Reference: {@code migration-harness/cpp/probes/patterns/saved_settings_probe.cpp}.
     */
    @Test
    public void savedSettingsGiveBackTheDateAsItWasSet() {
        final ReferenceReader reference = ReferenceReader.load("patterns/saved_settings");
        final Settings settings = new Settings();
        assertEquals(18, reference.caseNames().size());
        for (final String name : reference.caseNames()) {
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            settings.resetEvaluationDate();
            change(settings, reference.getCase(name).inputs().getString("before"));
            final AtomicInteger count = new AtomicInteger();
            final Observer counter = count::incrementAndGet;
            settings.evaluationDate().addObserver(counter);
            final int inside;
            try (SavedSettings saved = new SavedSettings()) {
                change(settings, reference.getCase(name).inputs().getString("inside"));
                inside = count.get();
            }
            final int restored = count.get() - inside;
            final Date after = settings.evaluationDate();
            settings.anchorEvaluationDate();

            assertEquals(name + ", notified inside", cpp.getInt("notified inside"), inside);
            assertEquals(name + ", notified by restore", cpp.getInt("notified by restore"), restored);
            assertEquals(name + ", notified by anchor", cpp.getInt("notified by anchor"),
                    count.get() - inside - restored);
            assertEquals(name, cpp.getString("after").startsWith("20") ? date(cpp.getString("after"))
                    : Date.todaysDate(), after);
        }
    }

    private static void change(final Settings settings, final String what) {
        switch (what) {
        case "nothing" -> { }
        case "anchor" -> settings.anchorEvaluationDate();
        case "reset" -> settings.resetEvaluationDate();
        default -> settings.setEvaluationDate(date(what));
        }
    }

    private static Date date(final String what) {
        return switch (what) {
        case "unset" -> new Date();
        case "today" -> Date.todaysDate();
        case "2030-12-02" -> new Date(2, Month.December, 2030);
        case "2031-06-03" -> new Date(3, Month.June, 2031);
        default -> throw new IllegalArgumentException(what);
        };
    }

    @Test
    public void todayWhenNoDateIsSet() {
        final Settings settings = new Settings();
        settings.resetEvaluationDate();
        final Flag flag = new Flag();
        settings.evaluationDate().addObserver(flag);
        assertTrue(settings.evaluationDate().isToday());
        assertFalse("reading the date is not setting it", flag.isUp());
        settings.anchorEvaluationDate();
        assertTrue(settings.evaluationDate().isToday());
        assertTrue(flag.isUp());

        final Date set = new Date(11, Month.February, 2021);
        settings.setEvaluationDate(set);
        settings.anchorEvaluationDate();
        assertEquals(set, settings.evaluationDate());
    }
}
