/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2009 Roland Lichters
 Copyright (C) 2009 Ferdinando Ametrano
 Copyright (C) 2017 Joseph Jeisman
 Copyright (C) 2017 Fabrice Lecuyer

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Schedule;

import java.util.Arrays;

/**
 * Overnight-indexed swap: fixed leg vs compounded (or simple-averaged) overnight-rate leg.
 * <p>
 * Port of C++ QuantLib v1.44.1 {@code ql/instruments/overnightindexedswap.hpp/cpp} {@code OvernightIndexedSwap}.
 *
 * @author JQuantLib migration team
 * @category instruments
 */
public class OvernightIndexedSwap extends FixedVsFloatingSwap {

    private final OvernightIndex overnightIndex_;
    private final boolean telescopicValueDates_;
    private final RateAveraging.Type averagingMethod_;
    private final int lookbackDays_;
    private final int lockoutDays_;
    private final boolean applyObservationShift_;
    /** {@code null} if the rates are not rounded. */
    private final Integer roundingPrecision_;

    /** Single-schedule constructor: fixed and floating use the same schedule. */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex) {
        this(type, nominal, schedule, fixedRate, fixedDC, schedule, overnightIndex, 0.0, 0,
                BusinessDayConvention.Following, null, false, RateAveraging.Type.Compound);
    }

    /** Single-schedule constructor with spread. */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread) {
        this(type, nominal, schedule, fixedRate, fixedDC, schedule, overnightIndex, spread, 0,
                BusinessDayConvention.Following, null, false, RateAveraging.Type.Compound);
    }

    /**
     * Single-schedule, multi-nominal (amortizing) constructor.
     * <p>Mirror of C++ overload taking {@code std::vector<Real> nominals}
     * (overnightindexedswap.hpp:63-78).
     */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex) {
        this(type, nominals, schedule, fixedRate, fixedDC, nominals, schedule, overnightIndex, 0.0, 0,
                BusinessDayConvention.Following, null, false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0,
                false);
    }

    /** Single-schedule constructor with every argument of C++ but the rounding. */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays, final int lockoutDays,
            final boolean applyObservationShift) {
        this(type, new double[] { nominal }, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays,
                applyObservationShift);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag,
                BusinessDayConvention.Following, new Calendar(), false, RateAveraging.Type.Compound,
                Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                new Calendar(), false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, averagingMethod, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays, final int lockoutDays) {
        this(type, nominal, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays, final int lockoutDays,
            final boolean applyObservationShift, final Integer roundingPrecision) {
        this(type, new double[] { nominal }, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays,
                applyObservationShift, roundingPrecision);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays, final int lockoutDays,
            final boolean applyObservationShift, final Integer roundingPrecision) {
        this(type, nominals, schedule, fixedRate, fixedDC, nominals, schedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays,
                applyObservationShift, roundingPrecision);
    }

    /** Single-schedule, multi-nominal constructor with every argument of C++ but the rounding. */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays, final int lockoutDays,
            final boolean applyObservationShift) {
        this(type, nominals, schedule, fixedRate, fixedDC, nominals, schedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays,
                applyObservationShift);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex,
            final double spread) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, 0);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag,
                BusinessDayConvention.Following);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment, null);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, RateAveraging.Type.Compound);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, averagingMethod, Constants.NULL_NATURAL);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, 0);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] nominals, final Schedule schedule,
            final double fixedRate, final DayCounter fixedDC, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays,
            final int lockoutDays) {
        this(type, nominals, schedule, fixedRate, fixedDC, overnightIndex, spread, paymentLag, paymentAdjustment,
                paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays, false);
    }

    /** Full single-nominal constructor (separate fixed and overnight schedules). */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod) {
        this(type, new double[] { nominal }, fixedSchedule, fixedRate, fixedDC, new double[] { nominal },
                overnightSchedule, overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar,
                telescopicValueDates, averagingMethod, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift, final Integer roundingPrecision) {
        this(type, new double[] { nominal }, fixedSchedule, fixedRate, fixedDC, new double[] { nominal },
                overnightSchedule, overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar,
                telescopicValueDates, averagingMethod, lookbackDays, lockoutDays, applyObservationShift,
                roundingPrecision);
    }

    /**
     * Full single-nominal constructor with lookback / lockout / observation-shift.
     * <p>Mirror of C++ overload taking {@code lookbackDays / lockoutDays /
     * applyObservationShift} (overnightindexedswap.hpp:44-61 and 76-91).
     */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift) {
        this(type, new double[] { nominal }, fixedSchedule, fixedRate, fixedDC, new double[] { nominal },
                overnightSchedule, overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar,
                telescopicValueDates, averagingMethod, lookbackDays, lockoutDays, applyObservationShift);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, 0.0, 0,
                BusinessDayConvention.Following, new Calendar(), false, RateAveraging.Type.Compound,
                Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, 0,
                BusinessDayConvention.Following, new Calendar(), false, RateAveraging.Type.Compound,
                Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, paymentLag,
                BusinessDayConvention.Following, new Calendar(), false, RateAveraging.Type.Compound,
                Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, new Calendar(), false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0,
                false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, false, RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0,
                false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, RateAveraging.Type.Compound,
                Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double nominal, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final Schedule overnightSchedule,
            final OvernightIndex overnightIndex, final double spread, final int paymentLag,
            final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays,
            final int lockoutDays) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDC, overnightSchedule, overnightIndex, spread, paymentLag,
                paymentAdjustment, paymentCalendar, telescopicValueDates, averagingMethod, lookbackDays, lockoutDays,
                false);
    }

    /**
     * Multi-nominal, single-schedule constructor with separate fixed and overnight schedules. Mirrors C++ overload
     * taking {@code std::vector<Real> fixedNominals + std::vector<Real> overnightNominals}
     * (overnightindexedswap.hpp:98-115).
     */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final double[] overnightNominals,
            final Schedule overnightSchedule, final OvernightIndex overnightIndex) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, 0.0, 0, BusinessDayConvention.Following, null, false, RateAveraging.Type.Compound,
                Constants.NULL_NATURAL, 0, false);
    }

    /** Constructor with every argument of C++ but the rounding. */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final double[] overnightNominals,
            final Schedule overnightSchedule, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar, telescopicValueDates,
                averagingMethod, lookbackDays, lockoutDays, applyObservationShift, null);
    }

    /**
     * Constructor with every argument of C++.
     *
     * @param roundingPrecision decimal places, at most 16, that the rate of an overnight coupon is rounded to before its
     *                          amount is calculated; {@code null} for no rounding
     */
    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals, final Schedule fixedSchedule,
            final double fixedRate, final DayCounter fixedDC, final double[] overnightNominals,
            final Schedule overnightSchedule, final OvernightIndex overnightIndex, final double spread,
            final int paymentLag, final BusinessDayConvention paymentAdjustment, final Calendar paymentCalendar,
            final boolean telescopicValueDates, final RateAveraging.Type averagingMethod, final int lookbackDays,
            final int lockoutDays, final boolean applyObservationShift, final Integer roundingPrecision) {
        super(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, new DayCounter(), paymentAdjustment, paymentLag, paymentCalendar);
        this.overnightIndex_ = overnightIndex;
        this.telescopicValueDates_ = telescopicValueDates;
        this.averagingMethod_ = averagingMethod;
        this.lookbackDays_ = lookbackDays;
        this.lockoutDays_ = lockoutDays;
        this.applyObservationShift_ = applyObservationShift;
        this.roundingPrecision_ = roundingPrecision;

        final OvernightLeg leg = new OvernightLeg(floatingSchedule(), overnightIndex_)
                .withNotionals(Arrays.stream(overnightNominals).boxed().toList()).withSpreads(spread)
                .withTelescopicValueDates(telescopicValueDates).withPaymentLag(paymentLag)
                .withPaymentAdjustment(paymentAdjustment)
                .withPaymentCalendar(paymentCalendar().empty() ? floatingSchedule().calendar() : paymentCalendar())
                .withAveragingMethod(averagingMethod_).withLookbackDays(lookbackDays_).withLockoutDays(lockoutDays_)
                .withObservationShift(applyObservationShift_);
        if ( roundingPrecision_ != null ) {
            QL.require(roundingPrecision_ >= 0 && roundingPrecision_ <= 16,
                    "rounding precision (" + roundingPrecision_ + ") must be between 0 and 16");
            leg.withRoundingPrecision(roundingPrecision_);
        }
        setFloatingLeg(leg.leg());
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, 0, BusinessDayConvention.Following, (Calendar) null, false,
                RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, BusinessDayConvention.Following, (Calendar) null, false,
                RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, (Calendar) null, false,
                RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar, false,
                RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar, telescopicValueDates,
                RateAveraging.Type.Compound, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar, telescopicValueDates,
                averagingMethod, Constants.NULL_NATURAL, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar, telescopicValueDates,
                averagingMethod, lookbackDays, 0, false);
    }

    public OvernightIndexedSwap(final VanillaSwap.Type type, final double[] fixedNominals,
            final Schedule fixedSchedule, final double fixedRate, final DayCounter fixedDC,
            final double[] overnightNominals, final Schedule overnightSchedule, final OvernightIndex overnightIndex,
            final double spread, final int paymentLag, final BusinessDayConvention paymentAdjustment,
            final Calendar paymentCalendar, final boolean telescopicValueDates,
            final RateAveraging.Type averagingMethod, final int lookbackDays, final int lockoutDays) {
        this(type, fixedNominals, fixedSchedule, fixedRate, fixedDC, overnightNominals, overnightSchedule,
                overnightIndex, spread, paymentLag, paymentAdjustment, paymentCalendar, telescopicValueDates,
                averagingMethod, lookbackDays, lockoutDays, false);
    }

    //
    // public inspectors
    //

    /**
     * Joint payment frequency: the higher one of the fixed schedule and the overnight schedule.
     */
    public Frequency paymentFrequency() {
        final Frequency f1 = fixedSchedule().tenor().frequency();
        final Frequency f2 = floatingSchedule().tenor().frequency();
        return f1.toInteger() >= f2.toInteger() ? f1 : f2;
    }

    public double[] overnightNominals() {
        return floatingNominals();
    }

    public Schedule overnightSchedule() {
        return floatingSchedule();
    }

    public OvernightIndex overnightIndex() {
        return overnightIndex_;
    }

    public Leg overnightLeg() {
        return floatingLeg();
    }

    public boolean telescopicValueDates() {
        return telescopicValueDates_;
    }

    public RateAveraging.Type averagingMethod() {
        return averagingMethod_;
    }

    public int lookbackDays() {
        return lookbackDays_;
    }

    public int lockoutDays() {
        return lockoutDays_;
    }

    public boolean applyObservationShift() {
        return applyObservationShift_;
    }

    /** Decimal places that the overnight rates are rounded to; {@code null} if they are not. */
    public Integer roundingPrecision() {
        return roundingPrecision_;
    }

    //
    // results
    //

    public double overnightLegBPS() {
        return floatingLegBPS();
    }

    public double overnightLegNPV() {
        return floatingLegNPV();
    }

    @Override
    protected void setupFloatingArguments(final ArgumentsImpl args) {
        setupFloatingCoupons(args);
    }
}
