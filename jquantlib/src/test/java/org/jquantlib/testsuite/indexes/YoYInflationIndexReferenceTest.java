package org.jquantlib.testsuite.indexes;

import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.Function;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.indexes.inflation.YYEUHICP;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedYoYInflationCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Fixings of quoted and ratio {@link YoYInflationIndex}es, interpolated or not, before and after the last fixing is
 * known, against C++. Reference: {@code migration-harness/cpp/probes/python/indexes_yoyfixing.cpp}.
 */
public class YoYInflationIndexReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("python/indexes_yoyfixing");
    private static final Period LAG = new Period(2, TimeUnit.Months);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final EUHICP hicp = new EUHICP();
    private final YYEUHICP quoted = new YYEUHICP();
    private final Map<String, Function<Handle<YoYInflationTermStructure>, YoYInflationIndex>> indexes =
            new HashMap<>();
    private final ReferenceCheck check = new ReferenceCheck();

    private static final class InterpolatedQuoted extends YYEUHICP {
        private InterpolatedQuoted(final Handle<YoYInflationTermStructure> h) {
            super(h);
            interpolated = true;
        }
    }

    private static final class InterpolatedRatio extends YoYInflationIndex {
        private InterpolatedRatio(final EUHICP underlying, final Handle<YoYInflationTermStructure> h) {
            super(underlying, h);
            interpolated = true;
        }
    }

    private static Object reference(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    private static double[] numbers(final String name) {
        return ((JSONArray) reference(name)).toList().stream().mapToDouble(x -> ((Number) x).doubleValue()).toArray();
    }

    private static Date[] dates(final String name) {
        return ((JSONArray) reference(name)).toList().stream().map(x -> new Date(((Number) x).intValue()))
                .toArray(Date[]::new);
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(((Number) reference("evaluation_date")).intValue()));
        final Date[] months = dates("fixing_months");
        final double[] levels = numbers("fixing_levels");
        final double[] rates = numbers("fixing_rates");
        for (int i = 0; i < months.length; ++i) {
            hicp.addFixing(months[i], levels[i], true);
            quoted.addFixing(months[i], rates[i], true);
        }
        // a value for April that no fixing may use: it is not published yet
        final Date april = new Date(1, 4, 2024);
        hicp.addFixing(april, 200.0, true);
        quoted.addFixing(april, 1.0, true);

        indexes.put("quoted", h -> new YYEUHICP(h));
        indexes.put("quoted_interpolated", InterpolatedQuoted::new);
        indexes.put("ratio", h -> new YoYInflationIndex(hicp, h));
        indexes.put("ratio_interpolated", h -> new InterpolatedRatio(hicp, h));
    }

    @After
    public void tearDown() {
        IndexManager.getInstance().clearHistory(hicp.name());
        IndexManager.getInstance().clearHistory(quoted.name());
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchesCpp() {
        final Handle<YoYInflationTermStructure> curve = new Handle<YoYInflationTermStructure>(
                new InterpolatedYoYInflationCurve<Linear>(Linear.class, new Settings().evaluationDate().clone(),
                        dates("curve_dates"), numbers("curve_rates"), Frequency.Monthly,
                        new Thirty360(Thirty360.Convention.BondBasis)));
        final Handle<YoYInflationTermStructure> none = new Handle<YoYInflationTermStructure>();

        for (final boolean withMarch : new boolean[] {false, true}) {
            if (withMarch) {
                final Date march = new Date(1, 3, 2024);
                hicp.addFixing(march, ((Number) reference("march_level")).doubleValue(), true);
                quoted.addFixing(march, ((Number) reference("march_rate")).doubleValue(), true);
            }
            final String group = withMarch ? "with_march" : "without_march";
            final JSONObject cpp = (JSONObject) reference(group);
            for (final String kind : cpp.keySet()) {
                final YoYInflationIndex linked = indexes.get(kind).apply(curve);
                final YoYInflationIndex unlinked = indexes.get(kind).apply(none);
                for (final Object row : cpp.getJSONArray(kind)) {
                    final JSONObject e = (JSONObject) row;
                    final Date date = new Date(e.getInt("date"));
                    final String what = group + " " + kind + " " + date + " ";
                    check.same(what + "needs forecast", e.get("needs_forecast"), () -> linked.needsForecast(date));
                    compare(what + "fixing", e.get("fixing"), () -> linked.fixing(date));
                    compare(what + "fixing without curve", e.get("fixing_without_curve"),
                            () -> unlinked.fixing(date));
                    compare(what + "lagged as index", e.get("lagged_as_index"),
                            () -> CPI.laggedYoYRate(linked, date, LAG, CPI.InterpolationType.AsIndex));
                    compare(what + "lagged flat", e.get("lagged_flat"),
                            () -> CPI.laggedYoYRate(linked, date, LAG, CPI.InterpolationType.Flat));
                    compare(what + "lagged linear", e.get("lagged_linear"),
                            () -> CPI.laggedYoYRate(linked, date, LAG, CPI.InterpolationType.Linear));
                }
            }
        }

        final JSONObject clones = (JSONObject) reference("clones");
        final Date date = new Date(clones.getInt("date"));
        for (final String kind : indexes.keySet()) {
            final JSONObject e = clones.getJSONObject(kind);
            final YoYInflationIndex clone = indexes.get(kind).apply(none).clone(curve);
            check.same(kind + " clone name", e.get("name"), clone::name);
            check.same(kind + " clone interpolated", e.get("interpolated"), clone::interpolated);
            check.same(kind + " clone ratio", e.get("ratio"), clone::ratio);
            compare(kind + " clone past", e.get("past"), () -> clone.fixing(date));
            compare(kind + " clone forecast", e.get("forecast"), () -> clone.fixing(new Date(1, 4, 2024)));
        }
        check.assertNoDifference();
    }

    private void compare(final String what, final Object cpp, final DoubleSupplier port) {
        if (cpp instanceof String) {
            check.error(what, cpp, port::getAsDouble);
        } else {
            check.value(what, cpp, port);
        }
    }
}
