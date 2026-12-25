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

package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.UKRegion;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.instruments.CPICapFloor;
import org.jquantlib.instruments.CPISwap;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.ZeroCouponInflationSwap;
import org.jquantlib.instruments.bonds.CmsRateBond;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Instruments with arguments left out, or given with the value that means "not given" in C++. */
public class InstrumentDefaultsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/instrument_defaults");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter act365 = new Actual365Fixed();
    private final ZeroInflationIndex index = new ZeroInflationIndex("RPI", new UKRegion(), false, false,
            Frequency.Monthly, new Period(1, TimeUnit.Months), new GBPCurrency(),
            new Handle<ZeroInflationTermStructure>());
    private Date savedDate;
    private Handle<YieldTermStructure> curve;
    private Schedule schedule;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.03, act365));
        schedule = new Schedule(new Date(20, Month.October, 2015), new Date(20, Month.October, 2018),
                new Period(1, TimeUnit.Years), new Target(), BusinessDayConvention.Following,
                BusinessDayConvention.Following, DateGeneration.Rule.Backward, false);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Object cpp(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    @Test
    public void cmsRateBondFixesAsItsIndex() {
        final CmsRateBond bond = new CmsRateBond(3, 100.0, schedule,
                new EuriborSwapIsdaFixA(new Period(10, TimeUnit.Years), curve), new Actual360());
        final List<Date> fixings = new ArrayList<>();
        for (final CashFlow flow : bond.cashflows()) {
            if (flow instanceof final CmsCoupon coupon) {
                fixings.add(coupon.fixingDate());
            }
        }
        check.dates("fixing dates", cpp("CMS bond, fixing dates"), () -> fixings);
        check.assertNoDifference();
    }

    @Test
    public void cpiSwapInterpolatesFlat() {
        final CPISwap swap = new CPISwap(CPISwap.Type.Payer, 100.0, true, 0.0, act365, schedule,
                BusinessDayConvention.Following, 2, new Euribor(new Period(6, TimeUnit.Months), curve), 0.02, 250.0,
                act365, schedule, BusinessDayConvention.Following, new Period(3, TimeUnit.Months), index);
        check.same("flat", cpp("CPI swap, interpolation is flat"),
                () -> swap.observationInterpolation() == CPI.InterpolationType.Flat);
        check.assertNoDifference();
    }

    @Test
    public void inflationSwapPaysOnItsOwnCalendar() {
        final BusinessDayConvention modified = BusinessDayConvention.ModifiedFollowing;
        check.date("no calendar", cpp("inflation swap, no calendar"), () -> payDate(new Calendar(), modified));
        check.date("null calendar", cpp("inflation swap, null calendar"), () -> payDate(new NullCalendar(), modified));
        check.date("following", cpp("inflation swap, following"),
                () -> payDate(new UnitedKingdom(), BusinessDayConvention.Following));
        check.date("modified following", cpp("inflation swap, modified following"),
                () -> payDate(new UnitedKingdom(), modified));
        check.assertNoDifference();
    }

    private Date payDate(final Calendar calendar, final BusinessDayConvention convention) {
        return new ZeroCouponInflationSwap(ZeroCouponInflationSwap.Type.Payer, 100.0,
                new Date(17, Month.September, 2015), new Date(17, Month.September, 2022), new Target(),
                BusinessDayConvention.Preceding, act365, 0.02, index, new Period(3, TimeUnit.Months),
                CPI.InterpolationType.Flat, false, calendar, convention).inflationLeg().get(0).date();
    }

    @Test
    public void cpiCapNeedsCalendars() {
        check.error("fixing calendar", cpp("CPI cap, no fixing calendar"), () -> cap(new Calendar(), new Target()));
        check.error("payment calendar", cpp("CPI cap, no payment calendar"), () -> cap(new Target(), new Calendar()));
        check.assertNoDifference();
    }

    private CPICapFloor cap(final Calendar fixing, final Calendar payment) {
        return new CPICapFloor(Option.Type.Call, 100.0, TODAY.clone(), 250.0, new Date(17, Month.September, 2020),
                fixing, BusinessDayConvention.Following, payment, BusinessDayConvention.Following, 0.02, index,
                new Period(3, TimeUnit.Months));
    }
}
