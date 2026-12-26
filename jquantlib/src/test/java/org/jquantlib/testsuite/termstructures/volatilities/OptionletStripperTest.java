/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolCurve;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.termstructures.volatilities.optionlet.ConstantOptionletVolatility;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper1;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletStripper2;
import org.jquantlib.termstructures.volatilities.optionlet.OptionletVolatilityStructure;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionletAdapter;
import org.jquantlib.termstructures.volatilities.optionlet.StrippedOptionletBase;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.junit.Test;

/**
 * Port of C++ {@code test-suite/optionletstripper.cpp}, with its tolerances. {@link OptionletStripperReferenceTest}
 * compares every single optionlet with C++.
 */
public class OptionletStripperTest {

    // --------------------------------------------------------------
    // Setup helpers — translations of C++ CommonVars members
    // --------------------------------------------------------------

    /** Mirrors C++ {@code CommonVars::setTermStructure()}. Builds a flat 4%
     *  forward curve and a TARGET/Act365 calendar/dc. */
    private static Handle<YieldTermStructure> buildFlatYTS(
            final Calendar calendar, final DayCounter dayCounter) {
        return new Handle<YieldTermStructure>(
                new FlatForward(0, calendar, 0.04, dayCounter));
    }

    /** Mirrors C++ {@code CommonVars::setRealTermStructure()} for the
     *  discounting curve. Returns a Linear-interpolated zero curve. */
    private static Handle<YieldTermStructure> buildRealDiscountingYTS(
            final Calendar calendar, final DayCounter dayCounter) {
        final long[] datesTmp = new long[] {
            42124L, 42129L, 42143L, 42221L, 42254L, 42282L, 42313L, 42345L,
            42374L, 42405L, 42465L, 42495L, 42587L, 42681L, 42772L, 42860L,
            43227L, 43956L, 44321L, 44686L, 45051L, 45418L, 45782L, 46147L,
            46512L, 47609L, 49436L, 51263L, 53087L, 56739L, 60392L
        };
        final double[] rates = new double[] {
            -0.00292, -0.00292, -0.001441, -0.00117, -0.001204,
            -0.001212, -0.001223, -0.001236, -0.001221, -0.001238,
            -0.001262, -0.00125, -0.001256, -0.001233, -0.00118, -0.001108,
            -0.000619, 0.000833, 0.001617, 0.002414, 0.003183, 0.003883,
            0.004514, 0.005074, 0.005606, 0.006856, 0.00813, 0.008709,
            0.009136, 0.009601, 0.009384
        };
        final Date[] dates = new Date[datesTmp.length];
        for (int i = 0; i < datesTmp.length; ++i) {
            dates[i] = new Date(datesTmp[i]);
        }
        return new Handle<YieldTermStructure>(
                new InterpolatedZeroCurve<Linear>(
                        Linear.class, dates, rates, dayCounter, calendar));
    }

    /** Mirrors C++ {@code CommonVars::setRealTermStructure()} for the
     *  forwarding curve. Returns a Linear-interpolated zero curve. */
    private static Handle<YieldTermStructure> buildRealForwardingYTS(
            final Calendar calendar, final DayCounter dayCounter) {
        final long[] datesTmp = new long[] {
            42124L, 42313L, 42436L, 42556L, 42618L, 42800L, 42830L, 42860L,
            43227L, 43591L, 43956L, 44321L, 44686L, 45051L, 45418L, 45782L,
            46147L, 46512L, 46878L, 47245L, 47609L, 47973L, 48339L, 48704L,
            49069L, 49436L, 49800L, 50165L, 50530L, 50895L, 51263L, 51627L,
            51991L, 52356L, 52722L, 53087L, 54913L, 56739L, 60392L, 64045L
        };
        final double[] rates = new double[] {
            0.000649, 0.000649, 0.000684, 0.000717, 0.000745, 0.000872,
            0.000905, 0.000954, 0.001532, 0.002319, 0.003147, 0.003949,
            0.004743, 0.00551, 0.006198, 0.006798, 0.007339, 0.007832,
            0.008242, 0.008614, 0.008935, 0.009205, 0.009443, 0.009651,
            0.009818, 0.009952, 0.010054, 0.010146, 0.010206, 0.010266,
            0.010315, 0.010365, 0.010416, 0.010468, 0.010519, 0.010571,
            0.010757, 0.010806, 0.010423, 0.010217
        };
        final Date[] dates = new Date[datesTmp.length];
        for (int i = 0; i < datesTmp.length; ++i) {
            dates[i] = new Date(datesTmp[i]);
        }
        return new Handle<YieldTermStructure>(
                new InterpolatedZeroCurve<Linear>(
                        Linear.class, dates, rates, dayCounter, calendar));
    }

    /** Container for the cap-vol surface dataset used by
     *  {@code testTermVolatilityStripping1} and {@code testTermVolatilityStripping2}.
     *  Mirrors the smile matrix in C++ {@code CommonVars::setCapFloorTermVolSurface()}. */
    private static final class CapFloorTermVolData {
        final List<Period> optionTenors;
        final double[] strikes;
        final Matrix termV;
        CapFloorTermVolData(final List<Period> ot, final double[] s, final Matrix m) {
            this.optionTenors = ot; this.strikes = s; this.termV = m;
        }
    }

