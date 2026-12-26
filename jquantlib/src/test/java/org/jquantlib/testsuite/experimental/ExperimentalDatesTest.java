/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.List;
import java.util.TreeMap;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Money;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.commodities.BarrelUnitOfMeasure;
import org.jquantlib.experimental.commodities.CommodityCashFlow;
import org.jquantlib.experimental.commodities.CommodityCurve;
import org.jquantlib.experimental.commodities.CommodityIndex;
import org.jquantlib.experimental.commodities.CommodityType;
import org.jquantlib.experimental.commodities.DateInterval;
import org.jquantlib.experimental.commodities.EnergyDailyPosition;
import org.jquantlib.experimental.commodities.ExchangeContract;
import org.jquantlib.experimental.commodities.PricingPeriod;
import org.jquantlib.experimental.commodities.Quantity;
import org.jquantlib.experimental.credit.AtomicDefault;
import org.jquantlib.experimental.credit.BankruptcyEvent;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.BilinearBaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.DefaultEvent;
import org.jquantlib.experimental.credit.DefaultType;
import org.jquantlib.experimental.credit.InterpolatedAffineHazardRateCurve;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.Restructuring;
import org.jquantlib.experimental.credit.RiskyAssetSwapOption;
import org.jquantlib.experimental.credit.SaddlePointLossModel;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.DateCopies;
import org.jquantlib.testsuite.util.DateCopies.Given;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The classes for credit and for commodities own their dates, as in C++ where a date is a value. */
public class ExperimentalDatesTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Currency USD = new USDCurrency();
    private static final CommodityType OIL = new CommodityType("WTI", "WTI Crude Oil");

    private final DateCopies copies = new DateCopies();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Given().day(0));
    }

    private static CommodityCurve curve(final Date... dates) {
        return new CommodityCurve("WTI", OIL, USD, new BarrelUnitOfMeasure(), new NullCalendar(), List.of(dates),
                List.of(70.0, 72.0));
    }

    @Test
    public void commodities() {
        final Money money = new Money(USD, 1.0);
        final Quantity quantity = new Quantity(OIL, new BarrelUnitOfMeasure(), 100.0);
        copies.check("DateInterval", given -> new DateInterval(given.day(0), given.day(30)));
        copies.check("PricingPeriod",
                given -> new PricingPeriod(given.day(0), given.day(30), given.day(35), quantity));
        copies.check("ExchangeContract",
                given -> new ExchangeContract("F", given.day(30), given.day(40), given.day(70)));
        copies.check("CommodityCashFlow",
                given -> new CommodityCashFlow(given.day(30), money, money, money, money, 1.0, 1.0, true));
        copies.check("EnergyDailyPosition", given -> new EnergyDailyPosition(given.day(1), 1.0, 2.0, false));
        copies.check("CommodityCurve", given -> curve(given.day(0), given.day(365)));
        copies.check("CommodityCurve, setPrices", given -> {
            final CommodityCurve c = new CommodityCurve("WTI", OIL, USD, new BarrelUnitOfMeasure(),
                    new NullCalendar());
            final TreeMap<Date, Double> prices = new TreeMap<>();
            prices.put(given.day(0), 70.0);
            prices.put(given.day(365), 72.0);
            c.setPrices(prices);
            return c;
        });
        copies.assertAllOwned();
    }

    /** The intersection of two intervals does not share its ends with them, and the index keeps its quotes. */
    @Test
    public void datesOfOtherObjects() {
        final Given given = new Given();
        final DateInterval first = new DateInterval(given.day(0), given.day(30));
        final DateInterval both = first.intersection(new DateInterval(given.day(10), given.day(60)));
        both.startDate().addAssign(1000);
        both.endDate().addAssign(1000);
        assertEquals(given.day(30), first.endDate());
        assertEquals(new DateInterval(given.day(10), given.day(30)), both);

        final CommodityIndex index = new CommodityIndex("own dates", OIL, USD, new BarrelUnitOfMeasure(),
                new NullCalendar(), 1.0, curve(given.day(0), given.day(365)), List.of(), 0);
        final Date quoted = given.day(-1);
        index.addFixing(quoted, 70.0);
        index.lastQuoteDate().addAssign(1000);
        assertEquals(given.day(-1), index.lastQuoteDate());

        final Date d = given.day(5);
        curve(given.day(0), given.day(365)).underlyingPriceDate(d, List.of(), 1).addAssign(1000);
        assertEquals(given.day(5), d);
    }

    @Test
    public void credit() {
        final DefaultType type = new DefaultType(AtomicDefault.Type.Bankruptcy, Restructuring.XR);
        copies.check("DefaultEvent",
                given -> new DefaultEvent(given.day(0), type, USD, Seniority.SnrFor, given.day(30), 0.4));
        copies.check("DefaultSettlement", given -> new DefaultEvent(given.day(0), type, USD, Seniority.SnrFor,
                given.day(30), 0.4).settlement());
        copies.check("DefaultSettlement with recoveries", given -> new DefaultEvent(given.day(0), type, USD,
                Seniority.SnrFor, given.day(30), java.util.Map.of(Seniority.SnrFor, 0.4)).settlement());
        copies.check("BankruptcyEvent",
                given -> new BankruptcyEvent(given.day(0), USD, Seniority.SnrFor, given.day(30), 0.4));
        copies.check("RiskyAssetSwapOption", given -> new RiskyAssetSwapOption(null, given.day(365), 0.01, 0.2));
        copies.check("SaddlePercObjFunction",
                given -> new SaddlePointLossModel.SaddlePercObjFunction(null, 0.9, given.day(365)));
        copies.check("Basket", given -> {
            final Pool pool = new Pool();
            pool.add("N", new Issuer(), new NorthAmericaCorpDefaultKey(USD, Seniority.SnrFor,
                    new Period(0, TimeUnit.Weeks), 1.0));
            return baskets.track(new Basket(given.day(0), List.of("N"), List.of(1.0), pool));
        });
        copies.check("BilinearBaseCorrelationTermStructure", given -> {
            final Handle<Quote> quote = new Handle<>(new SimpleQuote(0.3));
            return new BilinearBaseCorrelationTermStructure(0, new NullCalendar(),
                    BusinessDayConvention.Unadjusted, List.of(new Period(1, TimeUnit.Years),
                            new Period(3, TimeUnit.Years)), List.of(0.03, 0.06),
                    List.of(List.of(quote, quote), List.of(quote, quote)), new Actual365Fixed());
        });
        copies.check("InterpolatedAffineHazardRateCurve",
                given -> new InterpolatedAffineHazardRateCurve<>(BackwardFlat.class,
                        new Date[] {given.day(0), given.day(365)}, new double[] {0.01, 0.02}, new Actual365Fixed(),
                        new CoxIngersollRoss(0.02, 0.03, 0.4, 0.1)));
        copies.assertAllOwned();
    }

    /** No date of settlement means that the event is not settled, also in Java where it can be null. */
    @Test
    public void eventThatIsNotSettled() {
        final DefaultType type = new DefaultType(AtomicDefault.Type.Bankruptcy, Restructuring.XR);
        assertFalse(new DefaultEvent(new Given().day(0), type, USD, Seniority.SnrFor, null, 0.4).hasSettled());
        assertFalse(new DefaultEvent(new Given().day(0), type, USD, Seniority.SnrFor, new Date(), 0.4).hasSettled());
    }
}
