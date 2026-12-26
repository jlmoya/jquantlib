package org.jquantlib.testsuite.time;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.Replication;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.coupons.SwapSpreadIndex;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.CapFloor;
import org.jquantlib.instruments.Futures;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.Settlement;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.Weekday;
import org.jquantlib.time.calendars.BespokeCalendar;
import org.jquantlib.time.calendars.JointCalendar;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * What the types of dates, cash flows and instruments look like in a message. Reference:
 * {@code migration-harness/cpp/probes/time/printed_types_probe.cpp}.
 */
public class PrintedTypesReferenceTest {

    private final ReferenceCheck check = new ReferenceCheck();
    private final ReferenceReader reference = ReferenceReader.load("time/printed_types");

    private void compare(final String name, final Map<String, List<?>> types) {
        final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
        check.same("types", cpp.keySet(), types::keySet);
        for (final String type : types.keySet()) {
            final JSONArray texts = cpp.getJSONArray(type);
            final List<?> values = types.get(type);
            check.same(type + ", count", texts.length(), values::size);
            for (int i = 0; i < texts.length(); ++i) {
                final Object value = values.get(i);
                check.same(type + " " + i, texts.get(i), () -> text(value));
            }
        }
        check.assertNoDifference();
    }

    /** The text of a value, or the reason why it has none. */
    private static String text(final Object value) {
        try {
            return String.valueOf(value);
        } catch (final RuntimeException e) {
            return e.getMessage();
        }
    }

    @Test
    public void typesOfDates() {
        final Calendar nyse = new UnitedStates(UnitedStates.Market.NYSE);
        compare("time", Map.of( //
                "business day conventions", Arrays.asList(BusinessDayConvention.Following,
                        BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.Preceding,
                        BusinessDayConvention.ModifiedPreceding, BusinessDayConvention.Unadjusted,
                        BusinessDayConvention.HalfMonthModifiedFollowing, BusinessDayConvention.Nearest), //
                "calendars", Arrays.asList(new Target(), nyse, new JointCalendar(new Target(), nyse),
                        new BespokeCalendar("home"), new Calendar()), //
                "day counters", Arrays.asList(new Actual360(), new Actual360(true),
                        new Thirty360(Thirty360.Convention.BondBasis), new DayCounter()), //
                "frequencies", Arrays.asList(Frequency.NoFrequency, Frequency.Once, Frequency.Annual,
                        Frequency.Semiannual, Frequency.EveryFourthMonth, Frequency.Quarterly, Frequency.Bimonthly,
                        Frequency.Monthly, Frequency.EveryFourthWeek, Frequency.Biweekly, Frequency.Weekly,
                        Frequency.Daily, Frequency.OtherFrequency), //
                "rules", Arrays.asList(DateGeneration.Rule.Backward, DateGeneration.Rule.Forward,
                        DateGeneration.Rule.Zero, DateGeneration.Rule.ThirdWednesday,
                        DateGeneration.Rule.ThirdWednesdayInclusive, DateGeneration.Rule.Twentieth,
                        DateGeneration.Rule.TwentiethIMM, DateGeneration.Rule.OldCDS, DateGeneration.Rule.CDS,
                        DateGeneration.Rule.CDS2015), //
                "time units", Arrays.asList(TimeUnit.Days, TimeUnit.Weeks, TimeUnit.Months, TimeUnit.Years,
                        TimeUnit.Hours, TimeUnit.Minutes, TimeUnit.Seconds, TimeUnit.Milliseconds,
                        TimeUnit.Microseconds), //
                "weekdays", Arrays.asList(Weekday.values()), //
                "months", Arrays.asList(Month.values()), //
                "periods", Arrays.asList(new Period(3, TimeUnit.Months), new Period(18, TimeUnit.Months),
                        new Period(-2, TimeUnit.Weeks), new Period(9, TimeUnit.Days), new Period(5, TimeUnit.Years),
                        new Period(0, TimeUnit.Days))));
    }

    @Test
    public void typesOfCashFlowsAndInstruments() {
        compare("cash flows and instruments", Map.ofEntries( //
                Map.entry("averages", Arrays.asList(AverageType.Arithmetic, AverageType.Geometric)), //
                Map.entry("barriers", Arrays.asList(BarrierType.DownIn, BarrierType.UpIn, BarrierType.DownOut,
                        BarrierType.UpOut)), //
                Map.entry("caps", Arrays.asList(CapFloor.Type.Cap, CapFloor.Type.Floor, CapFloor.Type.Collar)), //
                Map.entry("compounding", Arrays.asList(Compounding.Simple, Compounding.Compounded,
                        Compounding.Continuous, Compounding.SimpleThenCompounded, Compounding.CompoundedThenSimple)), //
                Map.entry("durations", Arrays.asList(CashFlows.Duration.Simple, CashFlows.Duration.Macaulay,
                        CashFlows.Duration.Modified)), //
                Map.entry("futures", Arrays.asList(Futures.Type.IMM, Futures.Type.ASX, Futures.Type.Custom)), //
                Map.entry("inflation caps", Arrays.asList(InflationCapFloor.Type.Cap, InflationCapFloor.Type.Floor,
                        InflationCapFloor.Type.Collar)), //
                Map.entry("options", Arrays.asList(Option.Type.Put, Option.Type.Call)), //
                Map.entry("positions", Arrays.asList(Position.Long, Position.Short)), //
                Map.entry("replications", Arrays.asList(Replication.Type.Sub, Replication.Type.Central,
                        Replication.Type.Super)), //
                Map.entry("settlements", Arrays.asList(Settlement.Type.Physical, Settlement.Type.Cash)), //
                Map.entry("settlement methods", Arrays.asList(Settlement.Method.PhysicalOTC,
                        Settlement.Method.PhysicalCleared, Settlement.Method.CollateralizedCashPrice,
                        Settlement.Method.ParYieldCurve)), //
                Map.entry("swaps", Arrays.asList(VanillaSwap.Type.Receiver, VanillaSwap.Type.Payer)), //
                Map.entry("yield curve models", Arrays.asList(GFunctionFactory.YieldCurveModel.Standard,
                        GFunctionFactory.YieldCurveModel.ExactYield, GFunctionFactory.YieldCurveModel.ParallelShifts,
                        GFunctionFactory.YieldCurveModel.NonParallelShifts))));
    }

    private static SwapIndex index(final Calendar calendar, final BusinessDayConvention convention,
            final DayCounter dayCounter) {
        return new SwapIndex("own", new Period(5, TimeUnit.Years), 2, new EURCurrency(), calendar,
                new Period(1, TimeUnit.Years), convention, dayCounter, new Euribor6M());
    }

    /** A message with calendars, one with conventions and one with day counters. */
    @Test
    public void swapSpreadIndexOfDifferentIndexes() {
        final JSONArray cpp = (JSONArray) reference.getCase("swap spread").expectedRaw();
        final BusinessDayConvention following = BusinessDayConvention.ModifiedFollowing;
        final List<SwapIndex> others = List.of(
                index(new UnitedStates(UnitedStates.Market.NYSE), following, new Actual360()),
                index(new Target(), BusinessDayConvention.HalfMonthModifiedFollowing, new Actual360()),
                index(new Target(), following, new Thirty360(Thirty360.Convention.BondBasis)));
        for (int i = 0; i < others.size(); ++i) {
            final SwapIndex other = others.get(i);
            check.error("spread " + i, cpp.get(i), () -> new SwapSpreadIndex("spread",
                    index(new Target(), following, new Actual360()), other));
        }
        check.assertNoDifference();
    }
}
