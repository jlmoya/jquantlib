/*
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2006, 2007 StatPro Italia srl
 Copyright (C) 2004 Ferdinando Ametrano
 Copyright (C) 2018 Jose Garcia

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

package org.jquantlib.samples;

import static org.jquantlib.time.BusinessDayConvention.Following;
import static org.jquantlib.time.BusinessDayConvention.ModifiedFollowing;
import static org.jquantlib.time.BusinessDayConvention.Unadjusted;
import static org.jquantlib.time.TimeUnit.Days;
import static org.jquantlib.time.TimeUnit.Months;
import static org.jquantlib.time.TimeUnit.Weeks;
import static org.jquantlib.time.TimeUnit.Years;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.MonotonicLogCubic;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/** Discount with Eonia and forecast with Euribor 6M, before and after a change in a swap quote. */
public class MulticurveBootstrapping implements Runnable {

    public static void main(final String[] args) {
        new MulticurveBootstrapping().run();
    }

    private static Handle<Quote> quote(final double rate) {
        return new Handle<>(new SimpleQuote(rate));
    }

    private static YieldTermStructure eoniaCurve(final Date today) {
        final List<RateHelper> helpers = new ArrayList<>();
        for (int days = 0; days <= 2; ++days) {
            helpers.add(new DepositRateHelper(quote(0.0004), new Period(1, Days), days, new Target(),
                    Following, false, new Actual360()));
        }
        final Eonia eonia = new Eonia();
        final double[] weekly = { 0.00070, 0.00069, 0.00078 };
        for (int i = 0; i < weekly.length; ++i) {
            helpers.add(new OISRateHelper(2, new Period(i + 1, Weeks), quote(weekly[i]), eonia));
        }
        helpers.add(new OISRateHelper(2, new Period(1, Months), quote(0.00074), eonia));

        // Dated swaps run between consecutive meetings of the European Central Bank.
        final Date[] meetings = { new Date(16, Month.January, 2013), new Date(13, Month.February, 2013),
                new Date(13, Month.March, 2013), new Date(10, Month.April, 2013),
                new Date(8, Month.May, 2013), new Date(12, Month.June, 2013) };
        final double[] dated = { 0.000460, 0.000160, -0.000070, -0.000130, -0.000140 };
        for (int i = 0; i < dated.length; ++i) {
            helpers.add(new OISRateHelper(meetings[i], meetings[i + 1], quote(dated[i]), eonia));
        }
        final int[] months = { 15, 18, 21, 24, 36, 48, 60, 72, 84, 96, 108, 120, 132, 144, 180, 240, 300, 360 };
        final double[] rates = { 0.00002, 0.00008, 0.00021, 0.00036, 0.00127, 0.00274, 0.00456, 0.00647,
                0.00827, 0.00996, 0.01147, 0.01280, 0.01404, 0.01516, 0.01764, 0.01939, 0.02003, 0.02038 };
        for (int i = 0; i < rates.length; ++i) {
            final Period tenor = months[i] < 24 ? new Period(months[i], Months) : new Period(months[i] / 12, Years);
            helpers.add(new OISRateHelper(2, tenor, quote(rates[i]), eonia));
        }
        final var curve = new PiecewiseYieldCurve<>(Discount.class, MonotonicLogCubic.class, IterativeBootstrap.class,
                today, helpers.toArray(RateHelper[]::new), new Actual365Fixed());
        curve.enableExtrapolation();
        return curve;
    }

