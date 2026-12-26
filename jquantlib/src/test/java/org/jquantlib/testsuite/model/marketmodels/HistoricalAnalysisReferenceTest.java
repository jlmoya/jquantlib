package org.jquantlib.testsuite.model.marketmodels;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.Euribor1Y;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.statistics.SequenceStatistics;
import org.jquantlib.model.marketmodels.HistoricalForwardRatesAnalysis.HistoricalForwardRatesAnalysisImpl;
import org.jquantlib.model.marketmodels.HistoricalRatesAnalysis;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.Traits;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

/**
 * Statistics of historical rates and of the forward rates of curves built on them, against
 * {@code historical_analysis_probe.cpp}. One fixing is missing and one cannot be reached by a curve.
 */
public class HistoricalAnalysisReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("models/marketmodels/historical_analysis");

    private final ReferenceCheck check = new ReferenceCheck();
    private final Date today = new Date(16, Month.September, 2015);
    private final Date first = new Date(5, Month.January, 2015);
    private final Date last = new Date(27, Month.March, 2015);
    private final DayCounter dc = new Actual365Fixed();
    private final List<IborIndex> deposits = new ArrayList<>();
    private final List<SwapIndex> swaps = new ArrayList<>();

    @Before
    public void fixings() {
        new Settings().setEvaluationDate(today);
        // The curve would forecast a missing fixing.
        final Handle<YieldTermStructure> curve =
                new Handle<>(new FlatForward(new Date(1, Month.January, 2015), 0.03, dc));
        deposits.add(new Euribor3M(curve));
        deposits.add(new Euribor6M(curve));
        swaps.add(new EuriborSwapIsdaFixA(new Period(2, TimeUnit.Years), curve));
        swaps.add(new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), curve));
        final Date missing = new Date(27, Month.January, 2015);
        final Date impossible = new Date(17, Month.February, 2015);
        int i = 0;
        for (Date d = first.clone(); d.le(last); d = d.add(1)) {
            if (!new Target().isBusinessDay(d)) {
                continue;
            }
            ++i;
            final double x = i % 7 - 3.0;
            final double y = i % 5 - 2.0;
            deposits.get(0).addFixing(d, 0.010 + 0.0002 * x);
            if (!d.eq(missing) && !d.eq(missing.add(1))) {
                deposits.get(1).addFixing(d, 0.012 + 0.0002 * y);
            }
            swaps.get(0).addFixing(d, 0.015 + 0.0001 * x + 0.0001 * y);
            swaps.get(1).addFixing(d, d.eq(impossible) ? -3.0 : 0.02 - 0.0001 * x + 0.0002 * y);
        }
    }

    private static JSONObject cpp(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private void statistics(final String name, final SequenceStatistics s) {
        final JSONObject cpp = cpp(name);
        check.same(name + ", samples", cpp.get("samples"), s::samples);
        check.values(name + ", mean", cpp.get("mean"), () -> values(s.mean()));
        final JSONArray covariance = cpp.getJSONArray("covariance");
        for (int i = 0; i < covariance.length(); ++i) {
            final int row = i;
            check.values(name + ", covariance " + i, covariance.get(i), () -> {
                final Matrix c = s.covariance();
                final double[] v = new double[c.cols()];
                for (int j = 0; j < v.length; ++j) {
                    v[j] = c.get(row, j);
                }
                return v;
            });
        }
    }

    private static double[] values(final Array a) {
        final double[] v = new double[a.size()];
        for (int i = 0; i < v.length; ++i) {
            v[i] = a.get(i);
        }
        return v;
    }

    private <T extends Traits, I extends Interpolation.Interpolator> void forwards(final String name,
            final Class<T> traits, final Class<I> interpolator) {
        final SequenceStatistics s = new SequenceStatistics(0);
        final HistoricalForwardRatesAnalysisImpl analysis = new HistoricalForwardRatesAnalysisImpl(traits,
                interpolator, IterativeBootstrap.class, s, first, last, new Period(1, TimeUnit.Weeks), deposits.get(1),
                new Period(6, TimeUnit.Months), new Period(4, TimeUnit.Years), deposits, swaps, dc,
                REFERENCE.getCase(name).inputs().getDouble("accuracy"));
        final JSONObject cpp = cpp(name);
        check.dates(name + ", skipped", cpp.get("skipped"), analysis::skippedDates);
        check.same(name + ", skipped messages", cpp.get("skipped messages").toString(),
                () -> new JSONArray(analysis.skippedDatesErrorMessage()).toString());
        check.dates(name + ", failed", cpp.get("failed"), analysis::failedDates);
        check.same(name + ", failed messages", cpp.get("failed messages").toString(),
                () -> new JSONArray(analysis.failedDatesErrorMessage()).toString());
        check.same(name + ", periods", cpp.get("periods").toString(),
                () -> new JSONArray(analysis.fixingPeriods().stream().map(Period::toString).toList()).toString());
        check.date(name + ", evaluation date", cpp.get("evaluation date"), () -> new Settings().evaluationDate());
        check.same(name + ", enforces", cpp.get("enforces"), () -> new Settings().isEnforcesTodaysHistoricFixings());
        statistics(name, s);
    }

    @Test
    public void forwardRates() {
        forwards("discount", Discount.class, LogLinear.class);
        forwards("zero yield", ZeroYield.class, Linear.class);
        forwards("forward rate", ForwardRate.class, BackwardFlat.class);
        check.assertNoDifference();
    }

    /** The accuracy is the one of the bootstrap. */
    @Test
    public void coarseCurves() {
        forwards("coarse", Discount.class, LogLinear.class);
        check.assertNoDifference();
    }

    /** The loop runs past the last date that there can be: the settings are as before, also when no date was set. */
    @Test
    public void settingsAfterAnError() {
        for (final boolean set : new boolean[] {true, false}) {
            final String name = "past the last date/" + (set ? "date set" : "no date set");
            final Settings settings = new Settings();
            settings.setEvaluationDate(set ? today : new Date());
            check.error(name, cpp(name).get("error"), () -> new HistoricalForwardRatesAnalysisImpl(Discount.class,
                    LogLinear.class, IterativeBootstrap.class, new SequenceStatistics(0),
                    new Date(5, Month.January, 2190), Date.maxDate(), new Period(1, TimeUnit.Years), deposits.get(1),
                    new Period(6, TimeUnit.Months), new Period(4, TimeUnit.Years), deposits, List.of(), dc, 1.0e-12));
            check.same(name + ", enforces", cpp(name).get("enforces"), settings::isEnforcesTodaysHistoricFixings);
            if (set) {
                check.date(name + ", evaluation date", cpp(name).get("evaluation date"), settings::evaluationDate);
            } else {
                check.same(name + ", evaluation date", cpp(name).get("evaluation date"), () -> 0);
                // to fix today's date is a change only when no date is set
                final AtomicInteger told = new AtomicInteger();
                settings.evaluationDate().addObserver(told::incrementAndGet);
                settings.anchorEvaluationDate();
                check.same(name + ", anchored", 1, told::get);
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void rates() {
        final SequenceStatistics s = new SequenceStatistics(0);
        final List<InterestRateIndex> all = List.of(deposits.get(0), deposits.get(1), swaps.get(1));
        final HistoricalRatesAnalysis analysis =
                new HistoricalRatesAnalysis(s, first, last, new Period(2, TimeUnit.Days), all);
        check.dates("skipped", cpp("rates").get("skipped"), analysis::skippedDates);
        check.same("skipped messages", cpp("rates").get("skipped messages").toString(),
                () -> new JSONArray(analysis.skippedDatesErrorMessage()).toString());
        statistics("rates", s);
        check.assertNoDifference();
    }

    @Test
    public void aRateOfZero() {
        final Euribor1Y annual = new Euribor1Y(new Handle<YieldTermStructure>());
        for (int i = 0; i <= 7; ++i) {
            if (new Target().isBusinessDay(first.add(i))) {
                annual.addFixing(first.add(i), i == 1 ? 0.0 : 0.01);
            }
        }
        final SequenceStatistics s = new SequenceStatistics(0);
        new HistoricalRatesAnalysis(s, first, first.add(4), new Period(1, TimeUnit.Days), List.of(annual));
        final JSONObject cpp = cpp("a rate of zero");
        check.same("samples", cpp.get("samples"), s::samples);
        check.values("min", cpp.get("min"), () -> values(s.min()));
        check.same("max", "[null]", () -> cpp.get("max").toString());
        check.same("max", Double.POSITIVE_INFINITY, () -> s.max().get(0));
        check.assertNoDifference();
    }
}