    /** Mirrors C++ {@code CommonVars::setCapFloorTermVolSurface()} smile matrix. */
    private static CapFloorTermVolData makeCapFloorTermVolData() {
        final List<Period> optionTenors = new ArrayList<>();
        optionTenors.add(new Period(1, TimeUnit.Years));
        optionTenors.add(new Period(18, TimeUnit.Months));
        optionTenors.add(new Period(2, TimeUnit.Years));
        optionTenors.add(new Period(3, TimeUnit.Years));
        optionTenors.add(new Period(4, TimeUnit.Years));
        optionTenors.add(new Period(5, TimeUnit.Years));
        optionTenors.add(new Period(6, TimeUnit.Years));
        optionTenors.add(new Period(7, TimeUnit.Years));
        optionTenors.add(new Period(8, TimeUnit.Years));
        optionTenors.add(new Period(9, TimeUnit.Years));
        optionTenors.add(new Period(10, TimeUnit.Years));
        optionTenors.add(new Period(12, TimeUnit.Years));
        optionTenors.add(new Period(15, TimeUnit.Years));
        optionTenors.add(new Period(20, TimeUnit.Years));
        optionTenors.add(new Period(25, TimeUnit.Years));
        optionTenors.add(new Period(30, TimeUnit.Years));

        final double[] strikes = new double[] {
            0.015, 0.0175, 0.02, 0.0225, 0.025, 0.03, 0.035, 0.04,
            0.05, 0.06, 0.07, 0.08, 0.1
        };

        final Matrix termV = new Matrix(optionTenors.size(), strikes.length);
        // Row 0 (1Y)
        termV.set(0, 0, 0.287); termV.set(0, 1, 0.274); termV.set(0, 2, 0.256); termV.set(0, 3, 0.245); termV.set(0, 4, 0.227); termV.set(0, 5, 0.148); termV.set(0, 6, 0.096); termV.set(0, 7, 0.09);  termV.set(0, 8, 0.11);  termV.set(0, 9, 0.139); termV.set(0, 10, 0.166); termV.set(0, 11, 0.19);  termV.set(0, 12, 0.214);
        // Row 1 (18M)
        termV.set(1, 0, 0.303); termV.set(1, 1, 0.258); termV.set(1, 2, 0.22);  termV.set(1, 3, 0.203); termV.set(1, 4, 0.19);  termV.set(1, 5, 0.153); termV.set(1, 6, 0.126); termV.set(1, 7, 0.118); termV.set(1, 8, 0.147); termV.set(1, 9, 0.165); termV.set(1, 10, 0.18);  termV.set(1, 11, 0.192); termV.set(1, 12, 0.212);
        // Row 2 (2Y)
        termV.set(2, 0, 0.303); termV.set(2, 1, 0.257); termV.set(2, 2, 0.216); termV.set(2, 3, 0.196); termV.set(2, 4, 0.182); termV.set(2, 5, 0.154); termV.set(2, 6, 0.134); termV.set(2, 7, 0.127); termV.set(2, 8, 0.149); termV.set(2, 9, 0.166); termV.set(2, 10, 0.18);  termV.set(2, 11, 0.192); termV.set(2, 12, 0.212);
        // Row 3 (3Y)
        termV.set(3, 0, 0.305); termV.set(3, 1, 0.266); termV.set(3, 2, 0.226); termV.set(3, 3, 0.203); termV.set(3, 4, 0.19);  termV.set(3, 5, 0.167); termV.set(3, 6, 0.151); termV.set(3, 7, 0.144); termV.set(3, 8, 0.16);  termV.set(3, 9, 0.172); termV.set(3, 10, 0.183); termV.set(3, 11, 0.193); termV.set(3, 12, 0.209);
        // Row 4 (4Y)
        termV.set(4, 0, 0.294); termV.set(4, 1, 0.261); termV.set(4, 2, 0.216); termV.set(4, 3, 0.201); termV.set(4, 4, 0.19);  termV.set(4, 5, 0.171); termV.set(4, 6, 0.158); termV.set(4, 7, 0.151); termV.set(4, 8, 0.163); termV.set(4, 9, 0.172); termV.set(4, 10, 0.181); termV.set(4, 11, 0.188); termV.set(4, 12, 0.201);
        // Row 5 (5Y)
        termV.set(5, 0, 0.276); termV.set(5, 1, 0.248); termV.set(5, 2, 0.212); termV.set(5, 3, 0.199); termV.set(5, 4, 0.189); termV.set(5, 5, 0.172); termV.set(5, 6, 0.16);  termV.set(5, 7, 0.155); termV.set(5, 8, 0.162); termV.set(5, 9, 0.17);  termV.set(5, 10, 0.177); termV.set(5, 11, 0.183); termV.set(5, 12, 0.195);
        // Row 6 (6Y)
        termV.set(6, 0, 0.26);  termV.set(6, 1, 0.237); termV.set(6, 2, 0.21);  termV.set(6, 3, 0.198); termV.set(6, 4, 0.188); termV.set(6, 5, 0.172); termV.set(6, 6, 0.161); termV.set(6, 7, 0.156); termV.set(6, 8, 0.161); termV.set(6, 9, 0.167); termV.set(6, 10, 0.173); termV.set(6, 11, 0.179); termV.set(6, 12, 0.19);
        // Row 7 (7Y)
        termV.set(7, 0, 0.25);  termV.set(7, 1, 0.231); termV.set(7, 2, 0.208); termV.set(7, 3, 0.196); termV.set(7, 4, 0.187); termV.set(7, 5, 0.172); termV.set(7, 6, 0.162); termV.set(7, 7, 0.156); termV.set(7, 8, 0.16);  termV.set(7, 9, 0.165); termV.set(7, 10, 0.17);  termV.set(7, 11, 0.175); termV.set(7, 12, 0.185);
        // Row 8 (8Y)
        termV.set(8, 0, 0.244); termV.set(8, 1, 0.226); termV.set(8, 2, 0.206); termV.set(8, 3, 0.195); termV.set(8, 4, 0.186); termV.set(8, 5, 0.171); termV.set(8, 6, 0.161); termV.set(8, 7, 0.156); termV.set(8, 8, 0.158); termV.set(8, 9, 0.162); termV.set(8, 10, 0.166); termV.set(8, 11, 0.171); termV.set(8, 12, 0.18);
        // Row 9 (9Y)
        termV.set(9, 0, 0.239); termV.set(9, 1, 0.222); termV.set(9, 2, 0.204); termV.set(9, 3, 0.193); termV.set(9, 4, 0.185); termV.set(9, 5, 0.17);  termV.set(9, 6, 0.16);  termV.set(9, 7, 0.155); termV.set(9, 8, 0.156); termV.set(9, 9, 0.159); termV.set(9, 10, 0.163); termV.set(9, 11, 0.168); termV.set(9, 12, 0.177);
        // Row 10 (10Y)
        termV.set(10, 0, 0.235); termV.set(10, 1, 0.219); termV.set(10, 2, 0.202); termV.set(10, 3, 0.192); termV.set(10, 4, 0.183); termV.set(10, 5, 0.169); termV.set(10, 6, 0.159); termV.set(10, 7, 0.154); termV.set(10, 8, 0.154); termV.set(10, 9, 0.156); termV.set(10, 10, 0.16);  termV.set(10, 11, 0.164); termV.set(10, 12, 0.173);
        // Row 11 (12Y)
        termV.set(11, 0, 0.227); termV.set(11, 1, 0.212); termV.set(11, 2, 0.197); termV.set(11, 3, 0.187); termV.set(11, 4, 0.179); termV.set(11, 5, 0.166); termV.set(11, 6, 0.156); termV.set(11, 7, 0.151); termV.set(11, 8, 0.149); termV.set(11, 9, 0.15);  termV.set(11, 10, 0.153); termV.set(11, 11, 0.157); termV.set(11, 12, 0.165);
        // Row 12 (15Y)
        termV.set(12, 0, 0.22);  termV.set(12, 1, 0.206); termV.set(12, 2, 0.192); termV.set(12, 3, 0.183); termV.set(12, 4, 0.175); termV.set(12, 5, 0.162); termV.set(12, 6, 0.153); termV.set(12, 7, 0.147); termV.set(12, 8, 0.144); termV.set(12, 9, 0.144); termV.set(12, 10, 0.147); termV.set(12, 11, 0.151); termV.set(12, 12, 0.158);
        // Row 13 (20Y)
        termV.set(13, 0, 0.211); termV.set(13, 1, 0.197); termV.set(13, 2, 0.185); termV.set(13, 3, 0.176); termV.set(13, 4, 0.168); termV.set(13, 5, 0.156); termV.set(13, 6, 0.147); termV.set(13, 7, 0.142); termV.set(13, 8, 0.138); termV.set(13, 9, 0.138); termV.set(13, 10, 0.14);  termV.set(13, 11, 0.144); termV.set(13, 12, 0.151);
        // Row 14 (25Y)
        termV.set(14, 0, 0.204); termV.set(14, 1, 0.192); termV.set(14, 2, 0.18);  termV.set(14, 3, 0.171); termV.set(14, 4, 0.164); termV.set(14, 5, 0.152); termV.set(14, 6, 0.143); termV.set(14, 7, 0.138); termV.set(14, 8, 0.134); termV.set(14, 9, 0.134); termV.set(14, 10, 0.137); termV.set(14, 11, 0.14);  termV.set(14, 12, 0.148);
        // Row 15 (30Y)
        termV.set(15, 0, 0.2);   termV.set(15, 1, 0.187); termV.set(15, 2, 0.176); termV.set(15, 3, 0.167); termV.set(15, 4, 0.16);  termV.set(15, 5, 0.148); termV.set(15, 6, 0.14);  termV.set(15, 7, 0.135); termV.set(15, 8, 0.131); termV.set(15, 9, 0.132); termV.set(15, 10, 0.135); termV.set(15, 11, 0.139); termV.set(15, 12, 0.146);

        return new CapFloorTermVolData(optionTenors, strikes, termV);
    }

