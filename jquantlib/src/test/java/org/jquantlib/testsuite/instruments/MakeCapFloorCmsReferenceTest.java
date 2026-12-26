/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.MakeCapFloor;
import org.jquantlib.instruments.MakeCms;
import org.jquantlib.instruments.Swap;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Caps, floors and constant-maturity swaps built by {@link MakeCapFloor} and {@link MakeCms} against C++, for every
 * constructor and every setter. Reference:
 * {@code migration-harness/cpp/probes/instruments/make_capfloor_cms_probe.cpp}.
 */
public class MakeCapFloorCmsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/make_capfloor_cms");
    private static final Date TODAY = new Date(15, Month.January, 2024);
    private static final Date EFFECTIVE = new Date(20, Month.March, 2024);
    private static final BusinessDayConvention PRECEDING = BusinessDayConvention.Preceding;
    private static final BusinessDayConvention UNADJUSTED = BusinessDayConvention.Unadjusted;
    private static final DateGeneration.Rule FORWARD = DateGeneration.Rule.Forward;

    private final ReferenceCheck check = new ReferenceCheck();
    private final List<String> compared = new ArrayList<>();
    private Date savedDate;
    private Handle<YieldTermStructure> discount;
    private IborIndex euribor6m;
    private IborIndex euribor3m;
    private SwapIndex swapIndex;
    private BlackCapFloorEngine black;
    private AnalyticHaganPricer pricer;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        final Handle<YieldTermStructure> forward = flat(0.030);
        discount = flat(0.025);
        euribor6m = new Euribor6M(forward);
        euribor3m = new Euribor3M(forward);
        swapIndex = new EuriborSwapIsdaFixA(years(10), forward);
        black = new BlackCapFloorEngine(discount, 0.20, new Actual365Fixed());
        pricer = new AnalyticHaganPricer(
                new Handle<SwaptionVolatilityStructure>(new ConstantSwaptionVolatility(TODAY, new Target(),
                        BusinessDayConvention.Following, 0.16, new Actual365Fixed())),
                GFunctionFactory.YieldCurveModel.Standard, new Handle<Quote>(new SimpleQuote(0.01)));
    }

    @After
    public void restore() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static Period years(final int n) {
        return new Period(n, TimeUnit.Years);
    }

    private static Period months(final int n) {
        return new Period(n, TimeUnit.Months);
    }

    private static Period days(final int n) {
        return new Period(n, TimeUnit.Days);
    }

    private void leg(final String what, final JSONArray cpp, final Leg leg) {
        check.same(what + " size", cpp.length(), leg::size);
        for (int i = 0; i < Math.min(cpp.length(), leg.size()); i++) {
            final JSONObject expected = cpp.getJSONObject(i);
            final Coupon c = (Coupon) leg.get(i);
            final String name = what + " " + i;
            check.date(name + " payment", expected.get("payment"), c::date);
            check.date(name + " start", expected.get("start"), c::accrualStartDate);
            check.date(name + " end", expected.get("end"), c::accrualEndDate);
            check.value(name + " nominal", expected.get("nominal"), c::nominal);
            check.value(name + " accrual period", expected.get("accrual_period"), c::accrualPeriod);
        }
    }

    private void cap(final String method, final Supplier<MakeCapFloor> make) {
        final String name = "cap/" + method;
        compared.add(name);
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if (cpp instanceof String) {
            check.error(name, cpp, () -> make.get().value().NPV());
            return;
        }
        final JSONObject expected = (JSONObject) cpp;
        final CapFloor cap = make.get().value();
        check.values(name + " rates", expected.get("rates"),
                () -> (cap.type() == CapFloor.Type.Cap ? cap.capRates() : cap.floorRates()).stream()
                        .mapToDouble(Double::doubleValue).toArray());
        check.date(name + " start", expected.get("start"), cap::startDate);
        check.date(name + " maturity", expected.get("maturity"), cap::maturityDate);
        leg(name, expected.getJSONArray("leg"), cap.floatingLeg());
        check.value(name + " npv", expected.get("npv"), cap::NPV);
    }

    private void cms(final String method, final Supplier<MakeCms> make) {
        final String name = "cms/" + method;
        compared.add(name);
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if (cpp instanceof String) {
            check.error(name, cpp, () -> make.get().value().NPV());
            return;
        }
        final JSONObject expected = (JSONObject) cpp;
        final Swap swap = make.get().value();
        check.date(name + " start", expected.get("start"), swap::startDate);
        check.date(name + " maturity", expected.get("maturity"), swap::maturityDate);
        for (int i = 0; i < 2; i++) {
            final int j = i;
            check.same(name + " payer " + j, expected.getJSONArray("payer").get(j), () -> swap.payer(j));
            leg(name + " leg " + j, expected.getJSONArray("legs").getJSONArray(j), swap.leg(j));
            check.value(name + " leg npv " + j, expected.getJSONArray("leg_npv").get(j), () -> swap.legNPV(j));
            check.value(name + " leg bps " + j, expected.getJSONArray("leg_bps").get(j), () -> swap.legBPS(j));
        }
    }

    private void assertAllCompared(final String prefix) {
        check.assertNoDifference();
        assertEquals(REFERENCE.caseNames().stream().filter(n -> n.startsWith(prefix)).toList(), compared);
    }

    private MakeCapFloor cap() {
        return cap(CapFloor.Type.Cap);
    }

    private MakeCapFloor cap(final CapFloor.Type type) {
        return new MakeCapFloor(type, years(3), euribor6m).withPricingEngine(black);
    }

    private MakeCms cms() {
        return new MakeCms(years(2), swapIndex, euribor3m).withCmsCouponPricer(pricer);
    }

    @Test
    public void capsAndFloors() {
        final CapFloor.Type cap = CapFloor.Type.Cap;
        cap("defaults", this::cap);
        cap("bachelier", () -> cap()
                .withPricingEngine(new BachelierCapFloorEngine(discount, 0.01, new Actual365Fixed())));
        cap("no engine", () -> new MakeCapFloor(cap, years(3), euribor6m));
        cap("constructor", () -> new MakeCapFloor(cap, years(3), euribor6m, 0.035).withPricingEngine(black));
        cap("constructor, forward start", () -> new MakeCapFloor(CapFloor.Type.Floor, years(3), euribor6m, 0.035,
                years(1)).withPricingEngine(black));
        cap("withStrike", () -> cap().withStrike(0.035));
        cap("withStrike, floor", () -> cap(CapFloor.Type.Floor).withStrike(0.035));
        cap("withStrike taken back", () -> cap().withStrike(0.035).withStrike(Constants.NULL_REAL));
        cap("withForwardStart", () -> cap().withForwardStart(years(1)));
        cap("withForwardStart, no months", () -> cap().withForwardStart(months(0)));
        cap("withForwardStart taken back", () -> cap().withForwardStart(years(1)).withForwardStart(days(0)));
        cap("withEffectiveDate", () -> cap().withEffectiveDate(EFFECTIVE, false));
        cap("withEffectiveDate, first caplet excluded", () -> cap().withEffectiveDate(EFFECTIVE, true));
        cap("effective date, then forward start",
                () -> cap().withEffectiveDate(EFFECTIVE, true).withForwardStart(years(1)));
        cap("forward start, then effective date",
                () -> cap().withForwardStart(years(1)).withEffectiveDate(EFFECTIVE, true));
        cap("withNominal", () -> cap().withNominal(250.0));
        cap("withTenor", () -> cap().withTenor(months(3)));
        cap("withCalendar", () -> cap().withCalendar(new UnitedKingdom()).withForwardStart(days(75)));
        cap("withConvention", () -> cap().withForwardStart(days(4)).withConvention(PRECEDING));
        cap("withTerminationDateConvention",
                () -> cap().withForwardStart(days(3)).withTerminationDateConvention(UNADJUSTED));
        cap("withRule", () -> cap().withTenor(months(4)).withForwardStart(months(1)).withRule(FORWARD));
        cap("withEndOfMonth",
                () -> cap().withEffectiveDate(new Date(29, Month.February, 2024), false).withEndOfMonth());
        cap("withFirstDate", () -> cap().withFirstDate(new Date(17, Month.April, 2024)));
        cap("withNextToLastDate",
                () -> cap().withRule(FORWARD).withNextToLastDate(new Date(19, Month.October, 2026)));
        cap("withDayCount", () -> cap().withDayCount(new Thirty360(Thirty360.Convention.BondBasis)));
        cap("asOptionlet", () -> cap().asOptionlet());
        cap("asOptionlet false", () -> cap().asOptionlet().asOptionlet(false));
        new Settings().setEvaluationDate(new Date(13, Month.January, 2024));
        cap("from a Saturday", () -> cap().withStrike(0.035));
        assertAllCompared("cap/");
    }

    @Test
    public void constantMaturitySwaps() {
        final Date monthEnd = new Date(29, Month.February, 2024);
        final Date first = new Date(19, Month.February, 2024);
        final Date nextToLast = new Date(17, Month.November, 2025);
        final Calendar uk = new UnitedKingdom();
        cms("defaults", this::cms);
        cms("no pricer", () -> new MakeCms(years(2), swapIndex, euribor3m));
        cms("index of the swap index", () -> new MakeCms(years(2), swapIndex).withCmsCouponPricer(pricer));
        cms("constructor", () -> new MakeCms(years(2), swapIndex, euribor3m, 0.001).withCmsCouponPricer(pricer));
        cms("constructor, forward start",
                () -> new MakeCms(years(2), swapIndex, euribor3m, 0.001, days(10)).withCmsCouponPricer(pricer));
        cms("constructor, index of the swap index",
                () -> new MakeCms(years(2), swapIndex, 0.001).withCmsCouponPricer(pricer));
        cms("constructor, index of the swap index, forward start",
                () -> new MakeCms(years(2), swapIndex, 0.001, months(1)).withCmsCouponPricer(pricer));
        cms("withIborSpread", () -> cms().withIborSpread(0.002));
        cms("withIborSpread null", () -> cms().withIborSpread(Constants.NULL_REAL));
        cms("withForwardStart", () -> cms().withForwardStart(months(1)));
        cms("withEffectiveDate", () -> cms().withForwardStart(months(1)).withEffectiveDate(EFFECTIVE));
        cms("withEffectiveDate taken back", () -> cms().withEffectiveDate(EFFECTIVE).withEffectiveDate(new Date()));
        cms("receiveCms", () -> cms().receiveCms());
        cms("receiveCms false", () -> cms().receiveCms().receiveCms(false));
        cms("withNominal", () -> cms().withNominal(250.0));
        cms("withAtmSpread", () -> cms().withIborSpread(0.002).withAtmSpread());
        cms("withAtmSpread, no pricer", () -> new MakeCms(years(2), swapIndex, euribor3m).withAtmSpread());
        cms("withAtmSpread false", () -> cms().withIborSpread(0.002).withAtmSpread().withAtmSpread(false));
        cms("withDiscountingTermStructure", () -> cms().withDiscountingTermStructure(discount));
        cms("withCmsLegTenor", () -> cms().withCmsLegTenor(months(6)));
        cms("withCmsLegCalendar", () -> cms().withForwardStart(days(75)).withCmsLegCalendar(uk));
        cms("withCmsLegConvention", () -> cms().withForwardStart(days(3)).withCmsLegConvention(PRECEDING));
        cms("withCmsLegTerminationDateConvention",
                () -> cms().withForwardStart(days(3)).withCmsLegTerminationDateConvention(UNADJUSTED));
        cms("withCmsLegRule", () -> cms().withCmsLegTenor(months(5)).withCmsLegRule(FORWARD));
        cms("withCmsLegEndOfMonth", () -> cms().withEffectiveDate(monthEnd).withCmsLegEndOfMonth());
        cms("withCmsLegFirstDate", () -> cms().withCmsLegFirstDate(first));
        cms("withCmsLegNextToLastDate",
                () -> cms().withCmsLegRule(FORWARD).withCmsLegNextToLastDate(nextToLast));
        cms("withCmsLegDayCount", () -> cms().withCmsLegDayCount(new Thirty360(Thirty360.Convention.BondBasis)));
        cms("withFloatingLegTenor", () -> cms().withFloatingLegTenor(months(6)));
        cms("withFloatingLegCalendar", () -> cms().withForwardStart(days(75)).withFloatingLegCalendar(uk));
        cms("withFloatingLegConvention",
                () -> cms().withForwardStart(days(3)).withFloatingLegConvention(PRECEDING));
        cms("withFloatingLegTerminationDateConvention",
                () -> cms().withForwardStart(days(3)).withFloatingLegTerminationDateConvention(UNADJUSTED));
        cms("withFloatingLegRule", () -> cms().withFloatingLegTenor(months(5)).withFloatingLegRule(FORWARD));
        cms("withFloatingLegEndOfMonth", () -> cms().withEffectiveDate(monthEnd).withFloatingLegEndOfMonth());
        cms("withFloatingLegFirstDate", () -> cms().withFloatingLegFirstDate(first));
        cms("withFloatingLegNextToLastDate",
                () -> cms().withFloatingLegRule(FORWARD).withFloatingLegNextToLastDate(nextToLast));
        cms("withFloatingLegDayCount",
                () -> cms().withFloatingLegDayCount(new Thirty360(Thirty360.Convention.BondBasis)));
        new Settings().setEvaluationDate(new Date(13, Month.January, 2024));
        cms("from a Saturday", this::cms);
        assertAllCompared("cms/");
    }
}