    private static YieldTermStructure euriborCurve(final Date settlement, final Handle<YieldTermStructure> discount,
            final SimpleQuote fiveYearRate) {
        final Calendar calendar = new Target();
        final Euribor6M index = new Euribor6M();
        final List<RateHelper> helpers = new ArrayList<>();
        helpers.add(new DepositRateHelper(quote(0.00312), new Period(6, Months), 3, calendar, Following, false, new Actual360()));
        final double[] fras = { 0.002930, 0.002720, 0.002600, 0.002560, 0.002520, 0.002480,
                0.002540, 0.002610, 0.002670, 0.002790, 0.002910, 0.003030,
                0.003180, 0.003350, 0.003520, 0.003710, 0.003890, 0.004090 };
        for (int i = 0; i < fras.length; ++i) {
            helpers.add(new FraRateHelper(quote(fras[i]), i + 1, index));
        }
        final int[] years = { 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30, 35, 40, 50, 60 };
        final double[] rates = { 0.004240, 0.005760, fiveYearRate.value(), 0.009540, 0.011350, 0.013030,
                0.014520, 0.015840, 0.018090, 0.020370, 0.021870, 0.022340, 0.022560, 0.022950, 0.023480,
                0.024210, 0.024630 };
        for (int i = 0; i < years.length; ++i) {
            final Handle<Quote> rate = years[i] == 5 ? new Handle<>(fiveYearRate) : quote(rates[i]);
            helpers.add(new SwapRateHelper(rate, new Period(years[i], Years), calendar, Frequency.Annual,
                    Unadjusted, new Thirty360(Thirty360.Convention.European), index, new Handle<>(),
                    new Period(0, Days), discount));
        }
        return new PiecewiseYieldCurve<>(Discount.class, MonotonicLogCubic.class, IterativeBootstrap.class,
                settlement, helpers.toArray(RateHelper[]::new), new Actual365Fixed(),
                new MonotonicLogCubic(), new IterativeBootstrap(1.0e-15));
    }

    private static VanillaSwap swap(final Date start, final double fixedRate, final Euribor6M index) {
        final Date maturity = start.add(new Period(5, Years));
        final Schedule fixed = new Schedule(start, maturity, new Period(Frequency.Annual), new Target(),
                Unadjusted, Unadjusted, DateGeneration.Rule.Forward, false);
        final Schedule floating = new Schedule(start, maturity, new Period(Frequency.Semiannual), new Target(),
                ModifiedFollowing, ModifiedFollowing, DateGeneration.Rule.Forward, false);
        return new VanillaSwap(VanillaSwap.Type.Payer, 1_000_000, fixed, fixedRate,
                new Thirty360(Thirty360.Convention.European), floating, index, 0.0, new Actual360());
    }

    private static String percent(final double rate) {
        return DataFormatters.fixed(100 * rate, 2) + " %";
    }

    private static void row(final String name, final VanillaSwap swap, final int width) {
        System.out.printf("%" + width + "s | %17s | %11s | %15s%n", name, DataFormatters.fixed(swap.NPV(), 2),
                percent(swap.fairSpread()), percent(swap.fairRate()));
    }

    @Override
    public void run() {
        final Date today = new Date(11, Month.December, 2012);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new Target();
        final Date settlement = calendar.adjust(calendar.advance(today, 2, Days));
        System.out.println();
        System.out.println("Today: " + today.weekday() + ", " + today);
        System.out.println("Settlement date: " + settlement.weekday() + ", " + settlement);

        final SimpleQuote fiveYearRate = new SimpleQuote(0.007620);
        final Handle<YieldTermStructure> discount = new Handle<>(eoniaCurve(today));
        final Euribor6M index = new Euribor6M(new Handle<>(euriborCurve(settlement, discount, fiveYearRate)));
        final double fixedRate = 0.007;
        final VanillaSwap spot = swap(settlement, fixedRate, index);
        final VanillaSwap forward = swap(calendar.advance(settlement, 1, Years), fixedRate, index);
        final var engine = new DiscountingSwapEngine(discount);
        spot.setPricingEngine(engine);
        forward.setPricingEngine(engine);

        final String spotName = "5-years swap paying " + percent(fixedRate);
        final String forwardName = "5-years, 1-year forward swap paying " + percent(fixedRate);
        final int width = forwardName.length() + 1;
        final String header = " ".repeat(width) + " | net present value | fair spread | fair fixed rate";
        final String rule = "-".repeat(header.length());
        final String doubleRule = "=".repeat(header.length());
        for (int i = 0; i < 2; ++i) {
            if (i == 1) {
                // Updating a single quote triggers a fresh bootstrap and reprices both swaps.
                fiveYearRate.setValue(0.0090);
            }
            System.out.println(doubleRule);
            System.out.println(" With 5-year market swap-rate = " + percent(fiveYearRate.value()));
            System.out.println(rule);
            System.out.println(header);
            System.out.println(rule);
            row(spotName, spot, width);
            System.out.println(rule);
            final double error = Math.abs(spot.fairRate() - fiveYearRate.value());
            if (!(error < 1e-8)) {
                throw new LibraryException(i == 0 ? "5-years swap mispriced by " + DataFormatters.rate(error)
                        : "5-years swap mispriced!");
            }
            row(forwardName, forward, width);
        }
        System.out.println(doubleRule);
    }
}
