/*
 Copyright (C) 2007 Richard Gomes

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

package org.jquantlib;

import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Date;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.TreeMap;

/**
 * Settings for the application.
 * <p>
 * This class aggregates mutable values which have life cycle of a certain operation or sequence of operations defined
 * by the enclosing thread.
 *
 * @author Richard Gomes
 * @see ThreadLocal
 */
public class Settings {


    /**
     * Set this if extra safety checks should be performed. This can degrade performance. It is off unless set, as in
     * the usual build of C++, which does not define QL_EXTRA_SAFETY_CHECKS.
     */
    private static final String EXTRA_SAFETY_CHECKS = "EXTRA_SAFETY_CHECKS";

    /**
     * Define this to use indexed coupons instead of par coupons in floating legs.
     */
    private static final String USE_INDEXED_COUPON = "USE_INDEXED_COUPON";

    /**
     * ENFORCE_TODAYS_HISTORIC_FIXINGS
     */
    private static final String ENFORCES_TODAYS_HISTORIC_FIXINGS = "ENFORCES_TODAYS_HISTORIC_FIXINGS";

    /**
     * Mirrors C++ {@code Settings::includeReferenceDateEvents()} (settings.hpp v1.42.1 lines 95-96, 113). When
     * {@code true}, an {@link org.jquantlib.cashflow.Event} occurring on the reference date is treated as <em>not
     * yet</em> happened (i.e., still pending). Default is {@code false}, matching C++.
     */
    private static final String INCLUDE_REFERENCE_DATE_EVENTS = "INCLUDE_REFERENCE_DATE_EVENTS";

    /**
     * Mirrors C++ {@code Settings::includeTodaysCashFlows()} (settings.hpp v1.42.1 lines 105-106, 114). Java's nullable
     * {@link Boolean} corresponds to C++ {@code ext::optional<bool>}: {@code null} means unset (no override),
     * {@code true}/{@code false} apply the override at the evaluation date. Default is {@code null} (unset), matching
     * C++ default-constructed {@code optional}.
     */
    private static final String INCLUDE_TODAYS_CASHFLOWS = "INCLUDE_TODAYS_CASHFLOWS";

    /**
     * The relative error of the approximation has absolute value less than 1.15e-9. One iteration of Halley's rational
     * method (third order) gives full machine precision.
     */
    private static final String REFINE_TO_FULL_MACHINE_PRECISION_USING_HALLEYS_METHOD = "REFINE_TO_FULL_MACHINE_PRECISION_USING_HALLEYS_METHOD";

    /**
     * Changes the value of field evaluationDate.
     * <p>
     * Notice that a successful change of evaluationDate notifies all its listeners.
     */
    private static final String EVALUATION_DATE = "EVALUATION_DATE";
    private static final ThreadAttributes attrs = new ThreadAttributes();

    public boolean isExtraSafetyChecks() {
        final Object var = attrs.get().get(EXTRA_SAFETY_CHECKS);
        return var != null && (Boolean) var;
    }

    public void setExtraSafetyChecks(final boolean extraSafetyChecks) {
        attrs.get().put(EXTRA_SAFETY_CHECKS, extraSafetyChecks);
    }

    public boolean isUseIndexedCoupon() {
        final Object var = attrs.get().get(USE_INDEXED_COUPON);
        return var != null && (Boolean) var;
    }

    public void setUseIndexedCoupon(final boolean todaysPayments) {
        attrs.get().put(USE_INDEXED_COUPON, todaysPayments);
    }

    public boolean isEnforcesTodaysHistoricFixings() {
        final Object var = attrs.get().get(ENFORCES_TODAYS_HISTORIC_FIXINGS);
        return var != null && (Boolean) var;
    }

    public void setEnforcesTodaysHistoricFixings(final boolean enforceTodaysHistoricFixings) {
        attrs.get().put(ENFORCES_TODAYS_HISTORIC_FIXINGS, enforceTodaysHistoricFixings);
    }

