/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.termstructures;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.List;
import java.util.stream.Stream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.IborCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightOvernightBasisSwapRateHelper;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.FedFunds;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * Dates, coupons, implied quotes and messages of the three basis swap rate helpers against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/termstructures/basis_swap_rate_helpers_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class BasisSwapRateHelpersReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/termstructures/basis_swap_rate_helpers");

    private final String name;

    public BasisSwapRateHelpersReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    private static RateHelper helper(final JSONObject in, final Handle<YieldTermStructure> known,
            final Handle<YieldTermStructure> discount) {
        final Handle<Quote> basis = new Handle<Quote>(new SimpleQuote(0.0010));
        final Period tenor = new Period(in.getInt("months"), TimeUnit.Months);
        final boolean endOfMonth = in.getBoolean("end_of_month");
        final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
        final Period threeMonths = new Period(3, TimeUnit.Months);
        final Period sixMonths = new Period(6, TimeUnit.Months);
        return switch (in.getString("kind")) {
            case "overnight_ibor" -> new OvernightIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention,
                    endOfMonth, new Sofr(known), new USDLibor(sixMonths), discount);
            case "ibor_ibor_base" -> new IborIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention, endOfMonth,
                    new USDLibor(threeMonths), new USDLibor(sixMonths, known), discount, true);
            case "ibor_ibor_other" -> new IborIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention,
                    endOfMonth, new USDLibor(threeMonths, known), new USDLibor(sixMonths), discount, false);
            default -> throw new IllegalArgumentException(in.getString("kind"));
        };
    }

    private static YieldTermStructure curve(final Date today, final double... rates) {
        final Date[] dates = { today, today.add(new Period(3, TimeUnit.Years)),
                today.add(new Period(40, TimeUnit.Years)) };
        return new InterpolatedZeroCurve<Linear>(Linear.class, dates, rates, new Actual365Fixed());
    }

    @After
    public void restoreParCoupons() {
        IborCoupon.Settings.getInstance().createAtParCoupons();
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        if (name.startsWith("options/")) {
            checkOptions(in, expected);
        } else if (name.startsWith("moving/")) {
            checkMovingDates(in, expected.getJSONArray("rows"));
        } else if (name.startsWith("error/")) {
            checkMessage(in, expected.getString("message"));
        } else if (expected.has("rows")) {
            checkDates(in, expected.getJSONArray("rows"));
        } else {
            checkQuote(in, expected.getDouble("implied_quote"));
        }
        new Settings().evaluationDate().deleteObservers();
    }

    private static void checkDates(final JSONObject in, final JSONArray rows) {
        for (int i = 0; i < rows.length(); i++) {
            final String row = rows.getString(i);
            final Date today = new Date(Long.parseLong(row.substring(0, row.indexOf(' '))));
            new Settings().setEvaluationDate(today);
            final Handle<YieldTermStructure> flat =
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.02, new Actual365Fixed()));
            final RateHelper helper = helper(in, flat, flat);
            assertEquals("evaluation date " + today + ", " + in.getString("columns"), row,
                    today.serialNumber() + " " + helper.earliestDate().serialNumber() + " "
                            + helper.maturityDate().serialNumber() + " "
                            + helper.latestRelevantDate().serialNumber() + " "
                            + helper.pillarDate().serialNumber() + " " + helper.latestDate().serialNumber());
            // otherwise the next date change would rebuild every helper made so far
            new Settings().evaluationDate().deleteObservers();
        }
    }

    private static void checkQuote(final JSONObject in, final double expected) {
        final Date today = new Date(28, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        if (!in.getBoolean("par")) {
            IborCoupon.Settings.getInstance().createIndexedCoupons();
        }
        final Handle<YieldTermStructure> known =
                new Handle<YieldTermStructure>(curve(today, 0.010, 0.025, 0.040));
        final Handle<YieldTermStructure> discount = in.getBoolean("external_discount")
                ? new Handle<YieldTermStructure>(curve(today, 0.050, 0.060, 0.070))
                : new Handle<YieldTermStructure>();
        final RateHelper helper = helper(in, known, discount);
        helper.setTermStructure(curve(today, 0.012, 0.030, 0.043));
        final double actual = helper.impliedQuote();
        assertEquals("implied quote", expected, actual, 1.0e-12 * Math.abs(expected));
    }

    private static Handle<YieldTermStructure> known(final Date today) {
        return new Handle<YieldTermStructure>(curve(today, 0.010, 0.025, 0.040));
    }

    private static Handle<YieldTermStructure> discount(final Date today) {
        return new Handle<YieldTermStructure>(curve(today, 0.050, 0.060, 0.070));
    }

    private static StubIndexSelection stubs(final String convention, final Handle<YieldTermStructure> known) {
        if (convention.isEmpty()) {
            return new StubIndexSelection();
        }
        return new StubIndexSelection(
                convention.equals("closest") ? StubIndexSelection.Convention.ClosestIndex
                        : StubIndexSelection.Convention.Interpolated,
                Stream.of(1, 3, 6).map(n -> new USDLibor(new Period(n, TimeUnit.Months), known)).toList());
    }

    private static RateAveraging.Type averaging(final boolean simple) {
        return simple ? RateAveraging.Type.Simple : RateAveraging.Type.Compound;
    }

    /** With every argument of the inputs. */
    private static RateHelper build(final JSONObject in, final Handle<YieldTermStructure> known,
            final Handle<YieldTermStructure> discount) {
        final boolean bootstrapBase = in.getBoolean("bootstrap_base");
        final Handle<YieldTermStructure> none = new Handle<YieldTermStructure>();
        final Handle<YieldTermStructure> baseCurve = bootstrapBase ? none : known;
        final Handle<YieldTermStructure> otherCurve = bootstrapBase ? known : none;
        final Handle<YieldTermStructure> discounting = in.getBoolean("external_discount") ? discount : none;
        final Handle<Quote> basis = new Handle<Quote>(new SimpleQuote(0.0010));
        final Period tenor = new Period(in.getInt("months"), TimeUnit.Months);
        final Calendar calendar = new UnitedStates(UnitedStates.Market.GOVERNMENTBOND);
        final BusinessDayConvention convention = BusinessDayConvention.ModifiedFollowing;
        final boolean endOfMonth = in.getBoolean("end_of_month");
        final int lag = in.getInt("payment_lag");
        final Frequency frequency = in.isNull("frequency") ? null : Frequency.valueOf(in.getInt("frequency"));
        final Boolean indexed = in.isNull("indexed") ? null : in.getBoolean("indexed");
        final DateGeneration.Rule rule = DateGeneration.Rule.values()[in.getInt("rule")];
        final StubIndexSelection stub = stubs(in.getString("stub"), known);
        final StubIndexSelection badStub = stubs(in.getString("bad_stub"), known);
        final boolean noBase = in.getString("null").equals("base");
        final boolean noOther = in.getString("null").equals("other");
        final IborIndex sixMonths = noOther ? null : new USDLibor(new Period(6, TimeUnit.Months), otherCurve);
        return switch (in.getString("kind")) {
            case "ibor_ibor" -> new IborIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention, endOfMonth,
                    noBase ? null : new USDLibor(new Period(3, TimeUnit.Months), baseCurve), sixMonths, discounting,
                    bootstrapBase, indexed, rule, lag, bootstrapBase ? badStub : stub,
                    bootstrapBase ? stub : badStub);
            case "overnight_ibor" -> new OvernightIborBasisSwapRateHelper(basis, tenor, 2, calendar, convention,
                    endOfMonth, noBase ? null : new Sofr(baseCurve), sixMonths, discounting, bootstrapBase, lag,
                    frequency, indexed, rule, averaging(in.getBoolean("base_simple")), in.getBoolean("telescopic"),
                    in.getBoolean("on_ibor_leg"), bootstrapBase ? stub : badStub);
            case "overnight_overnight" -> new OvernightOvernightBasisSwapRateHelper(basis, tenor, 2, calendar,
                    convention, endOfMonth, noBase ? null : new FedFunds(baseCurve),
                    noOther ? null : new Sofr(otherCurve), discounting, bootstrapBase, lag,
                    frequency == null ? Frequency.Annual : frequency, averaging(in.getBoolean("base_simple")),
                    averaging(in.getBoolean("other_simple")), in.getBoolean("telescopic"), rule);
            default -> throw new IllegalArgumentException(in.getString("kind"));
        };
    }

    private static Swap swap(final RateHelper helper) {
        return switch (helper) {
            case final IborIborBasisSwapRateHelper h -> h.swap();
            case final OvernightIborBasisSwapRateHelper h -> h.swap();
            case final OvernightOvernightBasisSwapRateHelper h -> h.swap();
            default -> throw new IllegalArgumentException();
        };
    }

    private static String dates(final RateHelper helper) {
        return helper.earliestDate().serialNumber() + " " + helper.maturityDate().serialNumber() + " "
                + helper.latestRelevantDate().serialNumber() + " " + helper.pillarDate().serialNumber() + " "
                + helper.latestDate().serialNumber();
    }

    private static String coupons(final Leg leg) {
        return new JSONArray(leg.stream().map(Coupon.class::cast).map(c -> c.accrualStartDate().serialNumber() + " "
                + c.accrualEndDate().serialNumber() + " " + c.date().serialNumber()).toList()).toString();
    }

    private static void checkOptions(final JSONObject in, final JSONObject expected) {
        final Date today = new Date(28, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        final RateHelper helper = build(in, known(today), discount(today));
        helper.setTermStructure(curve(today, 0.012, 0.030, 0.043));
        assertEquals("dates", expected.getString("dates"), dates(helper));
        assertEquals("base leg", expected.getJSONArray("base_leg").toString(), coupons(swap(helper).leg(0)));
        assertEquals("other leg", expected.getJSONArray("other_leg").toString(), coupons(swap(helper).leg(1)));
        final double quote = expected.getDouble("implied_quote");
        assertEquals("implied quote", quote, helper.impliedQuote(), 1.0e-12 * Math.abs(quote));
    }

    private static void checkMovingDates(final JSONObject in, final JSONArray rows) {
        RateHelper moved = null;
        for (int i = 0; i < rows.length(); i++) {
            final String row = rows.getString(i);
            final Date today = new Date(Long.parseLong(row.substring(0, row.indexOf(' '))));
            new Settings().setEvaluationDate(today);
            final Handle<YieldTermStructure> flat =
                    new Handle<YieldTermStructure>(new FlatForward(today, 0.02, new Actual365Fixed()));
            assertEquals("made on " + today, row, today.serialNumber() + " " + dates(build(in, flat, flat)));
            new Settings().evaluationDate().deleteObservers();
            if (moved == null) {
                moved = build(in, flat, flat);
            } else {
                moved.update();
            }
            assertEquals("moved to " + today, row, today.serialNumber() + " " + dates(moved));
            new Settings().evaluationDate().deleteObservers();
        }
    }

    private static void checkMessage(final JSONObject in, final String message) {
        final Date today = new Date(28, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        final LibraryException e = assertThrows(LibraryException.class,
                () -> build(in, known(today), discount(today)).impliedQuote());
        assertEquals(message, e.getMessage());
    }
}
