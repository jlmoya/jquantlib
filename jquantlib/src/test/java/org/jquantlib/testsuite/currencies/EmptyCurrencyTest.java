/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.currencies;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Asia.HKDCurrency;
import org.jquantlib.currencies.Asia.THBCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.ATSCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.NOKCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.currencies.Money;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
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
 * Currencies without data, the money made of them, and swaps in currencies that have no default conventions.
 * Reference: {@code migration-harness/cpp/probes/currencies/empty_currency_probe.cpp}.
 */
public class EmptyCurrencyTest {

    private static final JSONObject EXPECTED =
            (JSONObject) ReferenceReader.load("currencies/empty_currency").getCase("calls").expectedRaw();

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private final Set<String> called = new TreeSet<>();
    private Date savedDate;
    private Money.ConversionType savedType;
    private Currency savedBase;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        savedType = Money.conversionType;
        savedBase = Money.baseCurrency;
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
        Money.conversionType = savedType;
        Money.baseCurrency = savedBase;
    }

    private void call(final String name, final Supplier<Object> f) {
        called.add(name);
        Object actual;
        try {
            actual = f.get();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        final Object expected = EXPECTED.get(name);
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    @Test
    public void emptyCurrencies() {
        final Currency none = new Currency();
        final Currency usd = new USDCurrency();
        call("empty", none::empty);
        call("name", none::name);
        call("code", none::code);
        call("numericCode", none::numericCode);
        call("symbol", none::symbol);
        call("fractionSymbol", none::fractionSymbol);
        call("fractionsPerUnit", none::fractionsPerUnit);
        call("rounding", () -> none.rounding().operator(1.234));
        call("triangulationCurrency", () -> none.triangulationCurrency().empty());
        call("text", none::toString);
        call("equal to an empty one", () -> none.eq(new Currency()));
        call("equal to another", () -> none.eq(usd));
        call("another equal to it", () -> usd.eq(none));
        call("triangulation of USD", () -> usd.triangulationCurrency().toString());
        call("triangulation of ATS", () -> new ATSCurrency().triangulationCurrency().toString());

        call("money/value", () -> new Money().value());
        call("money/currency", () -> new Money().currency().toString());
        call("money/rounded", () -> new Money().rounded().value());
        call("money/text", () -> new Money().toString());
        call("money/negative", () -> new Money(2.0, new Currency()).negativeValue().value());
        call("money/times", () -> new Money(2.0, new Currency()).mul(3.0).value());
        final Money amount = new Money(2.0, none);
        final Money dollars = new Money(5.0, usd);
        for (int i = 0; i < 4; i++) {
            final String s = "money/" + i + "/";
            // the first time with the settings as they come
            if (i > 0) {
                Money.conversionType = Money.ConversionType.values()[i - 1];
            }
            call(s + "sum of empty ones", () -> amount.add(new Money(3.0, new Currency())).value());
            call(s + "sum", () -> amount.add(dollars).value());
            call(s + "sum the other way", () -> dollars.add(amount).value());
            call(s + "ratio of empty ones", () -> amount.div(new Money(4.0, new Currency())));
            call(s + "less", () -> amount.less(dollars));
            call(s + "equal", () -> amount.equals(dollars));
            call(s + "two currencies", () -> dollars.add(new Money(1.0, new EURCurrency())).value());
        }
        Money.conversionType = Money.ConversionType.NoConversion;

        final ExchangeRate rate = new ExchangeRate(none, usd, 1.5);
        final ExchangeRateManager manager = ExchangeRateManager.getInstance();
        call("rate/exchange empty", () -> rate.exchange(amount).value());
        call("rate/exchange dollars", () -> rate.exchange(dollars).value());
        call("rate/exchange others", () -> rate.exchange(new Money(1.0, new EURCurrency())).value());
        call("rate/lookup", () -> manager.lookup(none, usd).rate());
        call("rate/lookup the other way", () -> manager.lookup(usd, none).rate());
        call("rate/lookup empty", () -> manager.lookup(none, none).rate());
        call("rate/add", () -> {
            manager.add(rate);
            return true;
        });

        final Date today = new Date(15, Month.January, 2026);
        settings.setEvaluationDate(today);
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.03, new Actual365Fixed()));
        final Map<String, Currency> currencies = new TreeMap<>(Map.of("none", none, "NOK", new NOKCurrency(), "THB",
                new THBCurrency(), "HKD", new HKDCurrency(), "EUR", new EURCurrency()));
        currencies.forEach((name, currency) -> {
            final IborIndex index = new IborIndex("test", new Period(6, TimeUnit.Months), 2, currency, new Target(),
                    BusinessDayConvention.ModifiedFollowing, false, new Actual360(), curve);
            final Supplier<MakeVanillaSwap> maker =
                    () -> new MakeVanillaSwap(new Period(5, TimeUnit.Years), index);
            final Period tenor = new Period(1, TimeUnit.Years);
            call("swap/" + name + "/defaults", () -> maker.get().value().fixedRate());
            call("swap/" + name + "/tenor", () -> maker.get().withFixedLegTenor(tenor).value().fixedRate());
            call("swap/" + name + "/tenor and day count", () -> maker.get().withFixedLegTenor(tenor)
                    .withFixedLegDayCount(new Actual365Fixed()).value().fixedRate());
        });
        assertEquals(EXPECTED.keySet(), called);
        assertEquals(failures.size() + " of " + called.size() + " differ: " + failures, 0, failures.size());
    }

    @Test
    public void equalCurrenciesHaveEqualHashCodes() {
        final Money dollars = new Money(1.0, new USDCurrency());
        assertEquals(new USDCurrency(), dollars.currency());
        assertEquals(new USDCurrency().hashCode(), dollars.currency().hashCode());
    }
}