    public boolean isRefineHighPrecisionUsingHalleysMethod() {
        final Object var = attrs.get().get(REFINE_TO_FULL_MACHINE_PRECISION_USING_HALLEYS_METHOD);
        return var != null && (Boolean) var;
    }

    public void setRefineHighPrecisionUsingHalleysMethod(final boolean refineToFullMachinePrecisionUsingHalleysMethod) {
        attrs.get().put(REFINE_TO_FULL_MACHINE_PRECISION_USING_HALLEYS_METHOD,
                refineToFullMachinePrecisionUsingHalleysMethod);
    }

    /**
     * Mirrors C++ {@code Settings::includeReferenceDateEvents() const} (settings.hpp v1.42.1 line 96).
     *
     * @return whether events occurring on the reference date should be considered as not-yet-happened. Default is
     * {@code false}.
     */
    public boolean includeReferenceDateEvents() {
        final Object v = attrs.get().get(INCLUDE_REFERENCE_DATE_EVENTS);
        return v != null && (Boolean) v;
    }

    /**
     * Mirrors C++ {@code Settings::includeReferenceDateEvents()} (mutable reference, settings.hpp v1.42.1 line 95).
     * Java exposes this as a fluent setter returning {@code this} for chaining.
     */
    public Settings setIncludeReferenceDateEvents(final boolean v) {
        attrs.get().put(INCLUDE_REFERENCE_DATE_EVENTS, v);
        return this;
    }

    /**
     * Mirrors C++ {@code Settings::includeTodaysCashFlows() const} (settings.hpp v1.42.1 line 106). Returns
     * {@code null} when unset (Java's nullable {@link Boolean} = C++ {@code ext::optional<bool>}).
     */
    public Boolean includeTodaysCashFlows() {
        return (Boolean) attrs.get().get(INCLUDE_TODAYS_CASHFLOWS);
    }

    /**
     * Mirrors C++ {@code Settings::includeTodaysCashFlows()} (mutable reference, settings.hpp v1.42.1 line 105). Pass
     * {@code null} to unset (equivalent to assigning {@code ext::nullopt} in C++).
     */
    public Settings setIncludeTodaysCashFlows(final Boolean v) {
        if ( v == null ) {
            attrs.get().remove(INCLUDE_TODAYS_CASHFLOWS);
        } else {
            attrs.get().put(INCLUDE_TODAYS_CASHFLOWS, v);
        }
        return this;
    }

    /**
     * @return the value of field evaluationDate
     */
    public Date evaluationDate() {
        return proxy().value();
    }

    //
    // private inner classes
    //

    /**
     * Changes the value of field evaluationDate.
     *
     * <p>
     * Notice that a successful change of evaluationDate notifies all its listeners.
     */
    public Date setEvaluationDate(final Date evaluationDate) {
        proxy().assign(evaluationDate);
        return evaluationDate();
    }

    /** Sets today's date when no date was set, so that the evaluation date does not change at midnight. */
    public void anchorEvaluationDate() {
        if ( proxy().isNull() ) {
            setEvaluationDate(Date.todaysDate());
        }
    }

    /** The evaluation date is today's date again and changes at midnight. */
    public void resetEvaluationDate() {
        setEvaluationDate(new Date());
    }

    /** The date that was set, a null date if none was: C++ {@code evaluationDate().value()}. */
    Date evaluationDateAsSet() {
        return proxy().clone();
    }

    private static DateProxy proxy() {
        return (DateProxy) attrs.get().get(EVALUATION_DATE);
    }