    /** Mirrors C++ {@code CommonVars::setCapFloorTermVolCurve()} ATM vol curve. */
    private static CapFloorTermVolCurve makeCapFloorTermVolCurve(
            final Calendar calendar, final DayCounter dayCounter) {
        final List<Period> optionTenors = new ArrayList<>();
        optionTenors.add(new Period(1, TimeUnit.Years));
        optionTenors.add(new Period(18, TimeUnit.Months));
        optionTenors.add(new Period(2, TimeUnit.Years));
        optionTenors.add(new Period(3, TimeUnit.Years));
        optionTenors.add(new Period(4, TimeUnit.Years));
        optionTenors.add(new Period(5, TimeUnit.Years));
        optionTenors.add(new Period(6, TimeUnit.Years));
        optionTenors.add(new Period(7, TimeUnit.Years));
        optionTenors.add(new Period(8, TimeUnit.Years));
        optionTenors.add(new Period(9, TimeUnit.Years));
        optionTenors.add(new Period(10, TimeUnit.Years));
        optionTenors.add(new Period(12, TimeUnit.Years));
        optionTenors.add(new Period(15, TimeUnit.Years));
        optionTenors.add(new Period(20, TimeUnit.Years));
        optionTenors.add(new Period(25, TimeUnit.Years));
        optionTenors.add(new Period(30, TimeUnit.Years));

        final double[] atmTermV = new double[] {
            0.090304, 0.12180, 0.13077, 0.14832, 0.15570, 0.15816, 0.15932,
            0.16035, 0.15951, 0.15855, 0.15754, 0.15459, 0.15163, 0.14575,
            0.14175, 0.13889
        };

        final List<Handle<? extends Quote>> atmHandles =
                new ArrayList<>(optionTenors.size());
        for (int i = 0; i < optionTenors.size(); ++i) {
            atmHandles.add(new Handle<Quote>(new SimpleQuote(atmTermV[i])));
        }
        return new CapFloorTermVolCurve(0, calendar,
                BusinessDayConvention.Following, optionTenors, atmHandles, dayCounter);
    }

    /** Mirrors C++ {@code CommonVars::setRealCapFloorTermVolSurface()}.
     *  16 tenors x 13 strikes = 208 vol points (raw values are in % and
     *  divided by 100 to obtain unit vols, mirroring the C++ {@code termV /= 100;}). */
    private static CapFloorTermVolData makeRealCapFloorTermVolData() {
        final List<Period> optionTenors = new ArrayList<>();
        optionTenors.add(new Period(1, TimeUnit.Years));
        optionTenors.add(new Period(18, TimeUnit.Months));
        optionTenors.add(new Period(2, TimeUnit.Years));
        optionTenors.add(new Period(3, TimeUnit.Years));
        optionTenors.add(new Period(4, TimeUnit.Years));
        optionTenors.add(new Period(5, TimeUnit.Years));
        optionTenors.add(new Period(6, TimeUnit.Years));
        optionTenors.add(new Period(7, TimeUnit.Years));
        optionTenors.add(new Period(8, TimeUnit.Years));
        optionTenors.add(new Period(9, TimeUnit.Years));
        optionTenors.add(new Period(10, TimeUnit.Years));
        optionTenors.add(new Period(12, TimeUnit.Years));
        optionTenors.add(new Period(15, TimeUnit.Years));
        optionTenors.add(new Period(20, TimeUnit.Years));
        optionTenors.add(new Period(25, TimeUnit.Years));
        optionTenors.add(new Period(30, TimeUnit.Years));

        final double[] strikes = new double[] {
            -0.005, -0.0025, -0.00125, 0.0, 0.00125, 0.0025, 0.005,
            0.01, 0.015, 0.02, 0.03, 0.05, 0.1
        };

        // 16 rows x 13 columns = 208 entries, in row-major order, in %.
        final double[] rawVols = new double[] {
            0.49, 0.39, 0.34, 0.31, 0.34, 0.37, 0.50, 0.75, 0.99, 1.21, 1.64, 2.44, 4.29,
            0.44, 0.36, 0.33, 0.31, 0.33, 0.35, 0.45, 0.65, 0.83, 1.00, 1.32, 1.93, 3.30,
            0.40, 0.35, 0.33, 0.31, 0.33, 0.34, 0.41, 0.55, 0.69, 0.82, 1.08, 1.56, 2.68,
            0.42, 0.39, 0.38, 0.37, 0.38, 0.39, 0.43, 0.54, 0.64, 0.74, 0.94, 1.31, 2.18,
            0.46, 0.43, 0.42, 0.41, 0.42, 0.43, 0.47, 0.56, 0.66, 0.75, 0.93, 1.28, 2.07,
            0.49, 0.47, 0.46, 0.45, 0.46, 0.47, 0.51, 0.59, 0.68, 0.76, 0.93, 1.25, 1.99,
            0.51, 0.49, 0.49, 0.48, 0.49, 0.50, 0.54, 0.62, 0.70, 0.78, 0.94, 1.24, 1.94,
            0.52, 0.51, 0.51, 0.51, 0.52, 0.53, 0.56, 0.63, 0.71, 0.79, 0.94, 1.23, 1.89,
            0.53, 0.52, 0.52, 0.52, 0.53, 0.54, 0.57, 0.65, 0.72, 0.79, 0.94, 1.21, 1.83,
            0.55, 0.54, 0.54, 0.54, 0.55, 0.56, 0.59, 0.66, 0.72, 0.79, 0.91, 1.15, 1.71,
            0.56, 0.56, 0.56, 0.56, 0.57, 0.58, 0.61, 0.67, 0.72, 0.78, 0.89, 1.09, 1.59,
            0.59, 0.58, 0.58, 0.59, 0.59, 0.60, 0.63, 0.68, 0.73, 0.78, 0.86, 1.03, 1.45,
            0.61, 0.61, 0.61, 0.61, 0.62, 0.62, 0.64, 0.69, 0.73, 0.77, 0.85, 1.02, 1.44,
            0.62, 0.62, 0.63, 0.63, 0.64, 0.64, 0.65, 0.69, 0.72, 0.76, 0.82, 0.96, 1.32,
            0.62, 0.63, 0.63, 0.63, 0.65, 0.66, 0.66, 0.68, 0.72, 0.74, 0.80, 0.93, 1.25,
            0.62, 0.62, 0.62, 0.62, 0.66, 0.67, 0.67, 0.67, 0.72, 0.72, 0.78, 0.90, 1.25
        };

        final Matrix termV = new Matrix(optionTenors.size(), strikes.length);
        int idx = 0;
        for (int i = 0; i < optionTenors.size(); ++i) {
            for (int j = 0; j < strikes.length; ++j) {
                termV.set(i, j, rawVols[idx++] / 100.0);
            }
        }
        return new CapFloorTermVolData(optionTenors, strikes, termV);
    }

    // --------------------------------------------------------------
    // Tests
    // --------------------------------------------------------------

    @Test
    public void testFlatTermVolatilityStripping1() {
        // Mirrors C++ test-suite/optionletstripper.cpp::testFlatTermVolatilityStripping1
        new Settings().setEvaluationDate(new Date(28, Month.October, 2013));

        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();
        final double flatFwdRate = 0.04;
        final Handle<YieldTermStructure> yieldTermStructure =
                new Handle<YieldTermStructure>(new FlatForward(0, calendar, flatFwdRate, dayCounter));

        final int nTenors = 10;
        final List<Period> optionTenors = new ArrayList<>(nTenors);
        for (int i = 0; i < nTenors; ++i) {
            optionTenors.add(new Period(i + 1, TimeUnit.Years));
        }
        final int nStrikes = 10;
        final double[] strikes = new double[nStrikes];
        for (int j = 0; j < nStrikes; ++j) {
            strikes[j] = (j + 1) / 100.0;
        }

        final double flatVol = 0.18;
        final Matrix termV = new Matrix(nTenors, nStrikes);
        for (int i = 0; i < nTenors; ++i) {
            for (int j = 0; j < nStrikes; ++j) {
                termV.set(i, j, flatVol);
            }
        }
        final CapFloorTermVolSurface flatTermVolSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                optionTenors, strikes, termV, dayCounter);

