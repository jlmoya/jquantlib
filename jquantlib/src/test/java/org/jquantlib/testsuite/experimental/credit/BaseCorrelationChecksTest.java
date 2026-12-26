/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.credit;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.BaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.BilinearBaseCorrelationTermStructure;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * What a base correlation surface refuses. Reference:
 * {@code migration-harness/cpp/probes/experimental/credit/base_correlation_checks_probe.cpp}.
 */
public class BaseCorrelationChecksTest {

    private static final TimeUnit[] UNITS = {TimeUnit.Days, TimeUnit.Weeks, TimeUnit.Months, TimeUnit.Years};

    private static BaseCorrelationTermStructure surface(final JSONObject in) {
        final List<Period> tenors = new ArrayList<>();
        for (final Object o : in.getJSONArray("tenors")) {
            final JSONArray p = (JSONArray) o;
            tenors.add(new Period(p.getInt(0), UNITS[p.getInt(1)]));
        }
        final List<Double> losses = new ArrayList<>();
        for (final Object o : in.getJSONArray("losses")) {
            losses.add(((Number) o).doubleValue());
        }
        final List<List<Handle<Quote>>> quotes = new ArrayList<>();
        for (int i = 0; i < in.getInt("rows"); i++) {
            quotes.add(new ArrayList<>());
            for (int j = 0; j < in.getInt("columns"); j++) {
                quotes.get(i).add(new Handle<Quote>(new SimpleQuote(0.3 + 0.1 * i + 0.02 * j)));
            }
        }
        return new BilinearBaseCorrelationTermStructure(0, new Target(), BusinessDayConvention.Following, tenors,
                losses, quotes, new Actual365Fixed());
    }

    @Test
    public void tenorsAndDimensionsAreCheckedLossesOnRequest() {
        new Settings().setEvaluationDate(new Date(16, 9, 2015));
        final ReferenceCheck check = new ReferenceCheck();
        final ReferenceReader reference = ReferenceReader.load("experimental/credit/base_correlation_checks");
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            if (cpp.has("constructor")) {
                check.error(name, cpp.get("constructor"), () -> surface(in));
                continue;
            }
            check.values(name, cpp.get("correlations"), () -> {
                final BaseCorrelationTermStructure s = surface(in);
                return new double[] {s.correlation(2.0, 0.02), s.correlation(2.0, 0.1), s.correlation(2.0, 0.5)};
            });
            if ("no error".equals(cpp.get("checkLosses"))) {
                surface(in).checkLosses();
            } else {
                check.error(name + ", checkLosses", cpp.get("checkLosses"), () -> surface(in).checkLosses());
            }
        }
        check.assertNoDifference();
    }
}