    //
    // Settings employs a ThreadLocal object in order to keep thread dependent data.
    // In spite <code>attrs</code> seems to be static and, for this reason, contain the same contents whatever
    // thread employs it, actually what happens is that ThreadLocal internally organized data using a thread id
    // or something like this as a key, in order to obtain thread dependent data.
    // So, what we do below is the initialization of this map, which means to say we are assigning default
    // values to these attributes. Every thread has freedom to change these attributes and can be sure that
    // no other thread will be affected bythese changes.
    // [Richard Gomes]
    //
    private static class ThreadAttributes extends ThreadLocal< Map< String, Object > > {
        @Override
        public Map< String, Object > initialValue() {
            final Map< String, Object > map = new TreeMap<>();
            map.put(ENFORCES_TODAYS_HISTORIC_FIXINGS, false);
            map.put(EXTRA_SAFETY_CHECKS, false);
            map.put(USE_INDEXED_COUPON, false);
            map.put(REFINE_TO_FULL_MACHINE_PRECISION_USING_HALLEYS_METHOD, false);
            map.put(EVALUATION_DATE, new DateProxy());
            // C++-aligned defaults (settings.hpp v1.42.1 lines 113-114):
            //   includeReferenceDateEvents_ = false
            //   includeTodaysCashFlows_ = ext::optional<bool>{} (unset)
            map.put(INCLUDE_REFERENCE_DATE_EVENTS, false);
            // Note: INCLUDE_TODAYS_CASHFLOWS is intentionally NOT pre-set —
            // missing key represents the C++ "ext::nullopt" (unset) default.
            return map;
        }
    }

    //
    // private inner classes
    //

    private static class DateProxy extends Date {

        /**
         * Reflective handle to the private {@code Date.timeOfDayNanos} field,
         * used to propagate intraday metadata (mirrors C++
         * {@code QL_HIGH_RESOLUTION_DATE}) across
         * {@link #assign(Date) DateProxy.assign(Date)} re-anchors. Phase
         * 5e.5b-CFC-d-314 — required so that
         * {@code Settings.evaluationDate() = now_with_intraday} preserves the
         * sub-day component (otherwise C++ test-suite/fdheston.cpp
         * {@code testFdmHestonIntradayPricing} reports constant gamma across
         * all 10 intraday timestamps because the term-structure reference date
         * silently collapses to midnight). Plain reflective access avoids
         * touching {@link Date} itself (a foundation class on a hot path).
         */
        private static final Field TIME_OF_DAY_NANOS_FIELD;

        static {
            try {
                final Field f = Date.class.getDeclaredField("timeOfDayNanos");
                f.setAccessible(true);
                TIME_OF_DAY_NANOS_FIELD = f;
            } catch (final NoSuchFieldException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        // outside world cannot instantiate
        private DateProxy() {
            super();
        }

        /** A copy of the date; who registers with the copy is told when another evaluation date is set. */
        private Date value() /* @ReadOnly */ {
            final DateProxy copy = (DateProxy) clone();
            if ( isNull() ) {
                copy.assign(todaysSerialNumber());
            }
            return copy;
        }

        private void assign(final Date date) {
            // Align with C++ QuantLib v1.42.1 (settings.hpp:141-145):
            // 'if (value() != d) ObservableValue<Date>::operator=(d);'
            // — suppress notifications when assigning the same date.
            //
            // Phase 5e.5b-CFC-d-314: also propagate the intraday
            // timeOfDayNanos payload so that QL_HIGH_RESOLUTION_DATE
            // semantics are preserved across re-anchors. Identity on the
            // C++ side is full date-time (day + hh:mm:ss.SSSS), so the
            // notification guard must compare both components.
            final long newSerial = date.serialNumber();
            final long newTimeOfDay = date.timeOfDayNanos();
            if ( super.serialNumber() == newSerial && super.timeOfDayNanos() == newTimeOfDay ) {
                return;
            }
            super.assign(newSerial);
            try {
                TIME_OF_DAY_NANOS_FIELD.setLong(this, newTimeOfDay);
            } catch (final IllegalAccessException e) {
                throw new RuntimeException(e);
            }
            try {
                super.notifyObservers();
            } catch (final LibraryException e) {
                // C++ throws. Here an object that nobody uses any more, or whose constructor failed, stays registered
                // until it is garbage-collected, and it must not make every later change of the date fail.
                QL.warn(e.getMessage());
            }
        }

    }

}
