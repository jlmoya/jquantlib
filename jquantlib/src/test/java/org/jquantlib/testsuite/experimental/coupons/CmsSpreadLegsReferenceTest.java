/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.coupons;

import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The index of a CMS spread, its name, fixings and refusals; the coupons and legs on it; and the three kinds of digital
 * legs, which are built by the same class. Reference:
 * {@code migration-harness/cpp/probes/experimental/coupons/cms_spread_legs_probe.cpp}.
 */
public class CmsSpreadLegsReferenceTest {

    private static final double NONE = Constants.NULL_REAL;

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date YESTERDAY = new Date(15, Month.September, 2015);

    private final ReferenceReader reference = ReferenceReader.load("experimental/coupons/cms_spread_legs");
    private final ReferenceCheck check = new ReferenceCheck();
    private final Calendar target = new Target();
    private final DayCounter thirty = new Thirty360(Thirty360.Convention.BondBasis);

    private Date savedDate;
    private boolean savedEnforce;
    private IborIndex euribor;
    private SwapIndex cms10;
    private SwapIndex cms2;
    private SwapSpreadIndex spread;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate();
        savedEnforce = new Settings().isEnforcesTodaysHistoricFixings();
        new Settings().setEvaluationDate(TODAY);
        new Settings().setEnforcesTodaysHistoricFixings(false);
        IndexManager.getInstance().clearHistories();
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        euribor = new Euribor(months(6), curve);
        cms10 = new EuriborSwapIsdaFixA(years(10), curve);
        cms2 = new EuriborSwapIsdaFixA(years(2), curve);
        spread = new SwapSpreadIndex("spread", cms10, cms2);
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEnforcesTodaysHistoricFixings(savedEnforce);
        new Settings().setEvaluationDate(savedDate);
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Array values(final double... x) {
        return new Array(x);
    }

    private JSONObject cpp(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    //
    // the index
    //

    @Test
    public void names() {
        final JSONObject e = cpp("names");
        check.same("default gearings", e.get("default gearings"), spread::name);
        check.same("own gearings", e.get("own gearings"),
                () -> new SwapSpreadIndex("spread", cms10, cms2, 1.23456789, -20.0).name());
        check.same("rounded gearings", e.get("rounded gearings"),
                () -> new SwapSpreadIndex("spread", cms10, cms2, 0.00015, -0.00001).name());
        check.same("family", e.get("family"), spread::familyName);
        check.assertNoDifference();
    }

    private void fixing(final String name, final Supplier<Double> calculated) {
        final Object e = cpp("fixings").get(name);
        if ("null".equals(e)) {
            check.value(name, NONE, calculated::get);
        } else if (e instanceof String) {
            check.error(name, e, calculated::get);
        } else {
            check.value(name, e, calculated::get);
        }
    }

    @Test
    public void fixings() {
        fixing("yesterday, none known", () -> spread.fixing(YESTERDAY));
        fixing("today, none known", () -> spread.fixing(TODAY));
        fixing("past, none known", () -> spread.pastFixing(YESTERDAY));
        cms10.addFixing(YESTERDAY, 0.021);
        cms10.addFixing(TODAY, 0.022);
        fixing("yesterday, one known", () -> spread.fixing(YESTERDAY));
        fixing("today, one known", () -> spread.fixing(TODAY));
        fixing("today, one known, forecast", () -> spread.fixing(TODAY, true));
        new Settings().setEnforcesTodaysHistoricFixings(true);
        fixing("today, one known, enforced", () -> spread.fixing(TODAY));
        new Settings().setEnforcesTodaysHistoricFixings(false);
        cms2.addFixing(YESTERDAY, 0.011);
        cms2.addFixing(TODAY, 0.012);
        fixing("yesterday", () -> spread.fixing(YESTERDAY));
        fixing("today", () -> spread.fixing(TODAY));
        fixing("today, forecast", () -> spread.fixing(TODAY, true));
        fixing("past", () -> spread.pastFixing(YESTERDAY));
        fixing("on a holiday", () -> spread.fixing(new Date(19, Month.September, 2015)));
        fixing("past, on a holiday", () -> spread.pastFixing(new Date(12, Month.September, 2015)));
        fixing("later", () -> spread.fixing(new Date(16, Month.March, 2016)));
        check.assertNoDifference();
    }

    private void pair(final String name, final SwapIndex first, final SwapIndex second) {
        check.error(name, cpp("refused").get(name), () -> new SwapSpreadIndex("spread", first, second));
    }

    private SwapIndex swapIndex(final int fixingDays, final Currency currency, final Calendar calendar,
            final Period tenor, final BusinessDayConvention convention, final DayCounter dayCounter) {
        return new SwapIndex("other", years(5), fixingDays, currency, calendar, tenor, convention, dayCounter,
                euribor);
    }

    @Test
    public void refusedByTheIndex() {
        final BusinessDayConvention modified = BusinessDayConvention.ModifiedFollowing;
        final Currency eur = new EURCurrency();
        pair("fixing days", cms10, swapIndex(1, eur, target, years(1), modified, thirty));
        pair("calendar", cms10, swapIndex(2, eur, new UnitedKingdom(), years(1), modified, thirty));
        pair("currency", cms10, swapIndex(2, new USDCurrency(), target, years(1), modified, thirty));
        pair("day counter", cms10, swapIndex(2, eur, target, years(1), modified, new Actual360()));
        pair("tenor", cms10, swapIndex(2, eur, target, months(6), modified, thirty));
        pair("convention", swapIndex(2, eur, target, years(1), BusinessDayConvention.Following, thirty),
                swapIndex(2, eur, target, years(1), BusinessDayConvention.Unadjusted, thirty));
        check.error("maturity", cpp("refused").get("maturity"), () -> spread.maturityDate(TODAY));
        check.error("native fixing", cpp("refused").get("native fixing"), () -> spread.addFixing(YESTERDAY, 0.01));
        check.assertNoDifference();
    }
}