        final IborIndex iborIndex = new Euribor6M(yieldTermStructure);

        final double accuracy = 1.0e-6;
        final double tolerance = 2.5e-8;

        final OptionletStripper1 stripper = new OptionletStripper1(
                flatTermVolSurface, iborIndex,
                Constants.NULL_REAL,
                accuracy, 100,
                new Handle<YieldTermStructure>(),
                VolatilityType.ShiftedLognormal, 0.0,
                false, null);

        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(stripper);
        final Handle<OptionletVolatilityStructure> vol =
                new Handle<OptionletVolatilityStructure>(adapter);
        adapter.enableExtrapolation();

        final BlackCapFloorEngine strippedVolEngine = new BlackCapFloorEngine(
                yieldTermStructure, vol);

        for (int t = 0; t < optionTenors.size(); ++t) {
            for (int s = 0; s < strikes.length; ++s) {
                final CapFloor cap = new MakeCapFloor(CapFloor.Type.Cap,
                        optionTenors.get(t), iborIndex, strikes[s],
                        new Period(0, TimeUnit.Days))
                        .withPricingEngine(strippedVolEngine)
                        .value();
                final double priceFromStrippedVolatility = cap.NPV();

                final BlackCapFloorEngine constantVolEngine = new BlackCapFloorEngine(
                        yieldTermStructure, termV.get(t, s), dayCounter);
                cap.setPricingEngine(constantVolEngine);
                final double priceFromConstantVolatility = cap.NPV();

                final double error = Math.abs(priceFromStrippedVolatility - priceFromConstantVolatility);
                assertTrue("flat-stripping mismatch: tenor=" + optionTenors.get(t)
                        + " strike=" + strikes[s]
                        + " stripped=" + priceFromStrippedVolatility
                        + " constant=" + priceFromConstantVolatility
                        + " error=" + error
                        + " tol=" + tolerance,
                        error <= tolerance);
            }
        }
    }

    /**
     * Faithful port of C++ test-suite/optionletstripper.cpp::
     * {@code testTermVolatilityStripping1} (lines 551-610).
     *
     * <p>Builds the non-flat smile-matrix cap-vol surface
     * (16 tenors x 13 strikes), strips it via OptionletStripper1, then
     * re-prices each cap with both the stripped optionlet surface and the
     * input constant vol — round-trip must agree to TIGHT (2.5e-8).
     */
    @Test
    public void testTermVolatilityStripping1() {
        new Settings().setEvaluationDate(new Date(28, Month.October, 2013));

        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<YieldTermStructure> yts = buildFlatYTS(calendar, dayCounter);

        final CapFloorTermVolData data = makeCapFloorTermVolData();
        final CapFloorTermVolSurface capFloorVolSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                data.optionTenors, data.strikes, data.termV, dayCounter);

        final IborIndex iborIndex = new Euribor6M(yts);
        final double accuracy = 1.0e-6;
        final double tolerance = 2.5e-8;

        final OptionletStripper1 stripper = new OptionletStripper1(
                capFloorVolSurface, iborIndex,
                Constants.NULL_REAL,
                accuracy, 100,
                new Handle<YieldTermStructure>(),
                VolatilityType.ShiftedLognormal, 0.0,
                false, null);

        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(stripper);
        final Handle<OptionletVolatilityStructure> vol =
                new Handle<OptionletVolatilityStructure>(adapter);
        adapter.enableExtrapolation();

        final BlackCapFloorEngine strippedVolEngine = new BlackCapFloorEngine(yts, vol);

        for (int t = 0; t < data.optionTenors.size(); ++t) {
            final Period tenor = data.optionTenors.get(t);
            for (int s = 0; s < data.strikes.length; ++s) {
                final CapFloor cap = new MakeCapFloor(CapFloor.Type.Cap,
                        tenor, iborIndex, data.strikes[s],
                        new Period(0, TimeUnit.Days))
                        .withPricingEngine(strippedVolEngine)
                        .value();
                final double priceFromStrippedVolatility = cap.NPV();

                final BlackCapFloorEngine constantVolEngine = new BlackCapFloorEngine(
                        yts, data.termV.get(t, s), dayCounter);
                cap.setPricingEngine(constantVolEngine);
                final double priceFromConstantVolatility = cap.NPV();

                final double error = Math.abs(priceFromStrippedVolatility - priceFromConstantVolatility);
                assertTrue("non-flat stripping mismatch: tenor=" + tenor
                        + " strike=" + data.strikes[s]
                        + " stripped=" + priceFromStrippedVolatility
                        + " constant=" + priceFromConstantVolatility
                        + " error=" + error + " tol=" + tolerance,
                        error <= tolerance);
            }
        }
    }

    /**
     * Faithful port of C++ test-suite/optionletstripper.cpp::
     * {@code testTermVolatilityStrippingNormalVol} (lines 612-676).
     *
     * <p>Strips the real-market 16x13 cap-vol surface under the normal
     * (Bachelier) model with separate discounting/forwarding curves and
     * verifies the stripped Bachelier engine round-trips constant-vol
     * prices to TIGHT (2.5e-8).
     */
    @Test
    public void testTermVolatilityStrippingNormalVol() {
        new Settings().setEvaluationDate(new Date(30, Month.April, 2015));

        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();

        final Handle<YieldTermStructure> discountingYTS =
                buildRealDiscountingYTS(calendar, dayCounter);
        final Handle<YieldTermStructure> forwardingYTS =
                buildRealForwardingYTS(calendar, dayCounter);

        final CapFloorTermVolData data = makeRealCapFloorTermVolData();
        final CapFloorTermVolSurface capFloorVolRealSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                data.optionTenors, data.strikes, data.termV, dayCounter);

        final IborIndex iborIndex = new Euribor6M(forwardingYTS);
        final double accuracy = 1.0e-6;
        final double tolerance = 2.5e-8;

        final OptionletStripper1 stripper = new OptionletStripper1(
                capFloorVolRealSurface, iborIndex,
                Constants.NULL_REAL,
                accuracy, 100,
                discountingYTS,
                VolatilityType.Normal, 0.0,
                false, null);

        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(stripper);
        final Handle<OptionletVolatilityStructure> vol =
                new Handle<OptionletVolatilityStructure>(adapter);
        adapter.enableExtrapolation();

        final BachelierCapFloorEngine strippedVolEngine = new BachelierCapFloorEngine(
                discountingYTS, vol);

        for (int t = 0; t < data.optionTenors.size(); ++t) {
            final Period tenor = data.optionTenors.get(t);
            for (int s = 0; s < data.strikes.length; ++s) {
                final CapFloor cap = new MakeCapFloor(CapFloor.Type.Cap,
                        tenor, iborIndex, data.strikes[s],
                        new Period(0, TimeUnit.Days))
                        .withPricingEngine(strippedVolEngine)
                        .value();
                final double priceFromStrippedVolatility = cap.NPV();

                final BachelierCapFloorEngine constantVolEngine = new BachelierCapFloorEngine(
                        discountingYTS, data.termV.get(t, s), dayCounter);
                cap.setPricingEngine(constantVolEngine);
                final double priceFromConstantVolatility = cap.NPV();

                final double error = Math.abs(priceFromStrippedVolatility - priceFromConstantVolatility);
                assertTrue("normal-vol stripping mismatch: tenor=" + tenor
                        + " strike=" + data.strikes[s]
                        + " stripped=" + priceFromStrippedVolatility
                        + " constant=" + priceFromConstantVolatility
                        + " error=" + error + " tol=" + tolerance,
                        error <= tolerance);
            }
        }
    }

    /**
     * Faithful port of C++ test-suite/optionletstripper.cpp::
     * {@code testTermVolatilityStrippingShiftedLogNormalVol} (lines 678-743).
     *
     * <p>Strips the real-market 16x13 cap-vol surface under the
     * shifted-lognormal model with separate discounting/forwarding curves
     * (shift = 0.03), then verifies the stripped Black engine round-trips
     * constant-vol prices to TIGHT (2.5e-8).
     */
    @Test
    public void testTermVolatilityStrippingShiftedLogNormalVol() {
        final double shift = 0.03;
        new Settings().setEvaluationDate(new Date(30, Month.April, 2015));

        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();

        final Handle<YieldTermStructure> discountingYTS =
                buildRealDiscountingYTS(calendar, dayCounter);
        final Handle<YieldTermStructure> forwardingYTS =
                buildRealForwardingYTS(calendar, dayCounter);

        final CapFloorTermVolData data = makeRealCapFloorTermVolData();
        final CapFloorTermVolSurface capFloorVolRealSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                data.optionTenors, data.strikes, data.termV, dayCounter);

        final IborIndex iborIndex = new Euribor6M(forwardingYTS);
        final double accuracy = 1.0e-6;
        final double tolerance = 2.5e-8;

        final OptionletStripper1 stripper = new OptionletStripper1(
                capFloorVolRealSurface, iborIndex,
                Constants.NULL_REAL,
                accuracy, 100,
                discountingYTS,
                VolatilityType.ShiftedLognormal, shift,
                true, null);

        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(stripper);
        final Handle<OptionletVolatilityStructure> vol =
                new Handle<OptionletVolatilityStructure>(adapter);
        adapter.enableExtrapolation();

        final BlackCapFloorEngine strippedVolEngine = new BlackCapFloorEngine(discountingYTS, vol);

        for (int s = 0; s < data.strikes.length; ++s) {
            for (int t = 0; t < data.optionTenors.size(); ++t) {
                final Period tenor = data.optionTenors.get(t);
                final CapFloor cap = new MakeCapFloor(CapFloor.Type.Cap,
                        tenor, iborIndex, data.strikes[s],
                        new Period(0, TimeUnit.Days))
                        .withPricingEngine(strippedVolEngine)
                        .value();
                final double priceFromStrippedVolatility = cap.NPV();

                final BlackCapFloorEngine constantVolEngine = new BlackCapFloorEngine(
                        discountingYTS, data.termV.get(t, s),
                        capFloorVolRealSurface.dayCounter(), shift);
                cap.setPricingEngine(constantVolEngine);
                final double priceFromConstantVolatility = cap.NPV();

                final double error = Math.abs(priceFromStrippedVolatility - priceFromConstantVolatility);
                assertTrue("shifted-lognormal stripping mismatch: tenor=" + tenor
                        + " strike=" + data.strikes[s]
                        + " stripped=" + priceFromStrippedVolatility
                        + " constant=" + priceFromConstantVolatility
                        + " error=" + error + " tol=" + tolerance,
                        error <= tolerance);
            }
        }
    }

    /**
     * Faithful port of C++ test-suite/optionletstripper.cpp::
     * {@code testFlatTermVolatilityStripping2} (lines 745-810).
     *
     * <p>Builds two strippers on the same flat 18% term-vol surface:
     * stripper1 (per-strike caplet bootstrapping) and stripper2
     * (stripper1 + ATM term-vol curve calibration). Their stripped vols
     * must agree to TIGHT (1e-7 abs) at every (tenor, strike) — both
     * collapse back to the input flat vol when the input is flat.
     */
    @Test
    public void testFlatTermVolatilityStripping2() {
        new Settings().setEvaluationDate(new Date(28, Month.October, 2013));

        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();
        final double flatFwdRate = 0.04;
        final Handle<YieldTermStructure> yts =
                new Handle<YieldTermStructure>(new FlatForward(0, calendar, flatFwdRate, dayCounter));

        final int nTenors = 10;
        final List<Period> optionTenors = new ArrayList<>(nTenors);
        for (int i = 0; i < nTenors; ++i) {
            optionTenors.add(new Period(i + 1, TimeUnit.Years));
        }
        final int nStrikes = 10;
        final double[] strikes = new double[nStrikes];
        for (int j = 0; j < nStrikes; ++j) {
            strikes[j] = (j + 1) / 100.0;
        }

        final double flatVol = 0.18;
        final Matrix termV = new Matrix(nTenors, nStrikes);
        for (int i = 0; i < nTenors; ++i) {
            for (int j = 0; j < nStrikes; ++j) {
                termV.set(i, j, flatVol);
            }
        }
        final CapFloorTermVolSurface flatTermVolSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                optionTenors, strikes, termV, dayCounter);

        // Build the matching ATM curve (one tenor per row, same flat vol)
        final List<Handle<? extends Quote>> curveHandles =
                new ArrayList<>(nTenors);
        for (int i = 0; i < nTenors; ++i) {
            curveHandles.add(new Handle<Quote>(new SimpleQuote(flatVol)));
        }
        final CapFloorTermVolCurve flatTermVolCurve = new CapFloorTermVolCurve(
                0, calendar, BusinessDayConvention.Following,
                optionTenors, curveHandles, dayCounter);

        final IborIndex iborIndex = new Euribor6M(yts);
        final double accuracy = 1.0e-6;

        final OptionletStripper1 stripper1 = new OptionletStripper1(
                flatTermVolSurface, iborIndex,
                Constants.NULL_REAL,
                accuracy, 100,
                new Handle<YieldTermStructure>(),
                VolatilityType.ShiftedLognormal, 0.0,
                false, null);

        final StrippedOptionletAdapter adapter1 = new StrippedOptionletAdapter(stripper1);
        final Handle<OptionletVolatilityStructure> vol1 =
                new Handle<OptionletVolatilityStructure>(adapter1);
        adapter1.enableExtrapolation();

        final OptionletStripper2 stripper2 = new OptionletStripper2(
                stripper1,
                new Handle<CapFloorTermVolCurve>(flatTermVolCurve));
        final StrippedOptionletAdapter adapter2 = new StrippedOptionletAdapter(stripper2);
        final Handle<OptionletVolatilityStructure> vol2 =
                new Handle<OptionletVolatilityStructure>(adapter2);
        adapter2.enableExtrapolation();

        final double tolerance = 2.5e-8;
        for (int t = 0; t < optionTenors.size(); ++t) {
            for (int s = 0; s < strikes.length; ++s) {
                final double v1 = vol1.currentLink().volatility(
                        optionTenors.get(t), strikes[s], true);
                final double v2 = vol2.currentLink().volatility(
                        optionTenors.get(t), strikes[s], true);
                final double error = Math.abs(v1 - v2);
                assertTrue("vol1 != vol2 @ tenor=" + optionTenors.get(t)
                                + " strike=" + strikes[s]
                                + " v1=" + v1 + " v2=" + v2
                                + " error=" + error + " tol=" + tolerance,
                        error <= tolerance);
            }
        }
    }

    /**
     * Faithful port of C++ test-suite/optionletstripper.cpp::
     * {@code testTermVolatilityStripping2} (lines 812-875).
     *
     * <p>Builds two strippers on the non-flat smile-matrix cap-vol surface:
     * stripper1 (per-strike caplet bootstrap) and stripper2 (stripper1
     * recalibrated against the matching ATM cap-vol curve). Their
     * stripped optionlet vols must agree at every (tenor, strike) to
     * TIGHT (2.5e-8 abs).
     */
    @Test
    public void testTermVolatilityStripping2() {
        new Settings().setEvaluationDate(new Date(30, Month.April, 2015));

        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();
        final Handle<YieldTermStructure> yts = buildFlatYTS(calendar, dayCounter);

        final CapFloorTermVolCurve capFloorVolCurve =
                makeCapFloorTermVolCurve(calendar, dayCounter);

        final CapFloorTermVolData data = makeCapFloorTermVolData();
        final CapFloorTermVolSurface capFloorVolSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                data.optionTenors, data.strikes, data.termV, dayCounter);

        final IborIndex iborIndex = new Euribor6M(yts);
        final double accuracy = 1.0e-6;
        final double tolerance = 2.5e-8;

        // optionletstripper1
        final OptionletStripper1 stripper1 = new OptionletStripper1(
                capFloorVolSurface, iborIndex,
                Constants.NULL_REAL,
                accuracy, 100,
                new Handle<YieldTermStructure>(),
                VolatilityType.ShiftedLognormal, 0.0,
                false, null);

        final StrippedOptionletAdapter adapter1 = new StrippedOptionletAdapter(stripper1);
        final Handle<OptionletVolatilityStructure> vol1 =
                new Handle<OptionletVolatilityStructure>(adapter1);
        adapter1.enableExtrapolation();

        // optionletstripper2
        final OptionletStripper2 stripper2 = new OptionletStripper2(
                stripper1, new Handle<CapFloorTermVolCurve>(capFloorVolCurve));
        final StrippedOptionletAdapter adapter2 = new StrippedOptionletAdapter(stripper2);
        final Handle<OptionletVolatilityStructure> vol2 =
                new Handle<OptionletVolatilityStructure>(adapter2);
        adapter2.enableExtrapolation();

        // consistency check: diff(stripped vol1 - stripped vol2)
        for (int s = 0; s < data.strikes.length; ++s) {
            for (int t = 0; t < data.optionTenors.size(); ++t) {
                final double v1 = vol1.currentLink().volatility(
                        data.optionTenors.get(t), data.strikes[s], true);
                final double v2 = vol2.currentLink().volatility(
                        data.optionTenors.get(t), data.strikes[s], true);
                final double error = Math.abs(v1 - v2);
                assertTrue("vol1 != vol2 @ tenor=" + data.optionTenors.get(t)
                                + " strike=" + data.strikes[s]
                                + " v1=" + v1 + " v2=" + v2
                                + " error=" + error + " tol=" + tolerance,
                        error <= tolerance);
            }
        }
    }

    /**
     * Faithful port of C++ test-suite/optionletstripper.cpp::
     * {@code testSwitchStrike} (lines 877-921).
     *
     * <p>Verifies the ATM-style switch strike computation in
     * OptionletStripper1: it must equal the average of the per-tenor
     * forward rates implied by the linked yield curve, and must
     * recompute correctly when the curve handle is relinked to a different
     * flat forward.
     */
    @Test
    public void testSwitchStrike() {
        final boolean usingAtParCoupons =
                org.jquantlib.cashflow.IborCoupon.Settings.getInstance().usingAtParCoupons();

        new Settings().setEvaluationDate(new Date(28, Month.October, 2013));
        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();

        final CapFloorTermVolData data = makeCapFloorTermVolData();
        final CapFloorTermVolSurface capFloorVolSurface = new CapFloorTermVolSurface(
                0, calendar, BusinessDayConvention.Following,
                data.optionTenors, data.strikes, data.termV, dayCounter);

        final RelinkableHandle<YieldTermStructure> yts = new RelinkableHandle<YieldTermStructure>();
        yts.linkTo(new FlatForward(0, calendar, 0.03, dayCounter));
        final IborIndex iborIndex = new Euribor6M(yts);

        final OptionletStripper1 optionletStripper1 = new OptionletStripper1(
                capFloorVolSurface, iborIndex,
                Constants.NULL_REAL,
                1.0e-6, 100,
                new Handle<YieldTermStructure>(),
                VolatilityType.ShiftedLognormal, 0.0,
                false, null);

        final double tolerance = 2.5e-8;

        double expected = usingAtParCoupons ? 0.02981223 : 0.02981258;
        double error = Math.abs(optionletStripper1.switchStrike() - expected);
        assertTrue("switchStrike(0.03) wrong:"
                + " expected=" + expected
                + " computed=" + optionletStripper1.switchStrike()
                + " error=" + error + " tol=" + tolerance,
                error <= tolerance);

        yts.linkTo(new FlatForward(0, calendar, 0.05, dayCounter));

        expected = usingAtParCoupons ? 0.0499371 : 0.0499381;
        error = Math.abs(optionletStripper1.switchStrike() - expected);
        assertTrue("switchStrike(0.05) wrong:"
                + " expected=" + expected
                + " computed=" + optionletStripper1.switchStrike()
                + " error=" + error + " tol=" + tolerance,
                error <= tolerance);
    }

    // --------------------------------------------------------------
    // Payment lag and overnight indexes
    // --------------------------------------------------------------

    /** The flat 18% surface of the C++ {@code CommonVars}, or its surface with a smile, on 28 October 2013. */
    private static final class IborMarket {
        final Calendar calendar = new Target();
        final DayCounter dayCounter = new Actual365Fixed();
        final double accuracy = 1.0e-6;
        final double tolerance = 2.5e-8;
        final Handle<YieldTermStructure> curve;
        final IborIndex index;
        final List<Period> optionTenors;
        final double[] strikes;
        final Matrix termV;
        final CapFloorTermVolSurface surface;

        IborMarket(final boolean flatVol) {
            new Settings().setEvaluationDate(new Date(28, Month.October, 2013));
            curve = buildFlatYTS(calendar, dayCounter);
            index = new Euribor6M(curve);
            if (flatVol) {
                optionTenors = tenorsInYears(10);
                strikes = new double[10];
                for (int j = 0; j < strikes.length; ++j) {
                    strikes[j] = (j + 1) / 100.0;
                }
                termV = new Matrix(optionTenors.size(), strikes.length);
                termV.fill(0.18);
            } else {
                final CapFloorTermVolData data = makeCapFloorTermVolData();
                optionTenors = data.optionTenors;
                strikes = data.strikes;
                termV = data.termV;
            }
            surface = surface(0);
        }

        CapFloorTermVolSurface surface(final int settlementDays) {
            return new CapFloorTermVolSurface(settlementDays, calendar, BusinessDayConvention.Following, optionTenors,
                    strikes, termV, dayCounter);
        }

        /** The same volatility for each tenor. */
        Handle<CapFloorTermVolCurve> atmCurve(final int settlementDays, final List<Period> tenors,
                final double vol) {
            return new Handle<>(new CapFloorTermVolCurve(settlementDays, calendar, BusinessDayConvention.Following,
                    tenors, quotes(tenors.size(), vol), dayCounter));
        }

        OptionletStripper1 stripper1() {
            return new OptionletStripper1(surface, index);
        }

        OptionletStripper1 stripper1(final int paymentLag) {
            return new OptionletStripper1(surface, index, Constants.NULL_REAL, accuracy, 100,
                    new Handle<YieldTermStructure>(), VolatilityType.ShiftedLognormal, 0.0, false, null, paymentLag);
        }

        /** All coupons of a cap of this length, the first one included. */
        Leg leg(final Period length, final int paymentLag) {
            final Date start = index.valueDate(index.fixingCalendar().adjust(new Settings().evaluationDate()));
            final Schedule schedule = new Schedule(start, start.add(length), index.tenor(), index.fixingCalendar(),
                    index.businessDayConvention(), index.businessDayConvention(), DateGeneration.Rule.Backward,
                    false);
            return new IborLeg(schedule, index)
                    .withNotionals(1.0)
                    .withPaymentDayCounter(index.dayCounter())
                    .withPaymentAdjustment(index.businessDayConvention())
                    .withPaymentLag(paymentLag)
                    .Leg();
        }
    }

    /** The C++ {@code CommonVarsON}: SOFR caps with three-month periods and normal volatilities. */
    private static final class SofrMarket {
        final Date startDate = new Date(17, Month.April, 2025);
        final Period tenor = new Period(3, TimeUnit.Months);
        final Calendar calendar = new UnitedStates(UnitedStates.Market.FederalReserve);
        final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
        final DayCounter dc = new Actual360();
        final double[] strikes = { 0.03, 0.035, 0.04 };
        final List<Period> expiries = tenorsInYears(10);
        final Handle<YieldTermStructure> curve;
        final OvernightIndex index;
        final Matrix vols = new Matrix(expiries.size(), strikes.length);

        SofrMarket(final DoubleBinaryOperator vol) {
            new Settings().setEvaluationDate(new Date(15, Month.April, 2025));
            final Date[] dates = {
                new Date(15, Month.April, 2025), new Date(16, Month.April, 2025), new Date(28, Month.April, 2025),
                new Date(21, Month.May, 2025), new Date(21, Month.July, 2025), new Date(21, Month.October, 2025),
                new Date(21, Month.April, 2026), new Date(21, Month.April, 2027), new Date(19, Month.April, 2028),
                new Date(22, Month.April, 2030), new Date(21, Month.April, 2032), new Date(19, Month.April, 2035),
                new Date(21, Month.April, 2037), new Date(19, Month.April, 2040), new Date(19, Month.April, 2045),
                new Date(20, Month.April, 2050), new Date(21, Month.April, 2055)
            };
            final double[] zeroRates = {
                3.039872 / 100.0, 3.082092 / 100.0, 3.67902 / 100.0, 3.791077 / 100.0, 4.147655 / 100.0,
                4.498917 / 100.0, 4.688082 / 100.0, 4.486636 / 100.0, 4.228873 / 100.0, 3.949601 / 100.0,
                3.814579 / 100.0, 3.731412 / 100.0, 3.718794 / 100.0, 3.704788 / 100.0, 3.599069 / 100.0,
                3.401666 / 100.0, 3.221372 / 100.0
            };
            curve = new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(Linear.class, dates, zeroRates,
                    new Actual365Fixed(), calendar));
            index = new Sofr(curve);
            index.addFixing(new Date(15, Month.April, 2025), 3.04 / 100.0);
            for (int i = 0; i < vols.rows(); ++i) {
                for (int j = 0; j < vols.cols(); ++j) {
                    vols.set(i, j, vol.applyAsDouble(i, j));
                }
            }
        }

        static SofrMarket of(final boolean flatVol) {
            // a mild surface: sharp jumps can make an optionlet far out of the money slightly negative
            final double[] skew = { 4.0, 2.0, 0.0 };
            return new SofrMarket(flatVol
                    ? (i, j) -> 30.0 / 10000.0
                    : (i, j) -> (25.0 + 1.5 * (i + 1) + skew[(int) j]) / 10000.0);
        }

        CapFloorTermVolSurface surface() {
            return new CapFloorTermVolSurface(2, calendar, convention, expiries, strikes, vols, dc);
        }

        Handle<CapFloorTermVolCurve> atmCurve(final List<Handle<? extends Quote>> atmVols) {
            return new Handle<>(new CapFloorTermVolCurve(2, calendar, convention, expiries, atmVols, dc));
        }

        OptionletStripper1 stripper1(final boolean dontThrow, final int paymentLag) {
            return new OptionletStripper1(surface(), index, Constants.NULL_REAL, 1.0e-6, 100, curve,
                    VolatilityType.Normal, 0.0, dontThrow, tenor, paymentLag);
        }

        Leg leg(final Period length, final int paymentLag) {
            final Date end = calendar.advance(startDate, length, convention);
            final Schedule schedule = new Schedule(startDate, end, tenor, calendar, convention, convention,
                    DateGeneration.Rule.Forward, false);
            return new OvernightLeg(schedule, index)
                    .withNotionals(1.0)
                    .withPaymentCalendar(calendar)
                    .withPaymentAdjustment(convention)
                    .withPaymentLag(paymentLag)
                    .withCouponPricer(new CompoundingOvernightIndexedCouponPricer())
                    .leg();
        }
    }

    private static List<Period> tenorsInYears(final int count) {
        final List<Period> result = new ArrayList<>(count);
        for (int i = 1; i <= count; ++i) {
            result.add(new Period(i, TimeUnit.Years));
        }
        return result;
    }

    private static List<Handle<? extends Quote>> quotes(final int count, final double value) {
        final List<Handle<? extends Quote>> result = new ArrayList<>(count);
        for (int i = 0; i < count; ++i) {
            result.add(new Handle<Quote>(new SimpleQuote(value)));
        }
        return result;
    }

    private static Handle<OptionletVolatilityStructure> extrapolating(final StrippedOptionletBase stripper) {
        final StrippedOptionletAdapter adapter = new StrippedOptionletAdapter(stripper);
        adapter.enableExtrapolation();
        return new Handle<OptionletVolatilityStructure>(adapter);
    }

    private static double npv(final CapFloor.Type type, final Leg leg, final double strike,
            final PricingEngine engine) {
        final CapFloor cap = new CapFloor(type, leg, List.of(strike));
        cap.setPricingEngine(engine);
        return cap.NPV();
    }

    private static double npv(final CapFloor.Type type, final Period length, final IborIndex index,
            final double strike, final PricingEngine engine) {
        return new MakeCapFloor(type, length, index, strike, new Period(0, TimeUnit.Days))
                .withPricingEngine(engine).value().NPV();
    }

    /** Caps outside of the stripper, paid with the same lag, have the price of the quoted volatility. */
    private static void checkSofrOptionletStripping(final boolean flatVol, final int paymentLag) {
        final SofrMarket vars = SofrMarket.of(flatVol);
        final Handle<OptionletVolatilityStructure> stripped = new Handle<OptionletVolatilityStructure>(
                new StrippedOptionletAdapter(vars.stripper1(false, paymentLag)));
        final PricingEngine strippedVolEngine = new BachelierCapFloorEngine(vars.curve, stripped);

        for (int i = 0; i < vars.expiries.size(); ++i) {
            final Leg leg = vars.leg(vars.expiries.get(i), paymentLag);
            for (int j = 0; j < vars.strikes.length; ++j) {
                final Handle<OptionletVolatilityStructure> quotedVol = new Handle<OptionletVolatilityStructure>(
                        new ConstantOptionletVolatility(vars.surface().referenceDate(), vars.calendar,
                                vars.convention, new Handle<Quote>(new SimpleQuote(vars.vols.get(i, j))), vars.dc,
                                VolatilityType.Normal, 0.0));
                assertEquals("option tenor " + vars.expiries.get(i) + ", strike " + vars.strikes[j],
                        npv(CapFloor.Type.Cap, leg, vars.strikes[j],
                                new BachelierCapFloorEngine(vars.curve, quotedVol)),
                        npv(CapFloor.Type.Cap, leg, vars.strikes[j], strippedVolEngine), 2.5e-8);
            }
        }
    }

    /** The same for an Ibor index, with legs that are made without {@link MakeCapFloor}. */
    private static void checkIborOptionletStripping(final boolean flatVol, final int paymentLag) {
        final IborMarket vars = new IborMarket(flatVol);
        final PricingEngine strippedVolEngine = new BlackCapFloorEngine(vars.curve,
                extrapolating(vars.stripper1(paymentLag)));

        for (int i = 0; i < vars.optionTenors.size(); ++i) {
            final Leg leg = vars.leg(vars.optionTenors.get(i), paymentLag);
            for (int j = 0; j < vars.strikes.length; ++j) {
                assertEquals("option tenor " + vars.optionTenors.get(i) + ", strike " + vars.strikes[j],
                        npv(CapFloor.Type.Cap, leg, vars.strikes[j],
                                new BlackCapFloorEngine(vars.curve, vars.termV.get(i, j))),
                        npv(CapFloor.Type.Cap, leg, vars.strikes[j], strippedVolEngine), vars.tolerance);
            }
        }
    }

    private static void checkIborOptionletStripping2(final int paymentLag) {
        final IborMarket vars = new IborMarket(true);
        final OptionletStripper2 stripper2 = new OptionletStripper2(vars.stripper1(paymentLag),
                vars.atmCurve(0, vars.optionTenors, 0.18));

        // the flat curve and the flat surface leave nothing to adjust, so that the prices show the conventions
        for (final double spread : stripper2.spreadsVol()) {
            assertEquals(0.0, spread, 1.0e-12);
        }

        final PricingEngine engine = new BlackCapFloorEngine(vars.curve, extrapolating(stripper2));
        for (int i = 0; i < vars.optionTenors.size(); ++i) {
            final Leg leg = vars.leg(vars.optionTenors.get(i), paymentLag);
            leg.remove(0);
            assertEquals("option tenor " + vars.optionTenors.get(i), stripper2.atmCapFloorPrices().get(i),
                    npv(CapFloor.Type.Cap, leg, stripper2.atmCapFloorStrikes().get(i), engine), vars.tolerance);
        }
    }

    private static void checkSofrOptionletStripping2(final boolean flatVol, final int paymentLag) {
        final SofrMarket vars = SofrMarket.of(flatVol);
        final List<Handle<? extends Quote>> atmVols = new ArrayList<>();
        for (int i = 0; i < vars.expiries.size(); ++i) {
            atmVols.add(new Handle<Quote>(new SimpleQuote(vars.vols.get(i, 1) + (flatVol ? 0.0 : 0.0001))));
        }
        final OptionletStripper2 stripper2 = new OptionletStripper2(vars.stripper1(false, paymentLag),
                vars.atmCurve(atmVols));
        final PricingEngine engine = new BachelierCapFloorEngine(vars.curve, extrapolating(stripper2));
        final List<Double> strikes = stripper2.atmCapFloorStrikes();

        if (flatVol) {
            for (final double strike : stripper2.optionletStrikes(4)) {
                assertFalse("the adjustment of the 1Y cap was applied beyond its last optionlet",
                        Math.abs(strike - strikes.get(0)) < 1.0e-12);
            }
        }

        for (int i = 0; i < vars.expiries.size(); ++i) {
            assertEquals("option tenor " + vars.expiries.get(i), stripper2.atmCapFloorPrices().get(i),
                    npv(CapFloor.Type.Cap, vars.leg(vars.expiries.get(i), paymentLag), strikes.get(i), engine),
                    1.0e-6);
        }
    }

    @Test
    public void testFlatTermVolatilityStripping1SofrPaymentLag() {
        checkSofrOptionletStripping(true, 2);
    }

    @Test
    public void testTermVolatilityStripping1SofrPaymentLag() {
        checkSofrOptionletStripping(false, 2);
    }

    @Test
    public void testFlatTermVolatilityStripping1IborPaymentLag() {
        checkIborOptionletStripping(true, 2);
    }

    @Test
    public void testTermVolatilityStripping1IborPaymentLag() {
        checkIborOptionletStripping(false, 2);
    }

    /** The time of an Ibor cap starts at the evaluation date, not at the reference date of the surface. */
    @Test
    public void testIborReferenceDateCompatibility() {
        final IborMarket vars = new IborMarket(true);
        final CapFloorTermVolSurface surface = vars.surface(2);
        final OptionletStripper1 stripper1 = new OptionletStripper1(surface, vars.index);

        final SimpleQuote volQuote = new SimpleQuote();
        final PricingEngine legacyEngine = new BlackCapFloorEngine(vars.curve, new Handle<Quote>(volQuote),
                vars.dayCounter);
        final Matrix capFloorPrices = stripper1.capFloorPrices();
        Period capFloorLength = vars.index.tenor().mul(2);
        for (int i = 0; i < capFloorPrices.rows(); ++i) {
            for (int j = 0; j < vars.strikes.length; ++j) {
                volQuote.setValue(surface.volatility(capFloorLength, vars.strikes[j], true));
                final CapFloor.Type type = vars.strikes[j] < stripper1.switchStrike()
                        ? CapFloor.Type.Floor
                        : CapFloor.Type.Cap;
                assertEquals(capFloorPrices.get(i, j),
                        npv(type, capFloorLength, vars.index, vars.strikes[j], legacyEngine), 1.0e-12);
            }
            capFloorLength = capFloorLength.add(vars.index.tenor());
        }

        final OptionletStripper2 stripper2 = new OptionletStripper2(stripper1,
                vars.atmCurve(2, vars.optionTenors, 0.18));
        volQuote.setValue(0.18);
        for (int i = 0; i < vars.optionTenors.size(); ++i) {
            assertEquals(stripper2.atmCapFloorPrices().get(i), npv(CapFloor.Type.Cap, vars.optionTenors.get(i),
                    vars.index, stripper2.atmCapFloorStrikes().get(i), legacyEngine), 1.0e-12);
        }
    }

    @Test
    public void testTermVolatilityStripping2IborPaymentLag() {
        checkIborOptionletStripping2(2);
    }

    @Test
    public void testFlatTermVolatilityStripping2SofrPaymentLag() {
        checkSofrOptionletStripping2(true, 2);
    }

    @Test
    public void testTermVolatilityStripping2SofrPaymentLag() {
        checkSofrOptionletStripping2(false, 2);
    }

    @Test
    public void testTermVolatilityStripping2IborFrontStub() {
        final IborMarket vars = new IborMarket(true);
        final List<Period> tenors = List.of(new Period(9, TimeUnit.Months), new Period(1, TimeUnit.Years));
        final OptionletStripper2 stripper2 = new OptionletStripper2(vars.stripper1(),
                vars.atmCurve(0, tenors, 0.19));
        for (final double spread : stripper2.spreadsVol()) {
            assertTrue(Double.isFinite(spread));
        }
        assertEquals(stripper2.atmCapFloorPrices().get(0),
                npv(CapFloor.Type.Cap, tenors.get(0), vars.index, stripper2.atmCapFloorStrikes().get(0),
                        new BlackCapFloorEngine(vars.curve, extrapolating(stripper2))),
                vars.tolerance);
    }

    @Test
    public void testOptionletStripper2RejectsEmptyIborCap() {
        final IborMarket vars = new IborMarket(true);
        final OptionletStripper2 stripper2 = new OptionletStripper2(vars.stripper1(), vars.atmCurve(0,
                List.of(new Period(6, TimeUnit.Months), new Period(1, TimeUnit.Years)), 0.18));
        assertThrows(LibraryException.class, stripper2::atmCapFloorPrices);
    }

    @Test
    public void testOptionletStripper2ToleratesMismatchedReferenceDate() {
        final IborMarket vars = new IborMarket(true);
        final OptionletStripper2 stripper2 = new OptionletStripper2(vars.stripper1(),
                vars.atmCurve(2, vars.optionTenors, 0.18));
        assertEquals(vars.optionTenors.size(), stripper2.atmCapFloorPrices().size());
    }

    @Test
    public void testOptionletStripper2AdjustsZeroBaseVolatility() {
        final SofrMarket vars = new SofrMarket((i, j) -> 0.0);
        final OptionletStripper2 stripper2 = new OptionletStripper2(vars.stripper1(true, 2),
                vars.atmCurve(quotes(vars.expiries.size(), 0.05)));
        for (final double spread : stripper2.spreadsVol()) {
            assertTrue("spread " + spread, spread > 0.0);
        }
    }
}
