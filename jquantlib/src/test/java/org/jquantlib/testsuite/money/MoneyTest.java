/*
 Copyright (C) 2009 Ueli Hofstetter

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
package org.jquantlib.testsuite.money;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.QL;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.currencies.Money;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

//FIXME: http://bugs.jquantlib.org/view.php?id=474
public class MoneyTest {

    public MoneyTest() {
        QL.info("::::: "+this.getClass().getSimpleName()+" :::::");
        QL.info("see testsuite.money.cpp/hpp");
    }

    private static final Currency EUR = new EURCurrency();
    private static final Currency GBP = new GBPCurrency();
    private static final Currency USD = new USDCurrency();
    private static final double EUR_USD = 1.2042;
    private static final double EUR_GBP = 0.6612;

    @After
    public void restore() {
        ExchangeRateManager.getInstance().clear();
        Money.conversionType = Money.ConversionType.NoConversion;
    }

    private static void addRates() {
        ExchangeRateManager.getInstance().clear();
        ExchangeRateManager.getInstance().add(new ExchangeRate(EUR, USD, EUR_USD));
        ExchangeRateManager.getInstance().add(new ExchangeRate(EUR, GBP, EUR_GBP));
    }

    /**
     * {@code (a*3.0 + 2.5*b) - c/5.0 + a * (b/c)}, against the sum without the rounding of the conversions within a
     * cent, as in C++, and against the values that C++ v1.44.1 calculates.
     */
    private static void checkArithmetic(final Money a, final Money b, final Money c, final Money expected) {
        final double ratio = b.div(c);
        final Money product = a.mul(ratio);
        final Money calculated = a.mul(3.0).add(b.mul(2.5)).sub(c.div(5.0)).add(product);
        assertTrue(calculated + " instead of " + expected, calculated.currency().eq(expected.currency()));
        assertEquals(expected.value(), calculated.value(), 0.01);

        final JSONObject cpp = (JSONObject) ReferenceReader.load("currencies/money_arithmetic")
                .getCase(Money.conversionType.name()).expectedRaw();
        final CppComparison comparison = new CppComparison();
        comparison.same("currency", calculated.currency().code(), cpp.getString("code"));
        comparison.tight("ratio", ratio, cpp.getDouble("ratio"));
        comparison.tight("product", product.value(), cpp.getDouble("product"));
        comparison.tight("sum", calculated.value(), cpp.getDouble("value"));
        comparison.verify();
    }

    @Test
    public void testNone() {
        QL.info("Testing money arithmetic without conversions...");
        final Money m1 = Money.multiple(50000.0, EUR);
        final Money m2 = Money.multiple(100000.0, EUR);
        final Money m3 = Money.multiple(500000.0, EUR);
        Money.conversionType = Money.ConversionType.NoConversion;
        checkArithmetic(m1, m2, m3, new Money(m1.value() * 3.0 + 2.5 * m2.value() - m3.value() / 5.0
                + m1.value() * (m2.value() / m3.value()), EUR));
    }

    @Test
    public void testBaseCurrency() {
        QL.info("Testing money arithmetic with conversion to base currency...");
        final Money gbp = Money.multiple(50000.0, GBP);
        final Money eur = Money.multiple(100000.0, EUR);
        final Money usd = Money.multiple(500000.0, USD);
        addRates();
        Money.conversionType = Money.ConversionType.BaseCurrencyConversion;
        Money.baseCurrency = EUR;
        final double gbpInEur = gbp.value() / EUR_GBP;
        final double usdInEur = usd.value() / EUR_USD;
        checkArithmetic(gbp, eur, usd, new Money(gbpInEur * 3.0 + 2.5 * eur.value() - usdInEur / 5.0
                + gbpInEur * eur.value() / usdInEur, EUR));
    }

    @Test
    public void testAutomated() {
        QL.info("Testing money arithmetic with automated conversion...");
        final Money gbp = Money.multiple(50000.0, GBP);
        final Money eur = Money.multiple(100000.0, EUR);
        final Money usd = Money.multiple(500000.0, USD);
        addRates();
        Money.conversionType = Money.ConversionType.AutomatedConversion;
        checkArithmetic(gbp, eur, usd, new Money(gbp.value() * 3.0 + 2.5 * (eur.value() * EUR_GBP)
                - usd.value() * EUR_GBP / EUR_USD / 5.0
                + gbp.value() * eur.value() / (usd.value() / EUR_USD), GBP));
    }


    /**
     * Faithful port of test-suite/money.cpp testComparisons.
     * <p>
     * Sweeps the three {@link Money.ConversionType} modes and verifies the
     * comparison operators (==, !=, <, <=, >, >=, close, close_enough) behave
     * the same in Java as in C++ v1.44.1, including the cross-currency
     * conversions enabled under AutomatedConversion and BaseCurrencyConversion.
     */
    @Test
    public void testComparisons() {
        QL.info("Testing money comparisons...");

        final Money.ConversionType[] modes = new Money.ConversionType[] {
                Money.ConversionType.AutomatedConversion,
                Money.ConversionType.NoConversion,
                Money.ConversionType.BaseCurrencyConversion,
        };

        for (final Money.ConversionType conversionType : modes) {
            addRates();
            Money.conversionType = conversionType;
            if (conversionType == Money.ConversionType.BaseCurrencyConversion) {
                Money.baseCurrency = EUR;
            }

            // equality
            assertTrue("eq same-currency", new Money(123.45, EUR).equals(new Money(123.45, EUR)));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("eq cross-currency", new Money(1, EUR).equals(new Money(EUR_USD, USD)));
            }

            // unequal
            assertTrue("ne same-currency", new Money(1, EUR).notEquals(new Money(2, EUR)));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("ne cross-currency", new Money(1, EUR).notEquals(new Money(100, USD)));
            }

            // less than
            assertTrue("lt same-currency", new Money(1, EUR).less(new Money(2, EUR)));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("lt cross-currency", new Money(1, EUR).less(new Money(100, USD)));
            }

            // less or equal than
            assertTrue("le strict",  new Money(1, EUR).lessEquals(new Money(2, EUR)));
            assertTrue("le equal",   new Money(2, EUR).lessEquals(new Money(2, EUR)));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("le cross-currency", new Money(1, EUR).lessEquals(new Money(100, USD)));
            }

            // greater than
            assertTrue("gt same-currency", new Money(2, EUR).greater(new Money(1, EUR)));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("gt cross-currency", new Money(100, EUR).greater(new Money(1, USD)));
            }

            // greater or equal than
            assertTrue("ge strict",  new Money(2, EUR).greaterEqual(new Money(1, EUR)));
            assertTrue("ge equal",   new Money(2, EUR).greaterEqual(new Money(2, EUR)));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("ge cross-currency", new Money(100, EUR).greaterEqual(new Money(1, USD)));
            }

            // close (within 42 ulps; same default as C++ close())
            assertTrue("close exact",  new Money(1, EUR).close(new Money(1, EUR), 42));
            assertTrue("close eps",    new Money(1 + 1e-15, EUR).close(new Money(1, EUR), 42));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("close cross-currency exact",
                        new Money(1, EUR).close(new Money(EUR_USD, USD), 42));
                assertTrue("close cross-currency eps",
                        new Money(1 + 1e-15, EUR).close(new Money(EUR_USD, USD), 42));
            }

            // close_enough
            assertTrue("close_enough exact", new Money(1, EUR).close_enough(new Money(1, EUR), 42));
            assertTrue("close_enough eps",   new Money(1 + 1e-15, EUR).close_enough(new Money(1, EUR), 42));
            if (conversionType != Money.ConversionType.NoConversion) {
                assertTrue("close_enough cross-currency exact",
                        new Money(1, EUR).close_enough(new Money(EUR_USD, USD), 42));
                assertTrue("close_enough cross-currency eps",
                        new Money(1 + 1e-15, EUR).close_enough(new Money(EUR_USD, USD), 42));
            }

            ExchangeRateManager.getInstance().clear();
            Money.conversionType = Money.ConversionType.NoConversion;
        }
    }

}
