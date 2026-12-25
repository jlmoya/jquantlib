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
import org.jquantlib.cashflow.Event;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.varianceoption.VarianceOption;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.ForwardRateAgreement;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Forward rate agreements before, on and after their value date, and the settings that decide whether an event of the
 * evaluation date has occurred. Reference:
 * {@code migration-harness/cpp/probes/instruments/forward_rate_agreement_probe.cpp}.
 */
public class ForwardRateAgreementReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/forward_rate_agreement");
    private static final Date START = new Date(15, Month.May, 2026);
    private static final Date VALUE_DATE = new Date(19, Month.November, 2026);

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private Date savedDate;
    private boolean savedEvents;
    private Handle<YieldTermStructure> discount;
    private IborIndex index;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        savedEvents = settings.includeReferenceDateEvents();
        settings.setEvaluationDate(START.clone());
        discount = new Handle<>(new FlatForward(START, 0.02, new Actual365Fixed()));
        index = new Euribor(new Period(3, TimeUnit.Months),
                new Handle<>(new FlatForward(START, 0.03, new Actual365Fixed())));
        index.addFixing(index.fixingDate(VALUE_DATE), 0.0333, true);
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
        settings.setIncludeReferenceDateEvents(savedEvents);
        IndexManager.getInstance().clearHistories();
    }

    @Test
    public void valueRateAndExpiry() {
        for (final String name : REFERENCE.caseNames()) {
            if (name.contains("/")) {
                final JSONObject in = REFERENCE.getCase(name).inputs();
                final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                for (final String key : expected.keySet()) {
                    settings.setEvaluationDate(new Date(Long.parseLong(key.substring(0, 5))));
                    settings.setIncludeReferenceDateEvents(key.endsWith("included"));
                    final ForwardRateAgreement fra = make(in.getString("maturity"),
                            in.getBoolean("long") ? Position.Long : Position.Short, 1000000.0,
                            in.getBoolean("ownCurve") ? discount : new Handle<>());
                    final JSONObject e = expected.getJSONObject(key);
                    final String where = name + "/" + key;
                    compare(where + "/isExpired", e.get("isExpired"), fra.isExpired());
                    compare(where + "/NPV", e.get("NPV"), get(fra::NPV));
                    compare(where + "/forwardRate", e.get("forwardRate"), get(() -> fra.forwardRate().rate()));
                    compare(where + "/fixingDate", e.get("fixingDate"), fra.fixingDate().serialNumber());
                    if (e.has("amount")) {
                        compare(where + "/amount", e.get("amount"), get(fra::amount));
                    }
                }
            }
        }
        compare("noNotional", REFERENCE.getCase("noNotional").expectedRaw(),
                get(() -> make("may", Position.Long, 0.0, discount)));
        compare("noPeriod", REFERENCE.getCase("noPeriod").expectedRaw(),
                get(() -> make("same", Position.Long, 1.0, discount)));
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }

    @Test
    public void eventsOfTheEvaluationDate() {
        final JSONObject expected = (JSONObject) REFERENCE.getCase("events").expectedRaw();
        for (final String key : expected.keySet()) {
            final String[] parts = key.split("/");
            settings.setIncludeReferenceDateEvents(parts[1].equals("included"));
            final Date date = START.add(Integer.parseInt(parts[2]));
            final Event event = new Event() {
                @Override
                public Date date() {
                    return date;
                }
            };
            final VarianceOption option =
                    new VarianceOption(new PlainVanillaPayoff(Option.Type.Call, 0.05), 1.0, START.sub(100), date);
            final JSONArray e = expected.getJSONArray(key);
            final int include = Integer.parseInt(parts[0]);
            compare(key + "/evaluationDate", e.get(0), event.hasOccurred(new Date(), flag(include)));
            compare(key + "/date", e.get(1), include < 0
                    ? event.hasOccurred(START) : event.hasOccurred(START, include == 1));
            compare(key + "/option", e.get(2), option.isExpired());
        }
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }

    private static Boolean flag(final int include) {
        return include < 0 ? null : Boolean.valueOf(include == 1);
    }

    private ForwardRateAgreement make(final String maturity, final Position type, final double notional,
            final Handle<YieldTermStructure> curve) {
        if (maturity.equals("index")) {
            return new ForwardRateAgreement(index, VALUE_DATE, type, 0.025, notional, curve);
        }
        final Date date = switch (maturity) {
            case "saturday" -> new Date(20, Month.February, 2027);
            case "same" -> VALUE_DATE;
            default -> new Date(31, Month.May, 2027);
        };
        return new ForwardRateAgreement(index, VALUE_DATE, date, type, 0.025, notional, curve);
    }

    private static Object get(final Supplier<Object> value) {
        try {
            return value.get();
        } catch (final LibraryException e) {
            return "error";
        }
    }

    private void compare(final String name, final Object expected, final Object actual) {
        final boolean same = expected instanceof Number e && actual instanceof Number a
                ? Tolerance.tight(a.doubleValue(), e.doubleValue()) : expected.toString().equals(actual.toString());
        if (!same) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }
}
