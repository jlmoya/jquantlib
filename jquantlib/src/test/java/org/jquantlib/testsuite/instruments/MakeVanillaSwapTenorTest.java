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
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Asia.HKDCurrency;
import org.jquantlib.currencies.Asia.JPYCurrency;
import org.jquantlib.currencies.Asia.THBCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.currencies.Europe.NOKCurrency;
import org.jquantlib.currencies.Oceania.AUDCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The tenor and day counter that {@link MakeVanillaSwap} chooses for the fixed leg, against C++; it refuses tenors that
 * cannot be compared. The reference comes from
 * {@code migration-harness/cpp/probes/instruments/make_vanilla_swap_tenor_probe.cpp}.
 */
public class MakeVanillaSwapTenorTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/make_vanilla_swap_tenor");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private Date savedDate;
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new Handle<YieldTermStructure>(new FlatForward(TODAY.clone(), 0.02, new Actual365Fixed()));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static IborIndex index(final Currency currency, final Handle<YieldTermStructure> curve) {
        return new IborIndex("Test", new Period(6, TimeUnit.Months), 2, currency, new Target(),
                BusinessDayConvention.ModifiedFollowing, false, new Actual360(), curve);
    }

    private static Currency currency(final String code) {
        return switch (code) {
        case "EUR" -> new EURCurrency();
        case "USD" -> new USDCurrency();
        case "GBP" -> new GBPCurrency();
        case "JPY" -> new JPYCurrency();
        case "AUD" -> new AUDCurrency();
        case "HKD" -> new HKDCurrency();
        case "THB" -> new THBCurrency();
        default -> new NOKCurrency();
        };
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private MakeVanillaSwap maker(final String name) {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        if (name.startsWith("tenor/")) {
            return new MakeVanillaSwap(new Period(in.getInt("length"), TimeUnit.values()[in.getInt("unit")]),
                    index(currency(in.getString("currency")), curve));
        }
        if (name.startsWith("end/")) {
            return new MakeVanillaSwap(years(5), index(currency(in.getString("currency")), curve))
                    .withTerminationDate(new Date(18, Month.September, 2015).add(in.getInt("days")));
        }
        final IborIndex euro = index(new EURCurrency(), curve);
        final Date endOfFebruary = new Date(29, Month.February, 2016);
        return switch (name) {
        case "fixed tenor of no length" ->
            new MakeVanillaSwap(years(5), euro).withFixedLegTenor(new Period(0, TimeUnit.Months));
        case "both dates and days" ->
            new MakeVanillaSwap(years(5), euro).withSettlementDays(2).withEffectiveDate(TODAY.clone());
        case "end of month" -> new MakeVanillaSwap(new Period(13, TimeUnit.Months), euro)
                .withEffectiveDate(endOfFebruary).withMaturityEndOfMonth(true);
        case "end of month in weeks" -> new MakeVanillaSwap(new Period(52, TimeUnit.Weeks), euro)
                .withEffectiveDate(endOfFebruary).withMaturityEndOfMonth(true);
        case "no curve" -> new MakeVanillaSwap(years(5),
                index(new EURCurrency(), new Handle<YieldTermStructure>()));
        default -> throw new IllegalArgumentException(name);
        };
    }

    @Test
    public void fixedLeg() {
        for (final String name : REFERENCE.caseNames()) {
            final Object cpp = REFERENCE.getCase(name).expectedRaw();
            final MakeVanillaSwap maker = maker(name);
            if (cpp instanceof String) {
                check.error(name, cpp, maker::value);
                continue;
            }
            final JSONObject expected = (JSONObject) cpp;
            final VanillaSwap[] swap = new VanillaSwap[1];
            check.value(name + " rate", expected.get("rate"), () -> {
                swap[0] = maker.value();
                return swap[0].fixedRate();
            });
            if (swap[0] != null) {
                check.dates(name + " dates", expected.get("dates"), () -> swap[0].fixedSchedule().dates());
                check.same(name + " day counter", expected.get("day counter"), () -> swap[0].fixedDayCount().name());
            }
        }
        check.assertNoDifference();
    }
}
